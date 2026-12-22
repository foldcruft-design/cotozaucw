package com.koto.companion.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koto.companion.data.markdown.CodeTokenKind
import com.koto.companion.data.markdown.InlineSpan
import com.koto.companion.data.markdown.LatexAstParser
import com.koto.companion.data.markdown.LatexNode
import com.koto.companion.data.markdown.PlotSpec
import com.koto.companion.data.markdown.RichBlock
import com.koto.companion.data.markdown.RichMarkdownParser
import com.koto.companion.data.markdown.SyntaxHighlighter
import com.koto.companion.domain.math.MathEvaluator
import com.koto.companion.ui.theme.KotoGlassPalette
import com.koto.companion.ui.theme.LocalKotoGlass
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * 100% offline universal rich message renderer for Jetpack Compose:
 * - Markdown / GFM (headings, bold, italic, strike, lists, task lists, quotes, tables, rules)
 * - True visual LaTeX layout (stacked fractions, roots with overbar, scripts, integrals/sums/limits, matrices, cases, chemistry)
 * - Syntax-highlighted code blocks with horizontal scroll and Copy button
 * - Offline mathematical function plots via Compose Canvas
 * - Full Unicode & Android EmojiCompat support (handled automatically by Compose Text)
 * - Safe handling of incomplete markup during streaming
 * - Strictly monochrome Glassmorphism + olive accent (zero purple hues)
 */
@Composable
fun KotoRichMessage(
    markdown: String,
    isStreaming: Boolean = false,
    textColor: Color? = null,
    isUserBubble: Boolean = false,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    val baseColor = textColor ?: if (isUserBubble) g.buttonPrimaryFg else g.textPrimary
    val blocks = remember(markdown, isStreaming) {
        RichMarkdownParser.parseBlocks(markdown, isStreaming = isStreaming)
    }

    if (blocks.isEmpty()) {
        if (markdown.isNotBlank()) {
            Text(text = markdown, style = MaterialTheme.typography.bodyLarge, color = baseColor, modifier = modifier)
        }
        return
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            RichBlockView(
                block = block,
                baseColor = baseColor,
                isUserBubble = isUserBubble,
                palette = g
            )
        }
    }
}

@Composable
private fun RichBlockView(
    block: RichBlock,
    baseColor: Color,
    isUserBubble: Boolean,
    palette: KotoGlassPalette
) {
    when (block) {
        is RichBlock.Heading -> {
            val size = when (block.level) {
                1 -> 20.sp
                2 -> 18.sp
                3 -> 16.sp
                else -> 15.sp
            }
            Text(
                text = buildInlineAnnotated(block.inlines, baseColor, isUserBubble, palette),
                fontSize = size,
                lineHeight = (size.value + 6f).sp,
                fontWeight = FontWeight.SemiBold,
                color = baseColor
            )
        }
        is RichBlock.Paragraph -> {
            Text(
                text = buildInlineAnnotated(block.inlines, baseColor, isUserBubble, palette),
                style = MaterialTheme.typography.bodyLarge,
                color = baseColor
            )
        }
        is RichBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEach { itemInlines ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isUserBubble) baseColor.copy(alpha = 0.78f) else palette.oliveAccent,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = buildInlineAnnotated(itemInlines, baseColor, isUserBubble, palette),
                            style = MaterialTheme.typography.bodyLarge,
                            color = baseColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        is RichBlock.OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEach { (num, itemInlines) ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "$num.",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = if (isUserBubble) baseColor.copy(alpha = 0.78f) else palette.oliveAccent,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = buildInlineAnnotated(itemInlines, baseColor, isUserBubble, palette),
                            style = MaterialTheme.typography.bodyLarge,
                            color = baseColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        is RichBlock.TaskList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEach { (done, itemInlines) ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = if (done) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (done) palette.oliveAccent else palette.textTertiary,
                            modifier = Modifier.padding(top = 2.dp, end = 8.dp).size(18.dp)
                        )
                        Text(
                            text = buildInlineAnnotated(itemInlines, baseColor, isUserBubble, palette),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (done) baseColor.copy(alpha = 0.65f) else baseColor,
                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        is RichBlock.Blockquote -> {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isUserBubble) baseColor.copy(alpha = 0.5f) else palette.oliveAccent)
                )
                Column(
                    modifier = Modifier.padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    block.blocks.forEach { inner ->
                        RichBlockView(inner, baseColor.copy(alpha = 0.86f), isUserBubble, palette)
                    }
                }
            }
        }
        is RichBlock.Table -> {
            GfmTableView(block, baseColor, isUserBubble, palette)
        }
        is RichBlock.CodeBlock -> {
            CodeBlockCard(block.language, block.code, block.isComplete, palette)
        }
        is RichBlock.MathBlock -> {
            MathBlockCard(block.latex, block.isComplete, palette)
        }
        is RichBlock.PlotBlock -> {
            MathPlotCard(block.spec, palette)
        }
        is RichBlock.Divider -> {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = if (isUserBubble) baseColor.copy(alpha = 0.25f) else palette.divider
            )
        }
    }
}

