package com.koto.companion.workspace

import java.security.MessageDigest

data class AnalyzedFile(
    val relativePath: String,
    val language: String,
    val lineCount: Int,
    val symbols: List<String>,
    val imports: List<String>,
    val summary: String,
    val contentHash: String
)

data class ProjectRagSnippet(
    val relativePath: String,
    val language: String,
    val score: Double,
    val snippet: String,
    val symbols: List<String>
)

/**
 * Pure-JVM static project analyzer & local RAG ranker for conserving
 * local LLM context windows on large multi-file codebases.
 */
object ProjectAnalyzer {

    val ignoredDirs = setOf(
        ".git", "build", ".gradle", "node_modules", ".idea", "dist", "out", "__pycache__", ".venv"
    )

    val textExtensions = setOf(
        "kt", "kts", "java", "cpp", "cc", "c", "h", "hpp", "cmake", "py", "js", "jsx", "ts", "tsx",
        "html", "css", "json", "xml", "yml", "yaml", "md", "txt", "toml", "properties", "pro", "sh", "gradle"
    )

    fun isIgnoredSegment(segment: String): Boolean = segment in ignoredDirs

    private val secretExactNames = setOf(
        ".env", "local.properties", "google-services.json", "credentials.json",
        "id_rsa", "id_ed25519", "id_ecdsa", "keystore.properties", "secrets.json", "secrets.xml"
    )

    private val secretExtensions = setOf("jks", "keystore", "p12", "pfx", "pem", "key", "secret")

