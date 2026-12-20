package com.koto.companion.workspace

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.WorkspaceIndexEntity
import com.koto.companion.data.local.WorkspaceSnapshotEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class WorkspaceNode(
    val relativePath: String,
    val name: String,
    val uriString: String,
    val isDirectory: Boolean,
    val language: String,
    val sizeBytes: Long,
    val depth: Int
)

data class WorkspaceSearchHit(
    val relativePath: String,
    val lineNumber: Int,
    val linePreview: String
)

enum class ProjectScaffoldKind(val label: String, val description: String) {
    ANDROID_COMPOSE("Android Compose + CI", "Kotlin/Compose, Gradle Wrapper и GitHub Actions сборка APK."),
    WEB_APP("HTML / CSS / JS", "Готовый статический веб-проект со светлой стеклянной темой."),
    PYTHON_TOOL("Python утилита", "Скрипт, тесты unittest, README и requirements.txt.")
}

/**
 * SAF-confined project IDE backend for Koto Workspace.
 * All file reads, writes, diffs, version snapshots, indexes, scaffolds, and ZIP exports
 * are strictly confined to the directory explicitly granted by the user via Storage Access Framework.
 * Zero shell execution, zero root access, zero path escapes.
 */
class KotoWorkspaceManager(
    private val context: Context,
    private val db: KotoDatabase
) {
    private val json = Json { encodeDefaults = true }

    fun observeSnapshots(treeUri: String): Flow<List<WorkspaceSnapshotEntity>> =
        db.workspaceSnapshotDao().observeForTree(treeUri)

    fun observeIndex(treeUri: String): Flow<List<WorkspaceIndexEntity>> =
        db.workspaceIndexDao().observeForTree(treeUri)

    suspend fun loadTree(treeUri: String, maxDepth: Int = 5, maxNodes: Int = 400): List<WorkspaceNode> =
        withContext(Dispatchers.IO) {
            val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUri)) ?: return@withContext emptyList()
            val out = mutableListOf<WorkspaceNode>()
            walkTree(root, "", 0, maxDepth, maxNodes, out)
            out
        }

    private fun walkTree(
        dir: DocumentFile,
        prefix: String,
        depth: Int,
        maxDepth: Int,
        maxNodes: Int,
        out: MutableList<WorkspaceNode>
    ) {
        if (depth > maxDepth || out.size >= maxNodes) return
        val children = dir.listFiles()
            .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name.orEmpty().lowercase() })
        for (doc in children) {
            if (out.size >= maxNodes) break
            val name = doc.name ?: continue
            if (doc.isDirectory && ProjectAnalyzer.isIgnoredSegment(name)) continue
            val rel = if (prefix.isEmpty()) name else "$prefix/$name"
            out.add(
                WorkspaceNode(
                    relativePath = rel,
                    name = name,
                    uriString = doc.uri.toString(),
                    isDirectory = doc.isDirectory,
                    language = if (doc.isDirectory) "Folder" else ProjectAnalyzer.detectLanguage(rel),
                    sizeBytes = doc.length(),
                    depth = depth
                )
            )
            if (doc.isDirectory) {
                walkTree(doc, rel, depth + 1, maxDepth, maxNodes, out)
            }
        }
    }

    suspend fun readFile(treeUri: String, relativePath: String, maxBytes: Int = 512_000): Result<String> =
        withContext(Dispatchers.IO) {
            val safePath = WorkspaceDiffEngine.sanitizeRelativePath(relativePath).getOrElse {
                return@withContext Result.failure(it)
            }
            val doc = findDocByPath(treeUri, safePath)
                ?: return@withContext Result.failure(IllegalStateException("Файл «$safePath» не найден"))
            runCatching {
                context.contentResolver.openInputStream(doc.uri)?.use { input ->
                    val bytes = input.readNBytesCompat(maxBytes)
                    String(bytes, Charsets.UTF_8)
                } ?: throw IllegalStateException("Поток чтения недоступен")
            }
        }

    /**
     * Writes a text file inside the SAF workspace, automatically creating missing parent
     * directories and recording a pre-edit snapshot for version history / restore.
     */
    suspend fun writeFile(
        treeUri: String,
        relativePath: String,
        newContent: String,
        note: String = "Изменение файла"
    ): Result<String> = withContext(Dispatchers.IO) {
        val safePath = WorkspaceDiffEngine.sanitizeRelativePath(relativePath).getOrElse {
            return@withContext Result.failure(it)
        }
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUri))
            ?: return@withContext Result.failure(IllegalStateException("Папка проекта не подключена"))

        val segments = safePath.split('/')
        var currentDir = root
        for (i in 0 until segments.lastIndex) {
            val folderName = segments[i]
            currentDir = currentDir.findFile(folderName)?.takeIf { it.isDirectory }
                ?: currentDir.createDirectory(folderName)
                ?: return@withContext Result.failure(IllegalStateException("Не удалось создать папку «$folderName»"))
        }

        val fileName = segments.last()
        val existing = currentDir.findFile(fileName)?.takeIf { !it.isDirectory }
        if (existing != null) {
            val before = runCatching {
                context.contentResolver.openInputStream(existing.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }.getOrDefault("")
            if (before != newContent) {
                db.workspaceSnapshotDao().insert(
                    WorkspaceSnapshotEntity(
                        treeUri = treeUri,
                        relativePath = safePath,
                        contentBefore = before,
                        note = note,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
        }

        val target = existing ?: currentDir.createFile(guessMime(fileName), fileName)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось создать файл «$fileName»"))

        runCatching {
            context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
                out.write(newContent.toByteArray(Charsets.UTF_8))
            } ?: context.contentResolver.openOutputStream(target.uri)?.use { out ->
                out.write(newContent.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Поток записи недоступен")
            safePath
        }
    }

    suspend fun deleteFile(treeUri: String, relativePath: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val safePath = WorkspaceDiffEngine.sanitizeRelativePath(relativePath).getOrElse {
            return@withContext Result.failure(it)
        }
        val doc = findDocByPath(treeUri, safePath)
            ?: return@withContext Result.failure(IllegalStateException("Файл «$safePath» не найден"))
        if (!doc.isDirectory) {
            val before = runCatching {
                context.contentResolver.openInputStream(doc.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }.getOrDefault("")
            db.workspaceSnapshotDao().insert(
                WorkspaceSnapshotEntity(
                    treeUri = treeUri,
                    relativePath = safePath,
                    contentBefore = before,
                    note = "Резервная копия перед удалением",
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        if (doc.delete()) Result.success(true)
        else Result.failure(IllegalStateException("Не удалось удалить «$safePath»"))
    }

    suspend fun restoreSnapshot(treeUri: String, snapshotId: Long): Result<String> = withContext(Dispatchers.IO) {
        val snap = db.workspaceSnapshotDao().getById(snapshotId)
            ?: return@withContext Result.failure(IllegalStateException("Снимок версии не найден"))
        writeFile(treeUri, snap.relativePath, snap.contentBefore, note = "Восстановление версии #${snap.id}")
    }

    suspend fun searchInProject(treeUri: String, query: String, maxHits: Int = 80): List<WorkspaceSearchHit> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return@withContext emptyList()
            val nodes = loadTree(treeUri, maxDepth = 5, maxNodes = 300)
                .filter { !it.isDirectory && ProjectAnalyzer.isTextSourceFile(it.name) && it.sizeBytes <= 400_000L }
            val hits = mutableListOf<WorkspaceSearchHit>()
            for (node in nodes) {
                if (hits.size >= maxHits) break
                val text = readFile(treeUri, node.relativePath, maxBytes = 250_000).getOrNull() ?: continue
                text.lines().forEachIndexed { idx, line ->
                    if (hits.size < maxHits && line.lowercase().contains(q)) {
                        hits.add(
                            WorkspaceSearchHit(
                                relativePath = node.relativePath,
                                lineNumber = idx + 1,
                                linePreview = line.trim().take(160)
                            )
                        )
                    }
                }
            }
            hits
        }

    suspend fun indexProject(treeUri: String): Result<Int> = withContext(Dispatchers.IO) {
        val nodes = loadTree(treeUri, maxDepth = 5, maxNodes = 250)
            .filter { !it.isDirectory && ProjectAnalyzer.isTextSourceFile(it.name) && it.sizeBytes <= 350_000L }
        val entries = mutableListOf<WorkspaceIndexEntity>()
        val now = System.currentTimeMillis()
        for (node in nodes) {
            val text = readFile(treeUri, node.relativePath, maxBytes = 200_000).getOrNull() ?: continue
            val analyzed = ProjectAnalyzer.analyzeFile(node.relativePath, text)
            entries.add(
                WorkspaceIndexEntity(
                    id = "${treeUri.hashCode()}:${analyzed.relativePath}",
                    treeUri = treeUri,
                    relativePath = analyzed.relativePath,
                    language = analyzed.language,
                    lineCount = analyzed.lineCount,
                    symbolsJson = json.encodeToString(analyzed.symbols),
                    importsJson = json.encodeToString(analyzed.imports),
                    summary = analyzed.summary,
                    contentHash = analyzed.contentHash,
                    updatedAt = now
                )
            )
        }
        db.workspaceIndexDao().clearForTree(treeUri)
        if (entries.isNotEmpty()) db.workspaceIndexDao().upsertAll(entries)
        Result.success(entries.size)
    }

    suspend fun buildRagContext(treeUri: String, query: String, charBudget: Int = 4500): String =
        withContext(Dispatchers.IO) {
            val nodes = loadTree(treeUri, maxDepth = 4, maxNodes = 160)
                .filter { !it.isDirectory && ProjectAnalyzer.isTextSourceFile(it.name) && it.sizeBytes <= 200_000L }
            val pairs = mutableListOf<Pair<AnalyzedFile, String>>()
            for (n in nodes.take(80)) {
                val content = readFile(treeUri, n.relativePath, maxBytes = 120_000).getOrNull() ?: continue
                pairs.add(ProjectAnalyzer.analyzeFile(n.relativePath, content) to content)
            }
            val snippets = ProjectAnalyzer.retrieveRelevantContext(query, pairs, charBudget)
            if (snippets.isEmpty()) return@withContext ""
            buildString {
                appendLine("Релевантные фрагменты проекта:")
                snippets.forEach { s ->
                    appendLine("\n### ${s.relativePath} (${s.language})")
                    appendLine(s.snippet)
                }
            }.trim()
        }

    suspend fun scaffoldProject(treeUri: String, kind: ProjectScaffoldKind, appName: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val cleanName = appName.trim().replace(Regex("[^A-Za-z0-9_-]"), "").ifEmpty { "KotoProject" }
            val files: Map<String, String> = when (kind) {
                ProjectScaffoldKind.WEB_APP -> mapOf(
                    "$cleanName/index.html" to """
                        <!doctype html>
                        <html lang="ru">
                        <head>
                          <meta charset="utf-8" />
                          <meta name="viewport" content="width=device-width,initial-scale=1" />
                          <title>$cleanName</title>
                          <link rel="stylesheet" href="style.css" />
                        </head>
                        <body>
                          <main class="glass">
                            <h1>$cleanName</h1>
                            <p>Создано в Koto Workspace.</p>
                            <button id="action">Нажать</button>
                          </main>
                          <script src="app.js"></script>
                        </body>
                        </html>
                    """.trimIndent(),
                    "$cleanName/style.css" to """
                        body { margin: 0; font-family: system-ui, sans-serif; min-height: 100vh; display: grid; place-items: center; background: #eaedf1; color: #16191e; }
                        .glass { padding: 32px; border-radius: 24px; background: rgba(255,255,255,0.72); border: 1px solid rgba(255,255,255,0.9); box-shadow: 0 20px 40px rgba(0,0,0,0.08); }
                        button { padding: 10px 18px; border-radius: 12px; border: 0; background: #16191e; color: #fff; cursor: pointer; }
                    """.trimIndent(),
                    "$cleanName/app.js" to """
                        document.getElementById('action')?.addEventListener('click', () => {
                          console.log('$cleanName ready');
                        });
                    """.trimIndent()
                )
                ProjectScaffoldKind.PYTHON_TOOL -> mapOf(
                    "$cleanName/main.py" to """
                        def greet(name: str) -> str:
                            return f"Привет, {name}!"

                        if __name__ == "__main__":
                            print(greet("$cleanName"))
                    """.trimIndent(),
                    "$cleanName/test_main.py" to """
                        import unittest
                        from main import greet

                        class TestGreet(unittest.TestCase):
                            def test_greet(self):
                                self.assertEqual(greet("Koto"), "Привет, Koto!")

                        if __name__ == "__main__":
                            unittest.main()
                    """.trimIndent(),
                    "$cleanName/README.md" to "# $cleanName\n\nСоздано в Koto Workspace.\n"
                )
                ProjectScaffoldKind.ANDROID_COMPOSE -> mapOf(
                    "$cleanName/settings.gradle.kts" to """
                        pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
                        dependencyResolutionManagement { repositories { google(); mavenCentral() } }
                        rootProject.name = "$cleanName"
                        include(":app")
                    """.trimIndent(),
                    "$cleanName/build.gradle.kts" to """
                        plugins {
                            id("com.android.application") version "8.7.3" apply false
                            id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                            id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
                        }
                    """.trimIndent(),
                    "$cleanName/app/build.gradle.kts" to """
                        plugins {
                            id("com.android.application")
                            id("org.jetbrains.kotlin.android")
                            id("org.jetbrains.kotlin.plugin.compose")
                        }
                        android {
                            namespace = "com.example.${cleanName.lowercase()}"
                            compileSdk = 35
                            defaultConfig { applicationId = "com.example.${cleanName.lowercase()}"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "1.0" }
                            buildFeatures { compose = true }
                        }
                    """.trimIndent(),
                    "$cleanName/.github/workflows/build.yml" to """
                        name: Build APK
                        on: [push, workflow_dispatch]
                        jobs:
                          build:
                            runs-on: ubuntu-latest
                            steps:
                              - uses: actions/checkout@v4
                              - uses: actions/setup-java@v4
                                with: { distribution: temurin, java-version: '17' }
                              - run: chmod +x gradlew && ./gradlew assembleDebug
                    """.trimIndent(),
                    "$cleanName/README.md" to "# $cleanName\n\nЛокальная компиляция APK на телефоне недоступна без JDK/Android SDK — используйте `.github/workflows/build.yml` для облачной сборки.\n"
                )
            }
            var created = 0
            for ((path, content) in files) {
                if (writeFile(treeUri, path, content, note = "Шаблон ${kind.label}").isSuccess) created++
            }
            Result.success(created)
        }

    suspend fun exportProjectZip(treeUri: String, archiveBaseName: String = "koto-workspace"): Result<File> =
        withContext(Dispatchers.IO) {
            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val safeBase = archiveBaseName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "koto-workspace" }
            val outFile = File(exportDir, "${safeBase}_${UUID.randomUUID().toString().take(6)}.zip")
            val nodes = loadTree(treeUri, maxDepth = 6, maxNodes = 500).filter { !it.isDirectory }
            runCatching {
                ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                    zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                    for (node in nodes) {
                        val safe = WorkspaceDiffEngine.sanitizeRelativePath(node.relativePath).getOrNull() ?: continue
                        zos.putNextEntry(ZipEntry(safe))
                        context.contentResolver.openInputStream(Uri.parse(node.uriString))?.use { input ->
                            input.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
                }
                outFile
            }
        }

    private fun findDocByPath(treeUri: String, safeRelativePath: String): DocumentFile? {
        var current = DocumentFile.fromTreeUri(context, Uri.parse(treeUri)) ?: return null
        val segments = safeRelativePath.split('/')
        for (seg in segments) {
            current = current.findFile(seg) ?: return null
        }
        return current
    }

    private fun guessMime(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "json" -> "application/json"
        "xml" -> "application/xml"
        "html" -> "text/html"
        "css" -> "text/css"
        "js" -> "text/javascript"
        "md" -> "text/markdown"
        else -> "text/plain"
    }

    private fun java.io.InputStream.readNBytesCompat(maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        var read: Int
        while (read(buf).also { read = it } != -1) {
            val remaining = maxBytes - total
            if (remaining <= 0) break
            val toWrite = minOf(read, remaining)
            out.write(buf, 0, toWrite)
            total += toWrite
        }
        return out.toByteArray()
    }
}
