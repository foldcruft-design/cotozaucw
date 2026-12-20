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
        if (snap.treeUri != treeUri) {
            return@withContext Result.failure(IllegalStateException("Снимок принадлежит другому проекту."))
        }
        writeFile(treeUri, snap.relativePath, snap.contentBefore, note = "Восстановление версии #${snap.id}")
    }

    suspend fun searchInProject(treeUri: String, query: String, maxHits: Int = 80): List<WorkspaceSearchHit> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return@withContext emptyList()
            val nodes = loadTree(treeUri, maxDepth = 6, maxNodes = 600)
                .filter {
                    !it.isDirectory &&
                        !ProjectAnalyzer.isSecretFile(it.relativePath) &&
                        ProjectAnalyzer.isTextSourceFile(it.name) &&
                        it.sizeBytes <= 400_000L
                }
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
                                linePreview = ProjectAnalyzer.scrubSecrets(line.trim()).take(160)
                            )
                        )
                    }
                }
            }
            hits
        }

    /**
     * Incrementally indexes text source files inside [treeUri], skipping secret files
     * and reusing cached index records whenever contentHash is unchanged.
     */
    suspend fun indexProject(treeUri: String): Result<Int> = withContext(Dispatchers.IO) {
        val nodes = loadTree(treeUri, maxDepth = 6, maxNodes = 600)
            .filter {
                !it.isDirectory &&
                    !ProjectAnalyzer.isSecretFile(it.relativePath) &&
                    ProjectAnalyzer.isTextSourceFile(it.name) &&
                    it.sizeBytes <= 350_000L
            }
        val existingByPath = db.workspaceIndexDao().getForTree(treeUri).associateBy { it.relativePath }
        val updatedEntries = mutableListOf<WorkspaceIndexEntity>()
        val now = System.currentTimeMillis()
        var unchangedCount = 0

        for (node in nodes) {
            val text = readFile(treeUri, node.relativePath, maxBytes = 200_000).getOrNull() ?: continue
            val hash = ProjectAnalyzer.computeContentHash(text)
            val prev = existingByPath[node.relativePath]
            if (prev != null && prev.contentHash == hash) {
                updatedEntries.add(prev)
                unchangedCount++
                continue
            }
            val analyzed = ProjectAnalyzer.analyzeFile(node.relativePath, text)
            updatedEntries.add(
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
        // Keep strictly files belonging to this project treeUri
        db.workspaceIndexDao().clearForTree(treeUri)
        if (updatedEntries.isNotEmpty()) db.workspaceIndexDao().upsertAll(updatedEntries)
        Result.success(updatedEntries.size)
    }

    suspend fun buildRagContext(treeUri: String, query: String, charBudget: Int = 4500): String =
        withContext(Dispatchers.IO) {
            val nodes = loadTree(treeUri, maxDepth = 5, maxNodes = 240)
                .filter {
                    !it.isDirectory &&
                        !ProjectAnalyzer.isSecretFile(it.relativePath) &&
                        ProjectAnalyzer.isTextSourceFile(it.name) &&
                        it.sizeBytes <= 200_000L
                }
            val pairs = mutableListOf<Pair<AnalyzedFile, String>>()
            for (n in nodes.take(100)) {
                val content = readFile(treeUri, n.relativePath, maxBytes = 120_000).getOrNull() ?: continue
                val safe = ProjectAnalyzer.scrubSecrets(content)
                pairs.add(ProjectAnalyzer.analyzeFile(n.relativePath, safe) to safe)
            }
            val snippets = ProjectAnalyzer.retrieveRelevantContext(query, pairs, charBudget)
            if (snippets.isEmpty()) return@withContext ""
            buildString {
                appendLine("Релевантные фрагменты проекта (секреты скрыты):")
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
                ProjectScaffoldKind.ANDROID_COMPOSE -> {
                    val pkg = "com.example.${cleanName.lowercase()}"
                    val pkgPath = pkg.replace('.', '/')
                    mapOf(
                        "$cleanName/settings.gradle.kts" to """
                            pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
                            dependencyResolutionManagement { repositories { google(); mavenCentral() } }
                            rootProject.name = "$cleanName"
                            include(":app")
                        """.trimIndent(),
                        "$cleanName/gradle.properties" to """
                            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
                            android.useAndroidX=true
                            kotlin.code.style=official
                        """.trimIndent(),
                        "$cleanName/gradle/wrapper/gradle-wrapper.properties" to """
                            distributionBase=GRADLE_USER_HOME
                            distributionPath=wrapper/dists
                            distributionUrl=https\://services.gradle.org/distributions/gradle-8.10.2-bin.zip
                            networkTimeout=10000
                            validateDistributionUrl=true
                            zipStoreBase=GRADLE_USER_HOME
                            zipStorePath=wrapper/dists
                        """.trimIndent(),
                        "$cleanName/gradlew" to """
                            #!/bin/sh
                            exec gradle "$@"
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
                                namespace = "$pkg"
                                compileSdk = 35
                                defaultConfig { applicationId = "$pkg"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "1.0" }
                                buildFeatures { compose = true }
                                compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
                                kotlinOptions { jvmTarget = "17" }
                            }
                        """.trimIndent(),
                        "$cleanName/app/src/main/AndroidManifest.xml" to """
                            <?xml version="1.0" encoding="utf-8"?>
                            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                                <application android:label="$cleanName">
                                    <activity android:name=".MainActivity" android:exported="true">
                                        <intent-filter>
                                            <action android:name="android.intent.action.MAIN" />
                                            <category android:name="android.intent.category.LAUNCHER" />
                                        </intent-filter>
                                    </activity>
                                </application>
                            </manifest>
                        """.trimIndent(),
                        "$cleanName/app/src/main/java/$pkgPath/MainActivity.kt" to """
                            package $pkg

                            import android.os.Bundle
                            import androidx.activity.ComponentActivity
                            import androidx.activity.compose.setContent
                            import androidx.compose.material3.Text

                            class MainActivity : ComponentActivity() {
                                override fun onCreate(savedInstanceState: Bundle?) {
                                    super.onCreate(savedInstanceState)
                                    setContent { Text("$cleanName готов") }
                                }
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
                                  - uses: gradle/actions/setup-gradle@v4
                                    with: { gradle-version: '8.10.2' }
                                  - run: gradle assembleDebug
                        """.trimIndent(),
                        "$cleanName/README.md" to "# $cleanName\n\nПроект Android Compose с конфигурацией Gradle Wrapper 8.10.2 и `.github/workflows/build.yml`.\nПримечание: для запуска `./gradlew` локально с офлайн-обёрткой добавьте `gradle-wrapper.jar` командой `gradle wrapper`.\n"
                    )
                }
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
            val nodes = loadTree(treeUri, maxDepth = 8, maxNodes = 2000).filter {
                !it.isDirectory && !ProjectAnalyzer.isSecretFile(it.relativePath)
            }
            runCatching {
                var addedCount = 0
                var skippedCount = 0
                ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                    zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                    for (node in nodes) {
                        val safe = WorkspaceDiffEngine.sanitizeRelativePath(node.relativePath).getOrNull()
                        if (safe == null) {
                            skippedCount++
                            continue
                        }
                        val ins = context.contentResolver.openInputStream(Uri.parse(node.uriString))
                        if (ins == null) {
                            skippedCount++
                            continue
                        }
                        zos.putNextEntry(ZipEntry(safe))
                        ins.use { input -> input.copyTo(zos) }
                        zos.closeEntry()
                        addedCount++
                    }
                    zos.finish()
                }
                if (nodes.isNotEmpty() && addedCount == 0) {
                    outFile.delete()
                    throw IllegalStateException("Не удалось добавить ни одного файла в ZIP (пропущено: $skippedCount).")
                }
                if (skippedCount > 0) {
                    outFile.delete()
                    throw IllegalStateException("Экспорт ZIP прерван: не прочитано файлов: $skippedCount из ${nodes.size}.")
                }
                if (!outFile.exists() || outFile.length() == 0L) {
                    throw IllegalStateException("Созданный ZIP-архив пуст.")
                }
                outFile
            }.onFailure {
                runCatching { outFile.delete() }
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
