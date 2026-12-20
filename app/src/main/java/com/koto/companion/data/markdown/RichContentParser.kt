package com.koto.companion.data.markdown

import com.koto.companion.data.localai.StreamingThinkingFilter

/* ============================================================
 * Rich Markdown / GFM / LaTeX / Code / Plot AST & Pure-JVM Parser
 * ============================================================ */

sealed interface RichBlock {
    data class Heading(val level: Int, val inlines: List<InlineSpan>) : RichBlock
    data class Paragraph(val inlines: List<InlineSpan>) : RichBlock
    data class BulletList(val items: List<List<InlineSpan>>) : RichBlock
    data class OrderedList(val items: List<Pair<Int, List<InlineSpan>>>) : RichBlock
    data class TaskList(val items: List<Pair<Boolean, List<InlineSpan>>>) : RichBlock
    data class Blockquote(val blocks: List<RichBlock>) : RichBlock
    data class Table(val headers: List<List<InlineSpan>>, val rows: List<List<List<InlineSpan>>>) : RichBlock
    data class CodeBlock(val language: String, val code: String, val isComplete: Boolean) : RichBlock
    data class MathBlock(val latex: String, val isComplete: Boolean) : RichBlock
    data class PlotBlock(val spec: PlotSpec, val raw: String, val isComplete: Boolean) : RichBlock
    data object Divider : RichBlock
}

sealed interface InlineSpan {
    data class Text(val text: String) : InlineSpan
    data class Bold(val children: List<InlineSpan>) : InlineSpan
    data class Italic(val children: List<InlineSpan>) : InlineSpan
    data class Strike(val children: List<InlineSpan>) : InlineSpan
    data class Code(val code: String) : InlineSpan
    data class InlineMath(val latex: String) : InlineSpan
    data class Link(val label: String, val url: String) : InlineSpan
}

data class PlotSpec(
    val title: String = "График функции",
    val expression: String,
    val xMin: Double = -6.283185,
    val xMax: Double = 6.283185
)

object RichMarkdownParser {

