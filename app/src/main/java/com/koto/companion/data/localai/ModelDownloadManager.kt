package com.koto.companion.data.localai

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.LocalModelEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ActiveDownloadState(
    val modelId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long
)

/**
 * Resumable GGUF model manager with:
 * - HTTPS host allowlist verification
 * - HTTP Range pause/resume
 * - GGUF magic-bytes & SHA-256 integrity checks
 * - User SAF .gguf import
 * - Safe deletion & free-space validation
 */
class ModelDownloadManager(
    private val context: Context,
    private val db: KotoDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _activeDownloads = MutableStateFlow<Map<String, ActiveDownloadState>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, ActiveDownloadState>> = _activeDownloads.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()

    val modelsDir: File
        get() = File(context.getExternalFilesDir("models") ?: File(context.filesDir, "models")).apply {
            if (!exists()) mkdirs()
        }

    fun observeModels(): Flow<List<LocalModelEntity>> = db.localModelDao().observeAll()

    fun startOrResume(spec: LocalModelSpec, onError: (String) -> Unit = {}) {
        if (jobs[spec.id]?.isActive == true) return
        val uriCheck = runCatching { URI(spec.downloadUrl) }.getOrNull()
        if (uriCheck == null || !uriCheck.scheme.equals("https", ignoreCase = true)) {
            onError("Разрешена загрузка моделей только по HTTPS.")
            return
        }
        val host = uriCheck.host?.lowercase(Locale.US).orEmpty()
        if (host !in LocalModelCatalog.allowedDownloadHosts) {
            onError("Неразрешённый хост загрузки: $host")
            return
        }

        val job = scope.launch {
            val safeName = sanitizeFileName(spec.fileName)
            val destFile = File(modelsDir, safeName)
            val partFile = File(modelsDir, "$safeName.part")
            val existingBytes = if (partFile.exists()) partFile.length() else 0L

            val freeBytes = runCatching { StatFs(modelsDir.absolutePath).availableBytes }.getOrDefault(0L)
            val needed = (spec.fileSizeBytes - existingBytes).coerceAtLeast(0L) + 256L * 1024L * 1024L
            if (freeBytes in 1L until needed) {
                onError("Недостаточно места на накопителе (нужно ~${LocalModelCatalog.formatSize(needed)}).")
                return@launch
            }

            db.localModelDao().upsert(
                LocalModelEntity(
                    id = spec.id,
                    displayName = spec.displayName,
                    family = spec.family,
                    fileName = safeName,
                    localPath = destFile.absolutePath,
                    quantization = spec.quantization,
                    paramCountLabel = spec.paramCountLabel,
                    fileSizeBytes = spec.fileSizeBytes,
                    downloadedBytes = existingBytes,
                    ramEstimateMb = spec.estimatedRamMb,
                    purpose = spec.purpose.name,
                    expectedSha256 = spec.expectedSha256,
                    status = "DOWNLOADING"
                )
            )

            try {
                val reqBuilder = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("User-Agent", "KotoCompanion/2.0")
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                http.newCall(reqBuilder.build()).execute().use { res ->
                    if (!res.isSuccessful && res.code != 206) {
                        throw IllegalStateException("HTTP ${res.code}")
                    }
                    val append = res.code == 206 && existingBytes > 0L
                    val body = res.body ?: throw IllegalStateException("Пустой ответ сервера")
                    val total = if (append) existingBytes + body.contentLength().coerceAtLeast(0L)
                    else body.contentLength().takeIf { it > 0L } ?: spec.fileSizeBytes

                    var downloaded = if (append) existingBytes else 0L
                    var lastReportMs = System.currentTimeMillis()
                    var lastReportBytes = downloaded

                    FileOutputStream(partFile, append).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(128 * 1024)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                ensureActive()
                                out.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportMs >= 450L) {
                                    val speed = ((downloaded - lastReportBytes) * 1000L) / (now - lastReportMs).coerceAtLeast(1L)
                                    lastReportMs = now
                                    lastReportBytes = downloaded
                                    updateProgress(spec.id, downloaded, total, speed)
                                }
                            }
                        }
                    }

                    // Validate GGUF magic header before marking READY
                    if (!verifyGgufHeader(partFile)) {
                        partFile.delete()
                        markStatus(spec.id, "CORRUPT", 0L)
                        onError("Загруженный файл не является корректной моделью GGUF.")
                        return@launch
                    }

                    val actualHash = computeSha256(partFile)
                    if (spec.expectedSha256.isNotBlank() && !actualHash.equals(spec.expectedSha256, ignoreCase = true)) {
                        markStatus(spec.id, "CORRUPT", partFile.length())
                        onError("Ошибка целостности SHA-256 для ${spec.displayName}.")
                        return@launch
                    }

                    if (destFile.exists()) destFile.delete()
                    if (!partFile.renameTo(destFile)) {
                        partFile.copyTo(destFile, overwrite = true)
                        partFile.delete()
                    }

                    val current = db.localModelDao().getById(spec.id)
                    if (current != null) {
                        db.localModelDao().upsert(
                            current.copy(
                                localPath = destFile.absolutePath,
                                fileSizeBytes = destFile.length(),
                                downloadedBytes = destFile.length(),
                                actualSha256 = actualHash,
                                status = "READY",
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            } catch (_: CancellationException) {
                markStatus(spec.id, "PAUSED", if (partFile.exists()) partFile.length() else 0L)
            } catch (e: Exception) {
                markStatus(spec.id, "PAUSED", if (partFile.exists()) partFile.length() else 0L)
                onError("Ошибка загрузки ${spec.displayName}: ${e.message ?: "сбой сети"}")
            } finally {
                removeProgress(spec.id)
                jobs.remove(spec.id)
            }
        }
        jobs[spec.id] = job
    }

    fun pause(modelId: String) {
        jobs[modelId]?.cancel()
        jobs.remove(modelId)
    }

    suspend fun verifyIntegrity(modelId: String): Result<String> = withContext(Dispatchers.IO) {
        val entity = db.localModelDao().getById(modelId)
            ?: return@withContext Result.failure(IllegalStateException("Модель не найдена в базе"))
        val file = File(entity.localPath)
        if (!file.exists()) {
            markStatus(modelId, "NOT_DOWNLOADED", 0L)
            return@withContext Result.failure(IllegalStateException("Файл отсутствует на диске"))
        }
        if (!verifyGgufHeader(file)) {
            markStatus(modelId, "CORRUPT", file.length())
            return@withContext Result.failure(IllegalStateException("Некорректный заголовок GGUF"))
        }
        val sha = computeSha256(file)
        if (entity.expectedSha256.isNotBlank() && !sha.equals(entity.expectedSha256, ignoreCase = true)) {
            markStatus(modelId, "CORRUPT", file.length())
            return@withContext Result.failure(IllegalStateException("Контрольная сумма SHA-256 не совпала"))
        }
        db.localModelDao().upsert(entity.copy(actualSha256 = sha, status = "READY", updatedAt = System.currentTimeMillis()))
        Result.success("Целостность подтверждена (GGUF OK · SHA-256 ${sha.take(12)}…)")
    }

    suspend fun deleteModel(modelId: String) = withContext(Dispatchers.IO) {
        pause(modelId)
        val entity = db.localModelDao().getById(modelId)
        if (entity != null) {
            runCatching { File(entity.localPath).delete() }
            runCatching { File(entity.localPath + ".part").delete() }
            db.localModelDao().deleteById(modelId)
        }
    }

    suspend fun importFromSaf(uri: Uri): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        val doc = DocumentFile.fromSingleUri(context, uri)
        val rawName = doc?.name ?: uri.lastPathSegment ?: "custom_model.gguf"
        val cleanName = sanitizeFileName(rawName)
        if (!cleanName.endsWith(".gguf", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Выберите файл с расширением .gguf"))
        }

        val dest = File(modelsDir, cleanName)
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(128 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                    }
                }
            } ?: throw IllegalStateException("Не удалось открыть файл")

            if (!verifyGgufHeader(dest)) {
                dest.delete()
                throw IllegalStateException("Файл не содержит сигнатуру GGUF")
            }

            val size = dest.length()
            val quant = detectQuantFromName(cleanName)
            val estRamMb = ((size / (1024L * 1024L)) * 1.25 + 512).toLong()
            val sha = computeSha256(dest)
            val id = "user-${UUID.randomUUID().toString().take(8)}"

            val entity = LocalModelEntity(
                id = id,
                displayName = cleanName.removeSuffix(".gguf"),
                family = "Пользовательская GGUF",
                fileName = cleanName,
                localPath = dest.absolutePath,
                quantization = quant,
                paramCountLabel = "Custom",
                fileSizeBytes = size,
                downloadedBytes = size,
                ramEstimateMb = estRamMb,
                purpose = ModelPurpose.GENERAL.name,
                actualSha256 = sha,
                status = "READY",
                isUserImported = true
            )
            db.localModelDao().upsert(entity)
            entity
        }
    }

    private suspend fun markStatus(modelId: String, status: String, bytes: Long) {
        val current = db.localModelDao().getById(modelId) ?: return
        db.localModelDao().upsert(
            current.copy(status = status, downloadedBytes = bytes, updatedAt = System.currentTimeMillis())
        )
    }

    private fun updateProgress(id: String, done: Long, total: Long, speed: Long) {
        _activeDownloads.value = _activeDownloads.value + (id to ActiveDownloadState(id, done, total, speed))
    }

    private fun removeProgress(id: String) {
        _activeDownloads.value = _activeDownloads.value - id
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.', '_')
        return base.ifEmpty { "model.gguf" }
    }

    companion object {
        fun verifyGgufHeader(file: File): Boolean {
            if (!file.exists() || file.length() < 16L) return false
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val magic = ByteArray(4)
                    raf.readFully(magic)
                    magic[0] == 'G'.code.toByte() &&
                        magic[1] == 'G'.code.toByte() &&
                        magic[2] == 'U'.code.toByte() &&
                        magic[3] == 'F'.code.toByte()
                }
            }.getOrDefault(false)
        }

        fun detectQuantFromName(name: String): String {
            val u = name.uppercase(Locale.US)
            val known = listOf("Q4_K_M", "Q4_K_S", "Q5_K_M", "Q5_K_S", "Q8_0", "Q6_K", "Q3_K_M", "Q2_K", "IQ4_XS")
            return known.firstOrNull { u.contains(it) } ?: "GGUF"
        }

        fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(256 * 1024)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    md.update(buf, 0, read)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