private fun buildInlineAnnotated(
    spans: List<InlineSpan>,
    baseColor: Color,
    isUserBubble: Boolean,
    palette: KotoGlassPalette
): AnnotatedString = buildAnnotatedString {
    fun appendSpans(items: List<InlineSpan>) {
        items.forEach { span ->
            when (span) {
                is InlineSpan.Text -> append(span.text)
                is InlineSpan.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    appendSpans(span.children)
                }
                is InlineSpan.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendSpans(span.children)
                }
                is InlineSpan.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendSpans(span.children)
                }
                is InlineSpan.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        background = if (isUserBubble) Color.White.copy(alpha = 0.14f) else palette.buttonSubtleBg,
                        color = if (isUserBubble) baseColor else palette.textPrimary
                    )
                ) {
                    append(" ${span.code} ")
                }
                is InlineSpan.InlineMath -> {
                    val pretty = LatexAstParser.toPrettyUnicode(span.latex)
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            color = if (isUserBubble) baseColor else palette.textPrimary,
                            background = Color.Transparent
                        )
                    ) {
                        append(pretty)
                    }
                }
                is InlineSpan.Link -> withStyle(
                    SpanStyle(
                        color = if (isUserBubble) baseColor else palette.oliveAccent,
                        textDecoration = TextDecoration.Underline
                    )
                ) {
                    append(span.label)
                }
            }
        }
    }
    appendSpans(spans)
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    isComplete: Boolean,
    palette: KotoGlassPalette
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val tokens = remember(code, language) { SyntaxHighlighter.tokenize(code, language) }
    val bgColor = if (palette.isDark) Color(0xCC0D1015) else Color(0xDCEEF2F6)
    val headerBg = if (palette.isDark) Color(0xFF161A21) else Color(0xFFE3E8EE)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = language.ifBlank { "code" }.uppercase(Locale.US) + if (!isComplete) " …" else "",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                softWrap = false
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = "Копировать код",
                    tint = if (copied) palette.oliveAccent else palette.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (copied) "Скопировано" else "Копировать",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (copied) palette.oliveAccent else palette.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            val annotated = remember(tokens, palette.isDark) {
                buildAnnotatedString {
                    tokens.forEach { tok ->
                        val color = when (tok.kind) {
                            CodeTokenKind.KEYWORD -> if (palette.isDark) Color(0xFFF6F8FA) else Color(0xFF08090B)
                            CodeTokenKind.STRING -> if (palette.isDark) Color(0xFFC2CBD6) else Color(0xFF3E4754)
                            CodeTokenKind.NUMBER -> if (palette.isDark) Color(0xFFDCE2E8) else Color(0xFF28313D)
                            CodeTokenKind.COMMENT -> if (palette.isDark) Color(0xFF707987) else Color(0xFF788290)
                            CodeTokenKind.TYPE -> if (palette.isDark) Color(0xFFEAF0F6) else Color(0xFF14171C)
                            CodeTokenKind.ANNOTATION -> if (palette.isDark) Color(0xFFA8B1BC) else Color(0xFF56606E)
                            CodeTokenKind.PLAIN -> if (palette.isDark) Color(0xFFD4DBE3) else Color(0xFF222831)
                        }
                        val weight = if (tok.kind == CodeTokenKind.KEYWORD) FontWeight.SemiBold else FontWeight.Normal
                        val style = if (tok.kind == CodeTokenKind.COMMENT) FontStyle.Italic else FontStyle.Normal
                        withStyle(SpanStyle(color = color, fontWeight = weight, fontStyle = style)) {
                            append(tok.text)
                        }
                    }
                }
            }
            Text(
                text = annotated,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun GfmTableView(
    table: RichBlock.Table,
    baseColor: Color,
    isUserBubble: Boolean,
    palette: KotoGlassPalette
) {
    val borderColor = if (isUserBubble) baseColor.copy(alpha = 0.25f) else palette.glassBorder
    val headerBg = if (isUserBubble) Color.White.copy(alpha = 0.1f) else palette.buttonSubtleBg

    fun plainLength(spans: List<InlineSpan>): Int = spans.sumOf { sp ->
        when (sp) {
            is InlineSpan.Text -> sp.text.length
            is InlineSpan.Bold -> plainLength(sp.children)
            is InlineSpan.Italic -> plainLength(sp.children)
            is InlineSpan.Strike -> plainLength(sp.children)
            is InlineSpan.Code -> sp.code.length + 2
            is InlineSpan.InlineMath -> LatexAstParser.toPrettyUnicode(sp.latex).length
            is InlineSpan.Link -> sp.label.length
        }
    }

    val colWidthsDp = remember(table) {
        table.headers.indices.map { cIdx ->
            var maxLen = plainLength(table.headers[cIdx])
            for (row in table.rows) {
                val cellLen = plainLength(row.getOrNull(cIdx).orEmpty())
                if (cellLen > maxLen) maxLen = cellLen
            }
            (maxLen * 8.2f + 24f).coerceIn(78f, 220f).dp
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
    ) {
        Column {
            Row(modifier = Modifier.background(headerBg)) {
                table.headers.forEachIndexed { cIdx, cell ->
                    Text(
                        text = buildInlineAnnotated(cell, baseColor, isUserBubble, palette),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = baseColor,
                        modifier = Modifier
                            .width(colWidthsDp[cIdx])
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
            table.rows.forEach { row ->
                HorizontalDivider(color = borderColor)
                Row {
                    table.headers.indices.forEach { cIdx ->
                        val cell = row.getOrNull(cIdx).orEmpty()
                        Text(
                            text = buildInlineAnnotated(cell, baseColor, isUserBubble, palette),
                            style = MaterialTheme.typography.bodyMedium,
                            color = baseColor,
                            modifier = Modifier
                                .width(colWidthsDp[cIdx])
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

/* ============================================================
 * Native Offline Visual LaTeX Formula Renderer (Stacked Math)
 * ============================================================ */

@Composable
private fun MathBlockCard(
    latex: String,
    isComplete: Boolean,
    palette: KotoGlassPalette
) {
    val node = remember(latex) { LatexAstParser.parse(latex) }
    val bgColor = if (palette.isDark) Color(0x5214171C) else Color(0x70F6F8FA)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(14.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LatexNodeView(node = node, fontSize = 16.sp, color = palette.textPrimary)
            if (!isComplete) {
                Text(" …", fontSize = 14.sp, color = palette.textTertiary)
            }
        }
    }
}

@Composable
private fun LatexNodeView(
    node: LatexNode,
    fontSize: TextUnit,
    color: Color
) {
    val smallSize = (fontSize.value * 0.72f).coerceAtLeast(9.5f).sp
    when (node) {
        is LatexNode.Seq -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                node.items.forEach { child ->
                    LatexNodeView(child, fontSize, color)
                }
            }
        }
        is LatexNode.Text -> {
            Text(
                text = node.value,
                fontSize = fontSize,
                fontFamily = FontFamily.Serif,
                fontStyle = if (node.italic) FontStyle.Italic else FontStyle.Normal,
                fontWeight = if (node.bold) FontWeight.Bold else FontWeight.Normal,
                color = color,
                maxLines = 1,
                softWrap = false
            )
        }
        is LatexNode.Frac -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 3.dp).width(IntrinsicSize.Max)
            ) {
                LatexNodeView(node.num, (fontSize.value * 0.85f).coerceAtLeast(10f).sp, color)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .height(1.2.dp)
                        .background(color)
                )
                LatexNodeView(node.den, (fontSize.value * 0.85f).coerceAtLeast(10f).sp, color)
            }
        }
        is LatexNode.Sqrt -> {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 1.dp)) {
                node.index?.let { idxNode ->
                    Box(modifier = Modifier.padding(bottom = 10.dp)) {
                        LatexNodeView(idxNode, (fontSize.value * 0.6f).coerceAtLeast(8.5f).sp, color)
                    }
                }
                Text(
                    text = "√",
                    fontSize = (fontSize.value * 1.15f).sp,
                    fontFamily = FontFamily.Serif,
                    color = color,
                    maxLines = 1,
                    softWrap = false
                )
                Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.2.dp).background(color))
                    Box(modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)) {
                        LatexNodeView(node.radicand, fontSize, color)
                    }
                }
            }
        }
        is LatexNode.Script -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LatexNodeView(node.base, fontSize, color)
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(start = 1.dp)
                ) {
                    if (node.sup != null) {
                        Box(modifier = Modifier.padding(bottom = if (node.sub != null) 2.dp else 8.dp)) {
                            LatexNodeView(node.sup, smallSize, color)
                        }
                    }
                    if (node.sub != null) {
                        Box(modifier = Modifier.padding(top = if (node.sup != null) 0.dp else 8.dp)) {
                            LatexNodeView(node.sub, smallSize, color)
                        }
                    }
                }
            }
        }
        is LatexNode.BigOp -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 3.dp)
            ) {
                node.upper?.let { LatexNodeView(it, smallSize, color) }
                Text(
                    text = node.symbol,
                    fontSize = if (node.symbol == "lim") fontSize else (fontSize.value * 1.38f).sp,
                    fontFamily = FontFamily.Serif,
                    color = color,
                    maxLines = 1,
                    softWrap = false
                )
                node.lower?.let { LatexNodeView(it, smallSize, color) }
            }
        }
        is LatexNode.Matrix -> {
            val leftChar = when (node.kind) {
                "pmatrix" -> "("
                "bmatrix" -> "["
                "vmatrix" -> "|"
                "Bmatrix", "cases" -> "{"
                else -> "["
            }
            val rightChar = when (node.kind) {
                "pmatrix" -> ")"
                "bmatrix" -> "]"
                "vmatrix" -> "|"
                "Bmatrix" -> "}"
                "cases" -> ""
                else -> "]"
            }
            val bracketHeightScale = (node.rows.size.coerceIn(1, 5) * 1.25f)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
                Text(
                    text = leftChar,
                    fontSize = (fontSize.value * bracketHeightScale * 0.9f).sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Light,
                    color = color
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    node.rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            row.forEach { cell ->
                                LatexNodeView(cell, (fontSize.value * 0.9f).coerceAtLeast(11f).sp, color)
                            }
                        }
                    }
                }
                if (rightChar.isNotEmpty()) {
                    Text(
                        text = rightChar,
                        fontSize = (fontSize.value * bracketHeightScale * 0.9f).sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Light,
                        color = color
                    )
                }
            }
        }
        is LatexNode.Accent -> {
            val markGlyph = when (node.mark) {
                "\u20D7" -> "→"
                "\u0304" -> "¯"
                "\u0302" -> "ˆ"
                "\u0303" -> "˜"
                "\u0307" -> "˙"
                else -> node.mark
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 1.dp)
            ) {
                Text(
                    text = markGlyph,
                    fontSize = (fontSize.value * 0.65f).coerceAtLeast(8.5f).sp,
                    lineHeight = (fontSize.value * 0.6f).coerceAtLeast(8f).sp,
                    fontFamily = FontFamily.Serif,
                    color = color,
                    maxLines = 1,
                    softWrap = false
                )
                LatexNodeView(node.base, fontSize, color)
            }
        }
        is LatexNode.Delim -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (node.left.isNotEmpty()) {
                    Text(node.left, fontSize = (fontSize.value * 1.15f).sp, fontFamily = FontFamily.Serif, color = color)
                }
                LatexNodeView(node.body, fontSize, color)
                if (node.right.isNotEmpty()) {
                    Text(node.right, fontSize = (fontSize.value * 1.15f).sp, fontFamily = FontFamily.Serif, color = color)
                }
            }
        }
    }
}