    fun parseBlocks(rawMarkdown: String, isStreaming: Boolean = false): List<RichBlock> {
        val cleaned = StreamingThinkingFilter.stripThinkingBlocks(rawMarkdown)
        if (cleaned.isEmpty()) return emptyList()
        val lines = cleaned.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<RichBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code / plot block ```lang
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim().lowercase()
                val buf = mutableListOf<String>()
                var closed = false
                i++
                while (i < lines.size) {
                    if (lines[i].trim().startsWith("```")) {
                        closed = true
                        i++
                        break
                    }
                    buf.add(lines[i])
                    i++
                }
                val body = buf.joinToString("\n")
                if (lang == "plot" || lang == "graph" || lang == "chart") {
                    val spec = PlotSpecParser.parse(body)
                    if (spec != null) {
                        blocks.add(RichBlock.PlotBlock(spec, body, isComplete = closed || !isStreaming))
                    } else {
                        blocks.add(RichBlock.CodeBlock(lang, body, isComplete = closed || !isStreaming))
                    }
                } else {
                    blocks.add(RichBlock.CodeBlock(lang, body, isComplete = closed || !isStreaming))
                }
                continue
            }

            // Block math $$ ... $$ or \[ ... \]
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                val isDollar = trimmed.startsWith("$$")
                val openToken = if (isDollar) "$$" else "\\["
                val closeToken = if (isDollar) "$$" else "\\]"
                val afterOpen = trimmed.removePrefix(openToken)
                val closeSameLine = afterOpen.indexOf(closeToken)
                if (closeSameLine >= 0 && afterOpen.isNotEmpty()) {
                    val latex = afterOpen.substring(0, closeSameLine).trim()
                    if (latex.isNotEmpty()) blocks.add(RichBlock.MathBlock(latex, isComplete = true))
                    val rest = afterOpen.substring(closeSameLine + closeToken.length).trim()
                    if (rest.isNotEmpty()) blocks.add(RichBlock.Paragraph(parseInlines(rest, isStreaming)))
                    i++
                    continue
                }
                val buf = mutableListOf<String>()
                if (afterOpen.isNotBlank()) buf.add(afterOpen)
                var closed = false
                i++
                while (i < lines.size) {
                    val cur = lines[i]
                    val idx = cur.indexOf(closeToken)
                    if (idx >= 0) {
                        val before = cur.substring(0, idx)
                        if (before.isNotBlank()) buf.add(before)
                        closed = true
                        i++
                        break
                    }
                    buf.add(cur)
                    i++
                }
                val latex = buf.joinToString("\n").trim()
                if (latex.isNotEmpty()) {
                    blocks.add(RichBlock.MathBlock(latex, isComplete = closed || !isStreaming))
                }
                continue
            }

            // Horizontal divider
            if (Regex("""^(?:---+|___+|\*\*\*+)$""").matches(trimmed)) {
                blocks.add(RichBlock.Divider)
                i++
                continue
            }

            // Headings # .. ######
            val hMatch = Regex("""^(#{1,6})\s+(.*)$""").matchEntire(trimmed)
            if (hMatch != null) {
                blocks.add(
                    RichBlock.Heading(
                        level = hMatch.groupValues[1].length,
                        inlines = parseInlines(hMatch.groupValues[2].trim(), isStreaming)
                    )
                )
                i++
                continue
            }

            // Blockquote >
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").removePrefix(" "))
                    i++
                }
                blocks.add(RichBlock.Blockquote(parseBlocks(quoteLines.joinToString("\n"), isStreaming)))
                continue
            }

            // GFM Table: header row + separator row |---|---|
            if (trimmed.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
                val headers = splitTableRow(line).map { parseInlines(it, isStreaming) }
                i += 2
                val rows = mutableListOf<List<List<InlineSpan>>>()
                while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                    val cells = splitTableRow(lines[i]).map { parseInlines(it, isStreaming) }
                    rows.add(cells)
                    i++
                }
                blocks.add(RichBlock.Table(headers, rows))
                continue
            }

            // Task list - [ ] / - [x]
            if (Regex("""^[-*+]\s+\[[ xX]]\s+.*$""").matches(trimmed)) {
                val items = mutableListOf<Pair<Boolean, List<InlineSpan>>>()
                while (i < lines.size) {
                    val m = Regex("""^[-*+]\s+\[([ xX])]\s+(.*)$""").matchEntire(lines[i].trim()) ?: break
                    val done = m.groupValues[1].equals("x", ignoreCase = true)
                    items.add(done to parseInlines(m.groupValues[2].trim(), isStreaming))
                    i++
                }
                blocks.add(RichBlock.TaskList(items))
                continue
            }

            // Unordered list - / * / +
            if (Regex("""^[-*+•]\s+.*$""").matches(trimmed)) {
                val items = mutableListOf<List<InlineSpan>>()
                while (i < lines.size) {
                    val m = Regex("""^[-*+•]\s+(.*)$""").matchEntire(lines[i].trim()) ?: break
                    items.add(parseInlines(m.groupValues[1].trim(), isStreaming))
                    i++
                }
                blocks.add(RichBlock.BulletList(items))
                continue
            }

            // Ordered list 1. / 2)
            if (Regex("""^\d+[.)]\s+.*$""").matches(trimmed)) {
                val items = mutableListOf<Pair<Int, List<InlineSpan>>>()
                while (i < lines.size) {
                    val m = Regex("""^(\d+)[.)]\s+(.*)$""").matchEntire(lines[i].trim()) ?: break
                    items.add((m.groupValues[1].toIntOrNull() ?: (items.size + 1)) to parseInlines(m.groupValues[2].trim(), isStreaming))
                    i++
                }
                blocks.add(RichBlock.OrderedList(items))
                continue
            }

            // Regular paragraph — gather consecutive plain lines
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i].trim()
                if (cur.isEmpty() ||
                    cur.startsWith("```") ||
                    cur.startsWith("$$") ||
                    cur.startsWith("\\[") ||
                    cur.startsWith("#") ||
                    cur.startsWith(">") ||
                    Regex("""^(?:---+|___+|\*\*\*+)$""").matches(cur) ||
                    Regex("""^[-*+•]\s+.*$""").matches(cur) ||
                    Regex("""^\d+[.)]\s+.*$""").matches(cur) ||
                    (cur.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1]))
                ) break
                paraLines.add(lines[i].trimEnd())
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(RichBlock.Paragraph(parseInlines(paraLines.joinToString("\n"), isStreaming)))
            }
        }
        return blocks
    }

    private fun isTableSeparator(line: String): Boolean {
        val t = line.trim().trim('|')
        if (!t.contains('-')) return false
        return t.split('|').all { cell ->
            Regex("""^\s*:?-{2,}:?\s*$""").matches(cell)
        }
    }

    private fun splitTableRow(line: String): List<String> {
        val t = line.trim().removePrefix("|").removeSuffix("|")
        return t.split('|').map { it.trim() }
    }

    fun parseInlines(input: String, isStreaming: Boolean = false): List<InlineSpan> {
        val out = mutableListOf<InlineSpan>()
        val textBuf = StringBuilder()
        var i = 0
        val n = input.length

        fun flushText() {
            if (textBuf.isNotEmpty()) {
                out.add(InlineSpan.Text(textBuf.toString()))
                textBuf.clear()
            }
        }

        while (i < n) {
            val ch = input[i]

            // Inline math \( ... \)
            if (ch == '\\' && i + 1 < n && input[i + 1] == '(') {
                val close = input.indexOf("\\)", i + 2)
                if (close > i + 2) {
                    flushText()
                    out.add(InlineSpan.InlineMath(input.substring(i + 2, close).trim()))
                    i = close + 2
                    continue
                }
            }

            // Inline chemistry \ce{...} outside $
            if (ch == '\\' && input.startsWith("\\ce{", i)) {
                val close = findMatchingBrace(input, i + 3)
                if (close > i + 3) {
                    flushText()
                    out.add(InlineSpan.InlineMath(input.substring(i, close + 1)))
                    i = close + 1
                    continue
                }
            }

            // Inline math $...$ (avoid matching currency like "$5 and $10" with spaces after $)
            if (ch == '$' && (i + 1 < n && input[i + 1] != '$' && !input[i + 1].isWhitespace())) {
                val close = findInlineMathClose(input, i + 1)
                if (close > i + 1) {
                    val expr = input.substring(i + 1, close).trim()
                    if (expr.isNotEmpty()) {
                        flushText()
                        out.add(InlineSpan.InlineMath(expr))
                        i = close + 1
                        continue
                    }
                } else if (isStreaming) {
                    // During streaming, render partial inline math cleanly without flashing raw '$'
                    val partial = input.substring(i + 1).trim()
                    if (partial.isNotEmpty() && !partial.contains('\n')) {
                        flushText()
                        out.add(InlineSpan.InlineMath(partial))
                        return out
                    }
                }
            }

            // Inline code `...`
            if (ch == '`') {
                val close = input.indexOf('`', i + 1)
                if (close > i + 1) {
                    flushText()
                    out.add(InlineSpan.Code(input.substring(i + 1, close)))
                    i = close + 1
                    continue
                } else if (isStreaming) {
                    flushText()
                    out.add(InlineSpan.Code(input.substring(i + 1)))
                    return out
                }
            }

            // Links [label](url)
            if (ch == '[') {
                val closeBracket = input.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && input[closeBracket + 1] == '(') {
                    val closeParen = input.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        flushText()
                        val label = input.substring(i + 1, closeBracket)
                        val url = input.substring(closeBracket + 2, closeParen)
                        out.add(InlineSpan.Link(label, url))
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Bold **...** or __...__
            if ((input.startsWith("**", i) || input.startsWith("__", i))) {
                val delim = input.substring(i, i + 2)
                val close = input.indexOf(delim, i + 2)
                if (close > i + 2) {
                    flushText()
                    out.add(InlineSpan.Bold(parseInlines(input.substring(i + 2, close), isStreaming)))
                    i = close + 2
                    continue
                } else if (isStreaming && i + 2 < n) {
                    flushText()
                    out.add(InlineSpan.Bold(parseInlines(input.substring(i + 2), true)))
                    return out
                }
            }

            // Strikethrough ~~...~~
            if (input.startsWith("~~", i)) {
                val close = input.indexOf("~~", i + 2)
                if (close > i + 2) {
                    flushText()
                    out.add(InlineSpan.Strike(parseInlines(input.substring(i + 2, close), isStreaming)))
                    i = close + 2
                    continue
                }
            }

            // Italic *...* (not part of **)
            if (ch == '*' && (i + 1 < n && !input[i + 1].isWhitespace() && input[i + 1] != '*')) {
                val close = input.indexOf('*', i + 1)
                if (close > i + 1 && !input[close - 1].isWhitespace()) {
                    flushText()
                    out.add(InlineSpan.Italic(parseInlines(input.substring(i + 1, close), isStreaming)))
                    i = close + 1
                    continue
                }
            }

            textBuf.append(ch)
            i++
        }
        flushText()
        return out
    }

    private fun findInlineMathClose(s: String, start: Int): Int {
        var i = start
        while (i < s.length) {
            val c = s[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == '$' && !s[i - 1].isWhitespace()) return i
            if (c == '\n') return -1
            i++
        }
        return -1
    }

    internal fun findMatchingBrace(s: String, openIdx: Int): Int {
        var depth = 0
        var i = openIdx
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i += 2
                '{' -> { depth++; i++ }
                '}' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }
                else -> i++
            }
        }
        return -1
    }
}

