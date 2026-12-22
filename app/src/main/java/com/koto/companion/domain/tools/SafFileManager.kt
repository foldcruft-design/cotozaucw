package com.koto.companion.domain.tools

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import com.koto.companion.domain.model.ChatAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

data class SafFileItem(
    val uriString: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val mimeType: String,
    val lastModified: Long
)

data class VerifiedCopyStats(
    val bytesCopied: Long,
    val sha256: String
)

/**
 * Pure-JVM testable SAF integrity helpers.
 */
object SafIntegrityVerifier {
    fun matches(sourceBytes: Long, sourceSha256: String, destBytes: Long, destSha256: String): Boolean {
        return sourceBytes >= 0L &&
            sourceBytes == destBytes &&
            sourceSha256.isNotBlank() &&
            sourceSha256.equals(destSha256, ignoreCase = true)
    }

    fun isPermissionStillGranted(treeUriString: String?, grantedUris: Set<String>): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        return treeUriString in grantedUris
    }
}

/**
 * Real Android Storage Access Framework (SAF) helper.
 * Operates strictly within directories explicitly granted by the user.
 * All copy/move operations verify exact byte counts and SHA-256 checksums before
 * reporting success or removing source files.
 */
class SafFileManager(private val context: Context) {

    fun hasPersistedPermission(treeUriString: String?): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        val granted = runCatching {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        }.getOrDefault(emptySet())
        return SafIntegrityVerifier.isPermissionStillGranted(treeUriString, granted)
    }

    suspend fun listDirectory(treeUriString: String): List<SafFileItem> = withContext(Dispatchers.IO) {
        if (!hasPersistedPermission(treeUriString)) return@withContext emptyList()
        val uri = Uri.parse(treeUriString)
        val root = DocumentFile.fromTreeUri(context, uri) ?: return@withContext emptyList()
        root.listFiles().mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            SafFileItem(
                uriString = doc.uri.toString(),
                name = name,
                isDirectory = doc.isDirectory,
                sizeBytes = doc.length(),
                mimeType = doc.type ?: if (doc.isDirectory) "inode/directory" else "application/octet-stream",
                lastModified = doc.lastModified()
            )
        }.sortedWith(compareByDescending<SafFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    suspend fun searchFiles(treeUriString: String, query: String): List<SafFileItem> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@withContext listDirectory(treeUriString)
        val results = mutableListOf<SafFileItem>()
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return@withContext emptyList()
        searchRecursive(root, q, results, depth = 0)
        results
    }

    private fun searchRecursive(dir: DocumentFile, query: String, out: MutableList<SafFileItem>, depth: Int) {
        if (depth > 4 || out.size >= 150) return
        dir.listFiles().forEach { doc ->
            val name = doc.name ?: return@forEach
            if (name.lowercase().contains(query)) {
                out.add(
                    SafFileItem(
                        uriString = doc.uri.toString(),
                        name = name,
                        isDirectory = doc.isDirectory,
                        sizeBytes = doc.length(),
                        mimeType = doc.type ?: "application/octet-stream",
                        lastModified = doc.lastModified()
                    )
                )
            }
            if (doc.isDirectory) searchRecursive(doc, query, out, depth + 1)
        }
    }

    suspend fun createFolder(treeUriString: String, folderName: String): Result<SafFileItem> = withContext(Dispatchers.IO) {
        if (!hasPersistedPermission(treeUriString)) {
            return@withContext Result.failure(IllegalStateException("Доступ к SAF-папке утрачен. Подключите папку заново."))
        }
        val cleanName = folderName.trim()
        if (cleanName.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Введите название папки"))
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString))
            ?: return@withContext Result.failure(IllegalStateException("Папка не выбрана"))
        val created = root.createDirectory(cleanName)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать папку"))
        Result.success(
            SafFileItem(
                uriString = created.uri.toString(),
                name = created.name ?: cleanName,
                isDirectory = true,
                sizeBytes = 0L,
                mimeType = "inode/directory",
                lastModified = created.lastModified()
            )
        )
    }

    suspend fun renameItem(fileUriString: String, newName: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Имя не может быть пустым"))
        val doc = DocumentFile.fromSingleUri(context, Uri.parse(fileUriString))
            ?: return@withContext Result.failure(IllegalStateException("Файл не найден"))
        if (doc.renameTo(cleanName)) Result.success(true)
        else Result.failure(IllegalStateException("Операция переименования не поддерживается для этого файла"))
    }

    suspend fun deleteItem(fileUriString: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val doc = DocumentFile.fromSingleUri(context, Uri.parse(fileUriString))
            ?: return@withContext Result.failure(IllegalStateException("Файл не найден"))
        if (doc.delete()) Result.success(true)
        else Result.failure(IllegalStateException("Не удалось удалить файл"))
    }

    /**
     * Copies a file into [folderName] inside [targetFolderTreeUri], verifying exact byte count
     * and SHA-256 hash of both source and written copy. Cleans up partial copy on any error.
     */
    suspend fun copyFileToFolder(
        sourceUriString: String,
        targetFolderTreeUri: String,
        folderName: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!hasPersistedPermission(targetFolderTreeUri)) {
            return@withContext Result.failure(IllegalStateException("Разрешение на SAF-папку утрачено."))
        }
        val root = DocumentFile.fromTreeUri(context, Uri.parse(targetFolderTreeUri))
            ?: return@withContext Result.failure(IllegalStateException("Целевая папка недоступна"))
        val source = DocumentFile.fromSingleUri(context, Uri.parse(sourceUriString))
            ?: return@withContext Result.failure(IllegalStateException("Исходный файл не найден"))
        if (!source.exists() || source.isDirectory) {
            return@withContext Result.failure(IllegalStateException("Исходный файл недоступен для копирования"))
        }
        val targetDir = root.findFile(folderName)?.takeIf { it.isDirectory }
            ?: root.createDirectory(folderName)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать папку назначения"))

        val mime = source.type ?: "application/octet-stream"
        val destName = source.name ?: "copied_file"
        val dest = targetDir.createFile(mime, destName)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать копию"))

        runCatching {
            val srcMd = MessageDigest.getInstance("SHA-256")
            var srcBytes = 0L

            val input = context.contentResolver.openInputStream(source.uri)
                ?: throw IllegalStateException("Не удалось открыть поток чтения исходного файла")
            val output = context.contentResolver.openOutputStream(dest.uri, "wt")
                ?: context.contentResolver.openOutputStream(dest.uri)
                ?: run {
                    input.close()
                    throw IllegalStateException("Не удалось открыть поток записи копии")
                }

            input.use { ins ->
                output.use { outs ->
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    while (ins.read(buf).also { read = it } != -1) {
                        srcMd.update(buf, 0, read)
                        outs.write(buf, 0, read)
                        srcBytes += read
                    }
                    outs.flush()
                }
            }
            val srcSha = srcMd.digest().joinToString("") { "%02x".format(it) }

            // Re-read destination stream to verify actual persisted integrity
            val dstMd = MessageDigest.getInstance("SHA-256")
            var dstBytes = 0L
            context.contentResolver.openInputStream(dest.uri)?.use { checkIn ->
                val buf = ByteArray(64 * 1024)
                var read: Int
                while (checkIn.read(buf).also { read = it } != -1) {
                    dstMd.update(buf, 0, read)
                    dstBytes += read
                }
            } ?: throw IllegalStateException("Не удалось проверить целостность созданной копии")
            val dstSha = dstMd.digest().joinToString("") { "%02x".format(it) }

            if (!SafIntegrityVerifier.matches(srcBytes, srcSha, dstBytes, dstSha)) {
                throw IllegalStateException("Проверка целостности копии не пройдена ($dstBytes из $srcBytes байт)")
            }
            true
        }.onFailure {
            runCatching { dest.delete() }
        }
    }

    /**
     * Moves a file safely: copies + verifies SHA-256 + byte count FIRST,
     * and deletes the original ONLY after verification passes.
     */
    suspend fun moveFileToFolder(
        sourceUriString: String,
        targetFolderTreeUri: String,
        folderName: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val copied = copyFileToFolder(sourceUriString, targetFolderTreeUri, folderName)
        if (copied.isFailure) return@withContext copied
        deleteItem(sourceUriString)
    }

    suspend fun readAttachment(uri: Uri, maxBytes: Int = 4 * 1024 * 1024): Result<ChatAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val doc = DocumentFile.fromSingleUri(context, uri)
                val name = doc?.name ?: uri.lastPathSegment ?: "file"
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val out = ByteArrayOutputStream()
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(8192)
                    var total = 0
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        total += read
                        if (total > maxBytes) {
                            throw IllegalStateException("Файл больше ${maxBytes / (1024 * 1024)} МБ")
                        }
                        out.write(buf, 0, read)
                    }
                } ?: throw IllegalStateException("Не удалось открыть файл")
                ChatAttachment(
                    displayName = name,
                    mimeType = mime,
                    base64Data = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                )
            }
        }

    suspend fun createTextFile(
        treeUriString: String,
        fileName: String,
        content: String
    ): Result<SafFileItem> = withContext(Dispatchers.IO) {
        if (!hasPersistedPermission(treeUriString)) {
            return@withContext Result.failure(IllegalStateException("Доступ к SAF-папке утрачен."))
        }
        val clean = fileName.trim().ifEmpty { "note_${System.currentTimeMillis()}.txt" }
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString))
            ?: return@withContext Result.failure(IllegalStateException("SAF-папка недоступна"))
        val mime = when {
            clean.endsWith(".json", ignoreCase = true) -> "application/json"
            clean.endsWith(".csv", ignoreCase = true) -> "text/csv"
            clean.endsWith(".md", ignoreCase = true) -> "text/markdown"
            else -> "text/plain"
        }
        val created = root.createFile(mime, clean)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать файл «$clean»"))
        val bytes = content.toByteArray(Charsets.UTF_8)
        runCatching {
            context.contentResolver.openOutputStream(created.uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: context.contentResolver.openOutputStream(created.uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IllegalStateException("Поток записи недоступен")
            SafFileItem(
                uriString = created.uri.toString(),
                name = created.name ?: clean,
                isDirectory = false,
                sizeBytes = bytes.size.toLong(),
                mimeType = mime,
                lastModified = created.lastModified()
            )
        }.onFailure {
            runCatching { created.delete() }
        }
    }

    suspend fun overwriteTextFile(
        fileUriString: String,
        content: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(fileUriString)
        val bytes = content.toByteArray(Charsets.UTF_8)
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IllegalStateException("Нет прав на запись в выбранный файл")

            var verifiedBytes = 0L
            context.contentResolver.openInputStream(uri)?.use { checkIn ->
                val buf = ByteArray(16 * 1024)
                var read: Int
                while (checkIn.read(buf).also { read = it } != -1) {
                    verifiedBytes += read
                }
            } ?: throw IllegalStateException("Не удалось проверить сохранённый файл")

            if (verifiedBytes != bytes.size.toLong()) {
                throw IllegalStateException("Размер после сохранения не совпал ($verifiedBytes из ${bytes.size} Б)")
            }
            verifiedBytes
        }
    }

    suspend fun readTextPreview(
        fileUriString: String,
        mimeType: String,
        maxChars: Int = 4000
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(fileUriString)
            if (mimeType == "application/pdf") {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Не удалось открыть PDF")
                val ascii = String(bytes.take(32_000).toByteArray(), Charsets.ISO_8859_1)
                val header = if (ascii.startsWith("%PDF")) "PDF документ" else "Бинарный файл"
                val pageEstimate = Regex("/Type\\s*/Page\\b").findAll(ascii).count().coerceAtLeast(1)
                "$header · размер ${bytes.size} байт · ориентировочно страниц: $pageEstimate. Для полного OCR/извлечения текста из сканов прикрепите файл к запросу с vision-моделью ИИ."
            } else {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val text = reader.readText()
                    if (text.length > maxChars) text.take(maxChars) + "\n… (показаны первые $maxChars символов — файл обрезан только для предпросмотра)"
                    else text
                } ?: throw IllegalStateException("Файл пуст или недоступен")
            }
        }
    }

    suspend fun sortFilesByType(treeUriString: String): Result<String> = withContext(Dispatchers.IO) {
        if (!hasPersistedPermission(treeUriString)) {
            return@withContext Result.failure(IllegalStateException("Доступ к SAF-папке утрачен."))
        }
        val items = listDirectory(treeUriString).filter { !it.isDirectory }
        if (items.isEmpty()) return@withContext Result.success("Нет файлов для сортировки.")
        var movedCount = 0
        var failedCount = 0
        items.forEach { item ->
            val lower = item.name.lowercase()
            val folder = when {
                lower.endsWith(".pdf") || lower.endsWith(".doc") || lower.endsWith(".docx") ||
                    lower.endsWith(".txt") || lower.endsWith(".md") -> "Документы"
                lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                    lower.endsWith(".webp") -> "Изображения"
                lower.endsWith(".json") || lower.endsWith(".csv") || lower.endsWith(".xml") -> "Данные"
                else -> "Разное"
            }
            if (moveFileToFolder(item.uriString, treeUriString, folder).isSuccess) {
                movedCount++
            } else {
                failedCount++
            }
        }
        val summary = if (failedCount == 0) {
            "Отсортировано файлов: $movedCount из ${items.size} (целостность проверена)."
        } else {
            "Перемещено: $movedCount из ${items.size}, пропущено/ошибок: $failedCount (исходники сохранены)."
        }
        Result.success(summary)
    }
}
