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
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

data class GgufValidationResult(
    val valid: Boolean,
    val version: Int = 0,
    val tensorCount: Long = 0L,
    val kvCount: Long = 0L,
    val error: String? = null
)

data class ParsedContentRange(
    val start: Long,
    val end: Long,
    val total: Long?
)

/**
 * Resumable GGUF model manager with:
 * - HTTPS host allowlist verification
 * - Strict HTTP 206 Content-Range validation on resume
 * - Structural GGUF header verification (magic, version 2–3, tensor count, KV count)
 * - File size & SHA-256 integrity checks before marking READY
 * - Atomic temp-file import so a corrupt file never overwrites a healthy model
 * - Distinct pause, resume, and cancel semantics
 * - Free disk space checks for both downloads and imports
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
        get() = (context.getExternalFilesDir("models") ?: File(context.filesDir, "models")).apply {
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

            val previousStatus = db.localModelDao().getById(spec.id)?.status
            val keepHealthyDest = previousStatus == "READY" && destFile.exists()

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
                    status = if (keepHealthyDest) "READY" else "DOWNLOADING"
                )
            )

            var cancelledCleanly = false
            try {
                val reqBuilder = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("User-Agent", "KotoCompanion/2.1")
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                http.newCall(reqBuilder.build()).execute().use { res ->
                    if (!res.isSuccessful && res.code != 206) {
                        throw IllegalStateException("HTTP ${res.code}")
                    }
                    val body = res.body ?: throw IllegalStateException("Пустой ответ сервера")

                    // Validate HTTP 206 Content-Range strictly before appending
                    val append = if (res.code == 206 && existingBytes > 0L) {
                        val cr = validateContentRangeForResume(
                            header = res.header("Content-Range"),
                            expectedStart = existingBytes
                        )
                        if (cr == null) {
                            throw IllegalStateException("Сервер вернул некорректный заголовок Content-Range при докачке.")
                        }
                        true
                    } else {
                        false
                    }

                    val contentRangeTotal = parseContentRange(res.header("Content-Range"))?.total
                    val total = when {
                        contentRangeTotal != null && contentRangeTotal > 0L -> contentRangeTotal
                        append && body.contentLength() > 0L -> existingBytes + body.contentLength()
                        body.contentLength() > 0L -> body.contentLength()
                        else -> spec.fileSizeBytes
                    }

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
                            out.fd.sync()
                        }
                    }

                    // Never mark partial files as READY
                    val actualSize = partFile.length()
                    if (total > 0L && actualSize < total) {
                        if (!keepHealthyDest) markStatus(spec.id, "PAUSED", actualSize)
                        onError("Загрузка завершилась раньше времени ($actualSize из $total байт). Нажмите «Продолжить».")
                        return@launch
                    }

                    val gguf = verifyGgufHeader(partFile)
                    if (!gguf.valid) {
                        partFile.delete()
                        if (!keepHealthyDest) markStatus(spec.id, "CORRUPT", 0L)
                        onError(gguf.error ?: "Загруженный файл не является корректной моделью GGUF.")
                        return@launch
                    }

                    val actualHash = computeSha256(partFile)
                    if (spec.expectedSha256.isNotBlank() && !actualHash.equals(spec.expectedSha256, ignoreCase = true)) {
                        partFile.delete()
                        if (!keepHealthyDest) markStatus(spec.id, "CORRUPT", 0L)
                        onError("Ошибка целостности SHA-256 для ${spec.displayName}.")
                        return@launch
                    }

                    // Atomic swap preserving healthy destination if anything fails
                    val backupFile = File(modelsDir, "$safeName.bak")
                    if (destFile.exists()) {
                        backupFile.delete()
                        destFile.renameTo(backupFile)
                    }
                    val moved = partFile.renameTo(destFile)
                    if (!moved) {
                        partFile.copyTo(destFile, overwrite = true)
                        partFile.delete()
                    }
                    if (destFile.exists() && destFile.length() == actualSize) {
                        backupFile.delete()
                    } else if (backupFile.exists()) {
                        backupFile.renameTo(destFile)
                        throw IllegalStateException("Не удалось завершить атомарное сохранение модели.")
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
                cancelledCleanly = true
                if (!keepHealthyDest) {
                    val saved = if (partFile.exists()) partFile.length() else 0L
                    markStatus(spec.id, if (saved > 0L) "PAUSED" else "NOT_DOWNLOADED", saved)
                }
            } catch (e: Exception) {
                if (!cancelledCleanly && !keepHealthyDest) {
                    markStatus(spec.id, "PAUSED", if (partFile.exists()) partFile.length() else 0L)
                }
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

    suspend fun cancel(modelId: String) = withContext(Dispatchers.IO) {
        jobs[modelId]?.cancel()
        jobs.remove(modelId)
        removeProgress(modelId)
        val entity = db.localModelDao().getById(modelId)
        if (entity != null) {
            runCatching { File(entity.localPath + ".part").delete() }
            if (entity.status != "READY" || !File(entity.localPath).exists()) {
                markStatus(modelId, "NOT_DOWNLOADED", 0L)
            }
        }
    }

    suspend fun verifyIntegrity(modelId: String): Result<String> = withContext(Dispatchers.IO) {
        val entity = db.localModelDao().getById(modelId)
            ?: return@withContext Result.failure(IllegalStateException("Модель не найдена в базе"))
        val file = File(entity.localPath)
        if (!file.exists()) {
            markStatus(modelId, "NOT_DOWNLOADED", 0L)
            return@withContext Result.failure(IllegalStateException("Файл отсутствует на диске"))
        }
        val gguf = verifyGgufHeader(file)
        if (!gguf.valid) {
            markStatus(modelId, "CORRUPT", file.length())
            return@withContext Result.failure(IllegalStateException(gguf.error ?: "Некорректный заголовок GGUF"))
        }
        if (entity.fileSizeBytes > 0L && file.length() < entity.fileSizeBytes) {
            markStatus(modelId, "CORRUPT", file.length())
            return@withContext Result.failure(
                IllegalStateException("Файл неполный (${file.length()} из ${entity.fileSizeBytes} байт)")
            )
        }
        val sha = computeSha256(file)
        if (entity.expectedSha256.isNotBlank() && !sha.equals(entity.expectedSha256, ignoreCase = true)) {
            markStatus(modelId, "CORRUPT", file.length())
            return@withContext Result.failure(IllegalStateException("Контрольная сумма SHA-256 не совпала"))
        }
        db.localModelDao().upsert(entity.copy(actualSha256 = sha, status = "READY", updatedAt = System.currentTimeMillis()))
        Result.success(
            "Целостность подтверждена (GGUF v${gguf.version}, ${gguf.tensorCount} тензоров · SHA-256 ${sha.take(12)}…)"
        )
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

    /**
     * Imports a user-selected GGUF via SAF into a temporary file, verifies GGUF structure
     * and disk space, and atomically moves it into place without overwriting any healthy model.
     */
    suspend fun importFromSaf(uri: Uri): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        val doc = DocumentFile.fromSingleUri(context, uri)
        val rawName = doc?.name ?: uri.lastPathSegment ?: "custom_model.gguf"
        val cleanName = sanitizeFileName(rawName)
        if (!cleanName.endsWith(".gguf", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Выберите файл с расширением .gguf"))
        }

        val srcSize = doc?.length() ?: 0L
        val freeBytes = runCatching { StatFs(modelsDir.absolutePath).availableBytes }.getOrDefault(0L)
        if (srcSize > 0L && freeBytes in 1L until (srcSize + 256L * 1024L * 1024L)) {
            return@withContext Result.failure(
                IllegalStateException("Недостаточно свободного места для импорта (${LocalModelCatalog.formatSize(srcSize)}).")
            )
        }

        val dest = File(modelsDir, cleanName)
        val tmpFile = File(modelsDir, ".import_${UUID.randomUUID().toString().take(8)}.tmp")
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmpFile).use { out ->
                    val buf = ByteArray(128 * 1024)
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                    }
                    out.fd.sync()
                }
            } ?: throw IllegalStateException("Не удалось открыть выбранный файл")

            if (srcSize > 0L && tmpFile.length() != srcSize) {
                throw IllegalStateException("Импортированный файл неполный (${tmpFile.length()} из $srcSize байт).")
            }

            val gguf = verifyGgufHeader(tmpFile)
            if (!gguf.valid) {
                throw IllegalStateException(gguf.error ?: "Файл не является корректной моделью GGUF.")
            }

            val sha = computeSha256(tmpFile)
            val backup = File(modelsDir, "$cleanName.bak")
            if (dest.exists()) {
                backup.delete()
                dest.renameTo(backup)
            }
            if (!tmpFile.renameTo(dest)) {
                tmpFile.copyTo(dest, overwrite = true)
                tmpFile.delete()
            }
            if (dest.exists() && dest.length() > 0L) {
                backup.delete()
            } else if (backup.exists()) {
                backup.renameTo(dest)
                throw IllegalStateException("Ошибка атомарного сохранения импортированной модели.")
            }

            val size = dest.length()
            val quant = detectQuantFromName(cleanName)
            val estRamMb = ((size / (1024L * 1024L)) * 1.30 + 640).toLong()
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
        }.onFailure {
            runCatching { tmpFile.delete() }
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
        private val CONTENT_RANGE_RX = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

        fun parseContentRange(header: String?): ParsedContentRange? {
            if (header.isNullOrBlank()) return null
            val m = CONTENT_RANGE_RX.matchEntire(header.trim()) ?: return null
            val start = m.groupValues[1].toLongOrNull() ?: return null
            val end = m.groupValues[2].toLongOrNull() ?: return null
            if (end < start) return null
            val total = if (m.groupValues[3] == "*") null else m.groupValues[3].toLongOrNull()
            return ParsedContentRange(start, end, total)
        }

        fun validateContentRangeForResume(header: String?, expectedStart: Long): ParsedContentRange? {
            val parsed = parseContentRange(header) ?: return null
            if (parsed.start != expectedStart) return null
            if (parsed.total != null && parsed.end >= parsed.total) return null
            return parsed
        }

        /**
         * Validates GGUF binary header: magic bytes ("GGUF"), version (2 or 3),
         * tensor count (1..200_000), and metadata KV count (0..200_000).
         */
        fun verifyGgufHeader(file: File): GgufValidationResult {
            if (!file.exists()) return GgufValidationResult(false, error = "Файл не найден")
            if (file.length() < 24L) {
                return GgufValidationResult(false, error = "Файл слишком мал для заголовка GGUF (${file.length()} байт)")
            }
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val hdr = ByteArray(24)
                    raf.readFully(hdr)
                    if (hdr[0] != 'G'.code.toByte() ||
                        hdr[1] != 'G'.code.toByte() ||
                        hdr[2] != 'U'.code.toByte() ||
                        hdr[3] != 'F'.code.toByte()
                    ) {
                        return@use GgufValidationResult(false, error = "Неверная сигнатура файла (ожидается GGUF)")
                    }
                    val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
                    bb.position(4)
                    val version = bb.int
                    val tensorCount = bb.long
                    val kvCount = bb.long
                    if (version !in 2..3) {
                        return@use GgufValidationResult(
                            valid = false,
                            version = version,
                            error = "Неподдерживаемая версия формата GGUF: $version (ожидается 2 или 3)"
                        )
                    }
                    if (tensorCount <= 0L || tensorCount > 200_000L) {
                        return@use GgufValidationResult(
                            valid = false,
                            version = version,
                            tensorCount = tensorCount,
                            error = "Некорректное число тензоров GGUF: $tensorCount"
                        )
                    }
                    if (kvCount < 0L || kvCount > 200_000L) {
                        return@use GgufValidationResult(
                            valid = false,
                            version = version,
                            tensorCount = tensorCount,
                            kvCount = kvCount,
                            error = "Некорректное число KV-пар метаданных GGUF: $kvCount"
                        )
                    }
                    GgufValidationResult(true, version, tensorCount, kvCount)
                }
            }.getOrElse {
                GgufValidationResult(false, error = "Ошибка чтения заголовка GGUF: ${it.message}")
            }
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