/* ============================================================
 * Plot Block Parser (for offline Compose Canvas & Overlay View)
 * ============================================================ */

object PlotSpecParser {
    fun parse(body: String): PlotSpec? {
        var expr = ""
        var title = "График функции"
        var xMin = -6.283185
        var xMax = 6.283185

        for (rawLine in body.lines()) {
            val l = rawLine.trim()
            if (l.isEmpty() || l.startsWith("#")) continue
            val kv = l.split(':', limit = 2)
            if (kv.size == 2) {
                val k = kv[0].trim().lowercase()
                val v = kv[1].trim()
                when (k) {
                    "expr", "expression", "f", "y", "function" -> expr = v.removePrefix("y=").removePrefix("y =").removePrefix("f(x)=").removePrefix("f(x) =").trim()
                    "title", "label" -> title = v.trim('"')
                    "min", "xmin", "from" -> v.replace(',', '.').toDoubleOrNull()?.let { xMin = it }
                    "max", "xmax", "to" -> v.replace(',', '.').toDoubleOrNull()?.let { xMax = it }
                    "range" -> {
                        val parts = v.replace("[", "").replace("]", "").split("..", ",", ";").mapNotNull { it.trim().toDoubleOrNull() }
                        if (parts.size == 2) { xMin = parts[0]; xMax = parts[1] }
                    }
                }
            } else if (l.startsWith("y=") || l.startsWith("y =") || l.startsWith("f(x)=") || l.startsWith("f(x) =")) {
                expr = l.substringAfter('=').trim()
            } else if (expr.isEmpty()) {
                expr = l
            }
        }
        if (expr.isBlank() || xMax <= xMin) return null
        return PlotSpec(title = title, expression = expr, xMin = xMin, xMax = xMax)
    }
}