    private val secretValuePatterns = listOf(
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""sk-[0-9A-Za-z_\-]{16,}"""),
        Regex("""ghp_[0-9A-Za-z]{20,}"""),
        Regex("""(?i)Bearer\s+[0-9A-Za-z._\-]{16,}"""),
        Regex("""(?i)(api[_-]?key|secret|password|access[_-]?token|private[_-]?key)\s*[:=]\s*["']?[^"'\s,;]{8,}["']?""")
    )

    fun isSecretFile(relativePath: String): Boolean {
        val name = relativePath.substringAfterLast('/').lowercase()
        if (name in secretExactNames || name.startsWith(".env.")) return true
        if (name.startsWith("service-account") && name.endsWith(".json")) return true
        val ext = name.substringAfterLast('.', "")
        return ext in secretExtensions
    }

    fun scrubSecrets(content: String): String {
        var out = content
        secretValuePatterns.forEach { rx ->
            out = rx.replace(out) { m ->
                val g1 = m.groupValues.getOrNull(1).orEmpty()
                if (g1.isNotBlank()) "$g1=[REDACTED_SECRET]" else "[REDACTED_SECRET]"
            }
        }
        return out
    }

    fun computeContentHash(content: String): String = sha256Short(content)

    fun isTextSourceFile(fileName: String): Boolean {
        val lower = fileName.lowercase()
        if (isSecretFile(lower)) return false
        if (lower == "cmakelists.txt" || lower == "gradlew" || lower == "dockerfile" || lower == ".gitignore") return true
        val ext = lower.substringAfterLast('.', "")
        return ext in textExtensions
    }

    fun detectLanguage(relativePath: String): String {
        val lower = relativePath.lowercase()
        val fileName = lower.substringAfterLast('/')
        if (fileName == "cmakelists.txt") return "CMake"
        return when (lower.substringAfterLast('.', "")) {
            "kt", "kts" -> "Kotlin"
            "java" -> "Java"
            "cpp", "cc", "hpp" -> "C++"
            "c", "h" -> "C"
            "py" -> "Python"
            "js", "jsx" -> "JavaScript"
            "ts", "tsx" -> "TypeScript"
            "html" -> "HTML"
            "css" -> "CSS"
            "json" -> "JSON"
            "xml" -> "XML"
            "yml", "yaml" -> "YAML"
            "md" -> "Markdown"
            "toml" -> "TOML"
            "properties", "pro" -> "Config"
            "sh" -> "Shell"
            "gradle" -> "Gradle"
            else -> "Text"
        }
    }

    fun analyzeFile(relativePath: String, content: String): AnalyzedFile {
        val lang = detectLanguage(relativePath)
        val lines = content.lines()
        val symbols = extractSymbols(lang, content)
        val imports = extractImports(lang, content)
        val summary = buildSummary(relativePath, lang, lines.size, symbols, imports)
        return AnalyzedFile(
            relativePath = relativePath,
            language = lang,
            lineCount = lines.size,
            symbols = symbols.take(30),
            imports = imports.take(30),
            summary = summary,
            contentHash = sha256Short(content)
        )
    }

    fun extractSymbols(language: String, content: String): List<String> {
        val patterns = when (language) {
            "Kotlin", "Java" -> listOf(
                Regex("""\b(?:class|interface|object|enum\s+class|data\s+class|sealed\s+(?:class|interface))\s+([A-Za-z_][A-Za-z0-9_]*)"""),
                Regex("""\bfun\s+(?:<[^>]+>\s*)?([A-Za-z_][A-Za-z0-9_]*)\s*\(""")
            )
            "Python" -> listOf(
                Regex("""^\s*(?:class|def|async\s+def)\s+([A-Za-z_][A-Za-z0-9_]*)""", RegexOption.MULTILINE)
            )
            "JavaScript", "TypeScript" -> listOf(
                Regex("""\b(?:export\s+)?(?:default\s+)?(?:function|class|interface|type)\s+([A-Za-z_][A-Za-z0-9_]*)"""),
                Regex("""\b(?:export\s+)?const\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?:async\s*)?\(""")
            )
            "C++", "C" -> listOf(
                Regex("""\b(?:class|struct|namespace)\s+([A-Za-z_][A-Za-z0-9_]*)"""),
                Regex("""\b([A-Za-z_][A-Za-z0-9_]*)\s*\([^;{}]*\)\s*\{""")
            )
            else -> emptyList()
        }
        val out = LinkedHashSet<String>()
        patterns.forEach { rx ->
            rx.findAll(content).forEach { m ->
                val name = m.groupValues.getOrNull(1).orEmpty()
                if (name.length >= 2 && name !in setOf("if", "for", "while", "switch", "catch", "when")) {
                    out.add(name)
                }
            }
        }
        return out.toList()
    }

    fun extractImports(language: String, content: String): List<String> {
        val patterns = when (language) {
            "Kotlin", "Java" -> listOf(Regex("""^\s*import\s+([A-Za-z0-9_.*]+)""", RegexOption.MULTILINE))
            "Python" -> listOf(
                Regex("""^\s*from\s+([A-Za-z0-9_.]+)\s+import""", RegexOption.MULTILINE),
                Regex("""^\s*import\s+([A-Za-z0-9_.]+)""", RegexOption.MULTILINE)
            )
            "JavaScript", "TypeScript" -> listOf(
                Regex("""from\s+['"]([^'"]+)['"]"""),
                Regex("""require\(['"]([^'"]+)['"]\)""")
            )
            "C++", "C" -> listOf(Regex("""^\s*#include\s+["<]([^">]+)[">]""", RegexOption.MULTILINE))
            else -> emptyList()
        }
        val out = LinkedHashSet<String>()
        patterns.forEach { rx ->
            rx.findAll(content).forEach { m ->
                m.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { out.add(it) }
            }
        }
        return out.toList()
    }

    fun buildDependencyMap(files: List<AnalyzedFile>): Map<String, List<String>> {
        val pathByStem = files.associateBy {
            it.relativePath.substringAfterLast('/').substringBeforeLast('.')
        }
        return files.associate { f ->
            val deps = LinkedHashSet<String>()
            f.imports.forEach { imp ->
                val stem = imp.substringAfterLast('.').substringAfterLast('/').substringBeforeLast('.')
                val target = pathByStem[stem]
                if (target != null && target.relativePath != f.relativePath) {
                    deps.add(target.relativePath)
                }
            }
            f.relativePath to deps.toList()
        }
    }

    fun buildSummary(
        relativePath: String,
        language: String,
        lineCount: Int,
        symbols: List<String>,
        imports: List<String>
    ): String {
        val symPart = if (symbols.isEmpty()) "без явно выделенных символов"
        else "символы: ${symbols.take(8).joinToString(", ")}"
        val impPart = if (imports.isEmpty()) "" else " · импорты: ${imports.size}"
        return "$relativePath ($language, $lineCount строк) — $symPart$impPart"
    }

    /**
     * Ranks project files by keyword, path, symbol, and dependency relevance
     * and returns compact slices fitting strictly inside [charBudget].
     */
    fun retrieveRelevantContext(
        query: String,
        filesWithContent: List<Pair<AnalyzedFile, String>>,
        charBudget: Int = 5500
    ): List<ProjectRagSnippet> {
        val tokens = tokenize(query)
        if (tokens.isEmpty() || filesWithContent.isEmpty()) return emptyList()

        val scored = filesWithContent.mapNotNull { (meta, content) ->
            if (isSecretFile(meta.relativePath)) return@mapNotNull null
            val safeContent = scrubSecrets(content)
            val pathLower = meta.relativePath.lowercase()
            val symLower = meta.symbols.joinToString(" ").lowercase()
            val contentLower = safeContent.lowercase()
            var score = 0.0
            tokens.forEach { t ->
                if (pathLower.contains(t)) score += 6.0
                if (symLower.contains(t)) score += 4.5
                val hits = countOccurrences(contentLower, t, maxCount = 8)
                score += hits * 1.2
            }
            if (score <= 0.0) return@mapNotNull null
            val snippet = extractBestWindow(safeContent, tokens, maxChars = 1100)
            ProjectRagSnippet(
                relativePath = meta.relativePath,
                language = meta.language,
                score = score,
                snippet = snippet,
                symbols = meta.symbols.take(8)
            )
        }.sortedByDescending { it.score }

        val out = mutableListOf<ProjectRagSnippet>()
        var used = 0
        for (item in scored) {
            val cost = item.relativePath.length + item.snippet.length + 64
            if (out.isNotEmpty() && used + cost > charBudget) break
            out.add(item)
            used += cost
        }
        return out
    }

    private fun extractBestWindow(content: String, tokens: List<String>, maxChars: Int): String {
        if (content.length <= maxChars) return content
        val lines = content.lines()
        var bestIdx = 0
        var bestHits = -1
        lines.forEachIndexed { idx, line ->
            val l = line.lowercase()
            val hits = tokens.count { l.contains(it) }
            if (hits > bestHits) {
                bestHits = hits
                bestIdx = idx
            }
        }
        val startLine = (bestIdx - 8).coerceAtLeast(0)
        val sb = StringBuilder()
        var lineNo = startLine
        while (lineNo < lines.size && sb.length < maxChars) {
            sb.append(lineNo + 1).append(": ").append(lines[lineNo]).append('\n')
            lineNo++
        }
        return sb.toString().trimEnd()
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase()
            .split(Regex("[^a-zа-я0-9_]+"))
            .filter { it.length >= 2 }
            .distinct()
            .take(16)

    private fun countOccurrences(haystack: String, needle: String, maxCount: Int): Int {
        var count = 0
        var idx = 0
        while (count < maxCount) {
            val found = haystack.indexOf(needle, idx)
            if (found == -1) break
            count++
            idx = found + needle.length
        }
        return count
    }

    private fun sha256Short(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(text.toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }
}
