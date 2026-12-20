package com.koto.companion.domain.tools

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import com.koto.companion.domain.model.ChatAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class SafFileItem(
    val uriString: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val mimeType: String,
    val lastModified: Long
)

/**
 * Real Android Storage Access Framework (SAF) helper.
 * Operates strictly within directories explicitly granted by the user.
 */
class SafFileManager(private val context: Context) {

    suspend fun listDirectory(treeUriString: String): List<SafFileItem> = withContext(Dispatchers.IO) {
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

    suspend fun copyFileToFolder(
        sourceUriString: String,
        targetFolderTreeUri: String,
        folderName: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, Uri.parse(targetFolderTreeUri))
            ?: return@withContext Result.failure(IllegalStateException("Целевая папка недоступна"))
        val source = DocumentFile.fromSingleUri(context, Uri.parse(sourceUriString))
            ?: return@withContext Result.failure(IllegalStateException("Исходный файл не найден"))
        val targetDir = root.findFile(folderName)?.takeIf { it.isDirectory }
            ?: root.createDirectory(folderName)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать папку назначения"))

        val mime = source.type ?: "application/octet-stream"
        val destName = source.name ?: "copied_file"
        val dest = targetDir.createFile(mime, destName)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать копию"))

        runCatching {
            context.contentResolver.openInputStream(source.uri)?.use { input ->
                context.contentResolver.openOutputStream(dest.uri)?.use { output ->
                    input.copyTo(output)
                }
            }
            true
        }
    }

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
}