/* ============================================================
 * LaTeX AST Parser (100% offline, zero raw commands displayed)
 * ============================================================ */

sealed interface LatexNode {
    data class Seq(val items: List<LatexNode>) : LatexNode
    data class Text(val value: String, val italic: Boolean = false, val bold: Boolean = false) : LatexNode
    data class Frac(val num: LatexNode, val den: LatexNode) : LatexNode
    data class Sqrt(val radicand: LatexNode, val index: LatexNode? = null) : LatexNode
    data class Script(val base: LatexNode, val sub: LatexNode? = null, val sup: LatexNode? = null) : LatexNode
    data class BigOp(val symbol: String, val lower: LatexNode? = null, val upper: LatexNode? = null) : LatexNode
    data class Matrix(val rows: List<List<LatexNode>>, val kind: String) : LatexNode // pmatrix|bmatrix|vmatrix|cases|matrix
    data class Accent(val base: LatexNode, val mark: String) : LatexNode
    data class Delim(val left: String, val body: LatexNode, val right: String) : LatexNode
}

object LatexAstParser {

    val GREEK_AND_SYMBOLS: Map<String, String> = mapOf(
        // Greek lowercase
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "varpi" to "ϖ", "rho" to "ρ", "varrho" to "ϱ",
        "sigma" to "σ", "varsigma" to "ς", "tau" to "τ", "upsilon" to "υ",
        "phi" to "φ", "varphi" to "ϕ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        // Greek uppercase
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        // Operators & relations
        "times" to "×", "div" to "÷", "cdot" to "·", "pm" to "±", "mp" to "∓",
        "ast" to "∗", "star" to "⋆", "circ" to "∘", "bullet" to "•",
        "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥", "neq" to "≠", "ne" to "≠",
        "approx" to "≈", "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "propto" to "∝",
        "ll" to "≪", "gg" to "≫", "perp" to "⊥", "parallel" to "∥",
        // Sets & logic
        "in" to "∈", "notin" to "∉", "ni" to "∋", "subset" to "⊂", "subseteq" to "⊆",
        "supset" to "⊃", "supseteq" to "⊇", "cup" to "∪", "cap" to "∩",
        "emptyset" to "∅", "varnothing" to "∅", "forall" to "∀", "exists" to "∃",
        "nexists" to "∄", "neg" to "¬", "land" to "∧", "lor" to "∨",
        "implies" to "⟹", "iff" to "⟺", "therefore" to "∴", "because" to "∵",
        // Calculus & special
        "infty" to "∞", "partial" to "∂", "nabla" to "∇", "hbar" to "ℏ",
        "ell" to "ℓ", "Re" to "ℜ", "Im" to "ℑ", "degree" to "°", "angle" to "∠",
        "triangle" to "△", "dots" to "…", "ldots" to "…", "cdots" to "⋯", "vdots" to "⋮",
        // Arrows
        "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "gets" to "←",
        "leftrightarrow" to "↔", "Rightarrow" to "⇒", "Leftarrow" to "⇐",
        "Leftrightarrow" to "⇔", "mapsto" to "↦", "uparrow" to "↑", "downarrow" to "↓",
        "rightleftharpoons" to "⇌",
        // Known functions (rendered upright)
        "sin" to "sin", "cos" to "cos", "tan" to "tan", "cot" to "cot",
        "sec" to "sec", "csc" to "csc", "arcsin" to "arcsin", "arccos" to "arccos",
        "arctan" to "arctan", "sinh" to "sinh", "cosh" to "cosh", "tanh" to "tanh",
        "ln" to "ln", "log" to "log", "lg" to "lg", "exp" to "exp",
        "det" to "det", "max" to "max", "min" to "min", "sup" to "sup", "inf" to "inf",
        "deg" to "deg", "dim" to "dim", "mod" to "mod", "tg" to "tg", "ctg" to "ctg",
        // Blackboard bold shortcuts
        "R" to "ℝ", "N" to "ℕ", "Z" to "ℤ", "Q" to "ℚ", "C" to "ℂ",
        // Delimiters & spacing
        "{" to "{", "}" to "}", "%" to "%", "_" to "_", "&" to " ",
        "quad" to "  ", "qquad" to "    ", "," to " ", ";" to " ", ":" to " ", "!" to ""
    )

