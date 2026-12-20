package com.koto.companion.workspace

enum class DiffLineKind { CONTEXT, ADDED, REMOVED, HEADER }

data class DiffLine(
    val kind: DiffLineKind,
    val text: String,
    val oldLine: Int? = null,
    val newLine: Int? = null
)

/**
 * Pure-JVM unified diff generator and strict workspace path sanitizer.
 * Ensures agent and IDE operations can never escape the user-granted SAF folder.
 */
object WorkspaceDiffEngine {

    /**
     * Normalizes a relative path inside the workspace and rejects path traversal (`..`),
     * leading slashes, drive prefixes, backslashes, or null bytes.
     */
    fun sanitizeRelativePath(raw: String): Result<String> {
        val trimmed = raw.trim().replace('\\', '/')
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Пустой путь файла"))
        if (trimmed.contains('\u0000')) return Result.failure(IllegalArgumentException("Недопустимый символ в пути"))
        if (trimmed.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(trimmed)) {
            return Result.failure(IllegalArgumentException("Абсолютные пути запрещены вне SAF-пространства"))
        }
        val segments = trimmed.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty()) return Result.failure(IllegalArgumentException("Некорректный путь файла"))
        if (segments.any { it == ".." }) {
            return Result.failure(IllegalArgumentException("Выход за пределы папки проекта (..) запрещён"))
        }
        return Result.success(segments.joinToString("/"))
    }

    /**
     * Computes a readable line-level diff using Myers-free LCS DP bounded for mobile memory.
     */
    fun computeDiff(filePath: String, before: String, after: String): List<DiffLine> {
        val oldLines = if (before.isEmpty()) emptyList() else before.lines()
        val newLines = if (after.isEmpty()) emptyList() else after.lines()
        val result = mutableListOf(
            DiffLine(DiffLineKind.HEADER, "--- a/$filePath"),
            DiffLine(DiffLineKind.HEADER, "+++ b/$filePath")
        )

        if (before == after) {
            result.add(DiffLine(DiffLineKind.CONTEXT, "(без изменений)"))
            return result
        }

        // Bound LCS matrix size to avoid memory spikes on huge files
        val m = oldLines.size
        val n = newLines.size
        if (m * n > 250_000) {
            oldLines.take(200).forEachIndexed { idx, line ->
                result.add(DiffLine(DiffLineKind.REMOVED, line, oldLine = idx + 1))
            }
            newLines.take(200).forEachIndexed { idx, line ->
                result.add(DiffLine(DiffLineKind.ADDED, line, newLine = idx + 1))
            }
            return result
        }

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    result.add(DiffLine(DiffLineKind.CONTEXT, oldLines[i], oldLine = i + 1, newLine = j + 1))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result.add(DiffLine(DiffLineKind.REMOVED, oldLines[i], oldLine = i + 1))
                    i++
                }
                else -> {
                    result.add(DiffLine(DiffLineKind.ADDED, newLines[j], newLine = j + 1))
                    j++
                }
            }
        }
        while (i < m) {
            result.add(DiffLine(DiffLineKind.REMOVED, oldLines[i], oldLine = i + 1))
            i++
        }
        while (j < n) {
            result.add(DiffLine(DiffLineKind.ADDED, newLines[j], newLine = j + 1))
            j++
        }
        return result
    }

    fun formatUnified(lines: List<DiffLine>): String = lines.joinToString("\n") { d ->
        when (d.kind) {
            DiffLineKind.HEADER -> d.text
            DiffLineKind.ADDED -> "+ ${d.text}"
            DiffLineKind.REMOVED -> "- ${d.text}"
            DiffLineKind.CONTEXT -> "  ${d.text}"
        }
    }
}