/* ============================================================
 * Offline Mathematical Function Plot Canvas
 * ============================================================ */

@Composable
private fun MathPlotCard(
    spec: PlotSpec,
    palette: KotoGlassPalette
) {
    val samples = remember(spec) {
        val count = 180
        val pts = mutableListOf<Pair<Double, Double>>()
        for (i in 0..count) {
            val x = spec.xMin + (spec.xMax - spec.xMin) * (i.toDouble() / count)
            val y = MathEvaluator.evaluateAt(spec.expression, x)
            if (y != null && y.isFinite() && kotlin.math.abs(y) < 1e6) {
                pts.add(x to y)
            } else {
                pts.add(x to Double.NaN)
            }
        }
        pts
    }
    val validY = samples.map { it.second }.filter { it.isFinite() }
    val bgColor = if (palette.isDark) Color(0xFF12161C) else Color(0xFFF6F7F9)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = spec.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Text(
                text = "y = ${spec.expression}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = palette.oliveAccent
            )
        }
        Spacer(Modifier.height(6.dp))
        if (validY.size < 2) {
            Text(
                text = "Не удалось построить график для «${spec.expression}» на [${spec.xMin}; ${spec.xMax}].",
                style = MaterialTheme.typography.labelSmall,
                color = palette.danger
            )
        } else {
            val rawMinY = validY.minOrNull() ?: -1.0
            val rawMaxY = validY.maxOrNull() ?: 1.0
            val padY = ((rawMaxY - rawMinY) * 0.1).takeIf { it > 1e-6 } ?: 1.0
            val yMin = rawMinY - padY
            val yMax = rawMaxY + padY
            val axisColor = palette.textTertiary.copy(alpha = 0.55f)
            val gridColor = palette.divider
            val curveColor = palette.oliveAccent

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                val w = size.width
                val h = size.height
                fun toScreenX(x: Double): Float = (((x - spec.xMin) / (spec.xMax - spec.xMin)) * w).toFloat()
                fun toScreenY(y: Double): Float = (h - ((y - yMin) / (yMax - yMin)) * h).toFloat()

                // Light grid lines
                for (step in 1..3) {
                    val gy = h * (step / 4f)
                    val gx = w * (step / 4f)
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                }

                // Axes x=0 and y=0 if in bounds
                if (0.0 in spec.xMin..spec.xMax) {
                    val x0 = toScreenX(0.0)
                    drawLine(axisColor, Offset(x0, 0f), Offset(x0, h), strokeWidth = 2f)
                }
                if (0.0 in yMin..yMax) {
                    val y0 = toScreenY(0.0)
                    drawLine(axisColor, Offset(0f, y0), Offset(w, y0), strokeWidth = 2f)
                }

                // Curve path
                val path = Path()
                var started = false
                for ((x, y) in samples) {
                    if (!y.isFinite()) {
                        started = false
                        continue
                    }
                    val sx = toScreenX(x)
                    val sy = toScreenY(y)
                    if (!started) {
                        path.moveTo(sx, sy)
                        started = true
                    } else {
                        path.lineTo(sx, sy)
                    }
                }
                drawPath(
                    path = path,
                    color = curveColor,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = String.format(Locale.US, "x: [%.2f; %.2f]", spec.xMin, spec.xMax),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary
                )
                Text(
                    text = String.format(Locale.US, "y: [%.2f; %.2f]", rawMinY, rawMaxY),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary
                )
            }
        }
    }
}