    private val BIG_OPS = mapOf(
        "int" to "∫", "iint" to "∬", "iiint" to "∭", "oint" to "∮",
        "sum" to "∑", "prod" to "∏", "coprod" to "∐",
        "bigcup" to "⋃", "bigcap" to "⋂", "lim" to "lim"
    )

    private val SUB_DIGITS = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'n' to 'ₙ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ', 'x' to 'ₓ', 'a' to 'ₐ', 'e' to 'ₑ'
    )
    private val SUP_DIGITS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ'
    )

    fun parse(rawLatex: String): LatexNode {
        val cleaned = rawLatex.trim()
        if (cleaned.isEmpty()) return LatexNode.Text("")
        return Parser(cleaned).parseSeq(stopTokens = emptySet())
    }

    /**
     * Converts LaTeX into a clean human-readable Unicode mathematical string for inline text spans
     * and Android overlay fallbacks — zero raw `\frac` or `\sqrt` commands remain!
     */
    fun toPrettyUnicode(rawLatex: String): String {
        val node = parse(rawLatex)
        return renderUnicode(node).replace(Regex(" {2,}"), " ").trim()
    }

    fun formatChem(formula: String): String {
        val f = formula.trim()
            .replace("<->", "⇌")
            .replace("<=>", "⇌")
            .replace("->", "→")
            .replace("=>", "⇒")
            .replace("<-", "←")
        val sb = StringBuilder()
        var i = 0
        while (i < f.length) {
            val c = f[i]
            when {
                c == '^' -> {
                    if (i + 1 < f.length && f[i + 1] == '{') {
                        val end = RichMarkdownParser.findMatchingBrace(f, i + 1)
                        if (end > i + 1) {
                            f.substring(i + 2, end).forEach { sb.append(SUP_DIGITS[it] ?: it) }
                            i = end + 1
                            continue
                        }
                    }
                    if (i + 1 < f.length) {
                        sb.append(SUP_DIGITS[f[i + 1]] ?: f[i + 1])
                        i += 2
                        continue
                    }
                }
                c == '_' -> {
                    if (i + 1 < f.length && f[i + 1] == '{') {
                        val end = RichMarkdownParser.findMatchingBrace(f, i + 1)
                        if (end > i + 1) {
                            f.substring(i + 2, end).forEach { sb.append(SUB_DIGITS[it] ?: it) }
                            i = end + 1
                            continue
                        }
                    }
                    if (i + 1 < f.length) {
                        sb.append(SUB_DIGITS[f[i + 1]] ?: f[i + 1])
                        i += 2
                        continue
                    }
                }
                c.isDigit() && i > 0 && (f[i - 1].isLetter() || f[i - 1] == ')' || f[i - 1] == ']') -> {
                    sb.append(SUB_DIGITS[c] ?: c)
                }
                (c == '+' || c == '-') && i > 0 && (f[i - 1].isLetter() || f[i - 1].isDigit()) && (i == f.lastIndex || f[i + 1].isWhitespace()) -> {
                    sb.append(SUP_DIGITS[c] ?: c)
                }
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private fun renderUnicode(node: LatexNode): String = when (node) {
        is LatexNode.Seq -> node.items.joinToString("") { renderUnicode(it) }
        is LatexNode.Text -> node.value
        is LatexNode.Frac -> {
            val n = renderUnicode(node.num).trim()
            val d = renderUnicode(node.den).trim()
            val ns = if (n.length > 1 && n.any { it in "+- " }) "($n)" else n
            val ds = if (d.length > 1 && d.any { it in "+- " }) "($d)" else d
            "$ns⁄$ds"
        }
        is LatexNode.Sqrt -> {
            val r = renderUnicode(node.radicand).trim()
            val idx = node.index?.let { renderUnicode(it).map { c -> SUP_DIGITS[c] ?: c }.joinToString("") }.orEmpty()
            "${idx}√($r)"
        }
        is LatexNode.Script -> {
            val b = renderUnicode(node.base)
            val sub = node.sub?.let {
                val t = renderUnicode(it)
                if (t.all { c -> c in SUB_DIGITS }) t.map { c -> SUB_DIGITS[c]!! }.joinToString("")
                else "_($t)"
            }.orEmpty()
            val sup = node.sup?.let {
                val t = renderUnicode(it)
                if (t.all { c -> c in SUP_DIGITS }) t.map { c -> SUP_DIGITS[c]!! }.joinToString("")
                else "^($t)"
            }.orEmpty()
            "$b$sub$sup"
        }
        is LatexNode.BigOp -> {
            val lo = node.lower?.let { renderUnicode(it) }.orEmpty()
            val hi = node.upper?.let { renderUnicode(it) }.orEmpty()
            buildString {
                append(node.symbol)
                if (lo.isNotEmpty() || hi.isNotEmpty()) {
                    append('[')
                    if (lo.isNotEmpty()) append(lo)
                    if (hi.isNotEmpty()) append("..").append(hi)
                    append(']')
                }
                append(' ')
            }
        }
        is LatexNode.Matrix -> {
            val (l, r) = when (node.kind) {
                "pmatrix" -> "(" to ")"
                "bmatrix" -> "[" to "]"
                "vmatrix" -> "|" to "|"
                "cases" -> "{" to ""
                else -> "[" to "]"
            }
            val body = node.rows.joinToString("; ") { row -> row.joinToString(", ") { renderUnicode(it) } }
            "$l$body$r"
        }
        is LatexNode.Accent -> "${renderUnicode(node.base)}${node.mark}"
        is LatexNode.Delim -> "${node.left}${renderUnicode(node.body)}${node.right}"
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun parseSeq(stopTokens: Set<String>): LatexNode {
            val items = mutableListOf<LatexNode>()
            while (pos < s.length) {
                // Skip whitespace carefully: keep single space around operators
                if (s[pos].isWhitespace()) {
                    while (pos < s.length && s[pos].isWhitespace()) pos++
                    continue
                }
                if (stopTokens.any { s.startsWith(it, pos) }) break
                if (s[pos] == '}') break
                val atom = parseScriptedAtom() ?: break
                items.add(atom)
            }
            return when (items.size) {
                0 -> LatexNode.Text("")
                1 -> items[0]
                else -> LatexNode.Seq(items)
            }
        }

        private fun parseScriptedAtom(): LatexNode? {
            val base = parseAtom() ?: return null
            var sub: LatexNode? = null
            var sup: LatexNode? = null
            while (pos < s.length) {
                skipWs()
                when {
                    s.startsWith("\\limits", pos) -> pos += 7
                    s.startsWith("\\nolimits", pos) -> pos += 9
                    pos < s.length && s[pos] == '_' -> {
                        pos++
                        sub = parseGroupOrChar()
                    }
                    pos < s.length && s[pos] == '^' -> {
                        pos++
                        sup = parseGroupOrChar()
                    }
                    else -> break
                }
            }
            return if (base is LatexNode.BigOp && (sub != null || sup != null)) {
                base.copy(lower = sub ?: base.lower, upper = sup ?: base.upper)
            } else if (sub != null || sup != null) {
                LatexNode.Script(base, sub = sub, sup = sup)
            } else {
                base
            }
        }

        private fun parseAtom(): LatexNode? {
            skipWs()
            if (pos >= s.length) return null
            val ch = s[pos]

            if (ch == '{') {
                pos++
                val inner = parseSeq(setOf("}"))
                if (pos < s.length && s[pos] == '}') pos++
                return inner
            }

            if (ch == '\\') {
                return parseCommand()
            }

            // Friendly operators
            val mapped = when (ch) {
                '-' -> " − "
                '+' -> " + "
                '=' -> " = "
                else -> ch.toString()
            }
            pos++
            return LatexNode.Text(mapped, italic = ch.isLetter())
        }

        private fun parseCommand(): LatexNode {
            pos++ // consume '\'
            if (pos >= s.length) return LatexNode.Text("")
            val first = s[pos]
            if (!first.isLetter()) {
                pos++
                return LatexNode.Text(GREEK_AND_SYMBOLS[first.toString()] ?: first.toString())
            }
            val start = pos
            while (pos < s.length && s[pos].isLetter()) pos++
            val cmd = s.substring(start, pos)

            return when (cmd) {
                "frac", "dfrac", "tfrac", "cfrac" -> {
                    val num = parseGroupOrChar() ?: LatexNode.Text("")
                    val den = parseGroupOrChar() ?: LatexNode.Text("")
                    LatexNode.Frac(num, den)
                }
                "sqrt" -> {
                    skipWs()
                    var index: LatexNode? = null
                    if (pos < s.length && s[pos] == '[') {
                        pos++
                        val end = s.indexOf(']', pos)
                        if (end > pos) {
                            index = LatexAstParser.parse(s.substring(pos, end))
                            pos = end + 1
                        }
                    }
                    val rad = parseGroupOrChar() ?: LatexNode.Text("")
                    LatexNode.Sqrt(rad, index)
                }
                "ce" -> {
                    val raw = parseRawGroup()
                    LatexNode.Text(formatChem(raw))
                }
                "text", "textrm", "mathrm", "operatorname", "mbox" -> {
                    LatexNode.Text(parseRawGroup(), italic = false)
                }
                "mathbf", "textbf", "boldsymbol" -> {
                    val inner = parseGroupOrChar() ?: LatexNode.Text("")
                    if (inner is LatexNode.Text) inner.copy(bold = true, italic = false) else inner
                }
                "mathbb" -> {
                    val raw = parseRawGroup()
                    LatexNode.Text(GREEK_AND_SYMBOLS[raw] ?: raw)
                }
                "vec" -> LatexNode.Accent(parseGroupOrChar() ?: LatexNode.Text(""), "\u20D7")
                "bar", "overline" -> LatexNode.Accent(parseGroupOrChar() ?: LatexNode.Text(""), "\u0304")
                "hat" -> LatexNode.Accent(parseGroupOrChar() ?: LatexNode.Text(""), "\u0302")
                "tilde" -> LatexNode.Accent(parseGroupOrChar() ?: LatexNode.Text(""), "\u0303")
                "dot" -> LatexNode.Accent(parseGroupOrChar() ?: LatexNode.Text(""), "\u0307")
                "left" -> {
                    val l = parseDelimChar()
                    val body = parseSeq(setOf("\\right"))
                    val r = if (s.startsWith("\\right", pos)) {
                        pos += 6
                        parseDelimChar()
                    } else ""
                    LatexNode.Delim(l, body, r)
                }
                "right" -> {
                    parseDelimChar()
                    LatexNode.Text("")
                }
                "begin" -> {
                    val env = parseRawGroup().trim()
                    val endTag = "\\end{$env}"
                    val endIdx = s.indexOf(endTag, pos)
                    val body = if (endIdx >= 0) s.substring(pos, endIdx) else s.substring(pos)
                    pos = if (endIdx >= 0) endIdx + endTag.length else s.length
                    val rows = body.split("\\\\")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .map { rowStr ->
                            rowStr.split('&').map { cell -> LatexAstParser.parse(cell.trim()) }
                        }
                    LatexNode.Matrix(rows, env.ifBlank { "matrix" })
                }
                in BIG_OPS -> LatexNode.BigOp(BIG_OPS[cmd]!!)
                in GREEK_AND_SYMBOLS -> LatexNode.Text(GREEK_AND_SYMBOLS[cmd]!!, italic = false)
                else -> LatexNode.Text(cmd)
            }
        }

        private fun parseDelimChar(): String {
            skipWs()
            if (pos >= s.length) return ""
            return when {
                s[pos] == '.' -> { pos++; "" }
                s.startsWith("\\{", pos) -> { pos += 2; "{" }
                s.startsWith("\\}", pos) -> { pos += 2; "}" }
                s.startsWith("\\|", pos) -> { pos += 2; "‖" }
                s.startsWith("\\langle", pos) -> { pos += 7; "⟨" }
                s.startsWith("\\rangle", pos) -> { pos += 7; "⟩" }
                else -> { val c = s[pos]; pos++; c.toString() }
            }
        }

        private fun parseGroupOrChar(): LatexNode? {
            skipWs()
            if (pos >= s.length) return null
            if (s[pos] == '{') {
                pos++
                val inner = parseSeq(setOf("}"))
                if (pos < s.length && s[pos] == '}') pos++
                return inner
            }
            return parseAtom()
        }

        private fun parseRawGroup(): String {
            skipWs()
            if (pos >= s.length) return ""
            if (s[pos] == '{') {
                val end = RichMarkdownParser.findMatchingBrace(s, pos)
                if (end > pos) {
                    val content = s.substring(pos + 1, end)
                    pos = end + 1
                    return content
                }
            }
            val c = s[pos]; pos++
            return c.toString()
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}

/* ============================================================
 * Lightweight Monochrome Syntax Highlighter
 * ============================================================ */

enum class CodeTokenKind {
    PLAIN, KEYWORD, STRING, NUMBER, COMMENT, TYPE, ANNOTATION
}

data class CodeToken(val text: String, val kind: CodeTokenKind)

object SyntaxHighlighter {
    private val KEYWORDS = setOf(
        "fun", "val", "var", "class", "object", "interface", "data", "sealed", "enum",
        "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "import", "package", "private", "public", "internal", "protected", "override",
        "suspend", "abstract", "open", "const", "lateinit", "true", "false", "null",
        "def", "lambda", "async", "await", "yield", "from", "as", "with", "pass", "elif",
        "None", "True", "False", "and", "or", "not", "in", "is",
        "function", "let", "export", "default", "new", "this", "super", "extends",
        "implements", "switch", "case", "break", "continue", "throw", "typeof", "void",
        "int", "long", "float", "double", "bool", "boolean", "char", "auto", "struct",
        "namespace", "template", "typename", "include", "nullptr", "static", "final",
        "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "CREATE", "TABLE",
        "JOIN", "ON", "AND", "OR", "NOT", "NULL", "ORDER", "BY", "GROUP", "LIMIT",
        "select", "from", "where", "insert", "update", "delete", "create", "table"
    )

    private val TOKEN_REGEX = Regex(
        """(//[^\n]*|#[^\n]*|/\*[\s\S]*?\*/)|(""" +
            """"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|(""" +
            """@[A-Za-z_][A-Za-z0-9_]*)|(""" +
            """\b\d+(?:\.\d+)?[fFdDlL]?\b)|(""" +
            """\b[A-Za-z_][A-Za-z0-9_]*\b)|(""" +
            """[^\sA-Za-z0-9_]+|\s+)"""
    )

    fun tokenize(code: String, language: String): List<CodeToken> {
        if (code.isEmpty()) return emptyList()
        val lang = language.lowercase()
        val hashComments = lang in setOf("python", "py", "bash", "sh", "yaml", "yml", "cmake", "toml", "r")
        val out = mutableListOf<CodeToken>()
        for (m in TOKEN_REGEX.findAll(code)) {
            val txt = m.value
            val kind = when {
                m.groupValues[1].isNotEmpty() -> {
                    if (txt.startsWith("#") && !hashComments && lang !in setOf("c", "cpp", "c++")) {
                        CodeTokenKind.PLAIN
                    } else {
                        CodeTokenKind.COMMENT
                    }
                }
                m.groupValues[2].isNotEmpty() -> CodeTokenKind.STRING
                m.groupValues[3].isNotEmpty() -> CodeTokenKind.ANNOTATION
                m.groupValues[4].isNotEmpty() -> CodeTokenKind.NUMBER
                m.groupValues[5].isNotEmpty() -> when {
                    txt in KEYWORDS -> CodeTokenKind.KEYWORD
                    txt[0].isUpperCase() && txt.length > 1 && txt.any { it.isLowerCase() } -> CodeTokenKind.TYPE
                    else -> CodeTokenKind.PLAIN
                }
                else -> CodeTokenKind.PLAIN
            }
            out.add(CodeToken(txt, kind))
        }
        return out
    }
}
