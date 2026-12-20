package com.koto.companion.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.koto.companion.data.markdown.CodeTokenKind
import com.koto.companion.data.markdown.InlineSpan
import com.koto.companion.data.markdown.LatexAstParser
import com.koto.companion.data.markdown.PlotSpec
import com.koto.companion.data.markdown.RichBlock
import com.koto.companion.data.markdown.RichMarkdownParser
import com.koto.companion.data.markdown.SyntaxHighlighter
import com.koto.companion.domain.math.MathEvaluator

/**
 * Lightweight 100% offline Android View + Canvas rich renderer for the Floating Mascot Overlay.
 * Reuses the exact same RichMarkdownParser, LatexAstParser, SyntaxHighlighter, and MathEvaluator
 * as the main Compose chat — zero WebView memory overhead inside WindowManager.
 */
object OverlayRichRenderer {

    fun buildRichBubble(
        context: Context,
        markdown: String,
        isUser: Boolean,
        isStreaming: Boolean = false,
        density: Float
    ): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(if (isUser) 0xFFE6E9EEL.toInt() else 0x1FFFFFFF)
            }
            setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
        }
        val fg = if (isUser) 0xFF14181DL.toInt() else 0xFFF2F4F7L.toInt()
        val accent = if (isUser) 0xFF4F5D3AL.toInt() else 0xFF9BAA82L.toInt()
        val blocks = RichMarkdownParser.parseBlocks(markdown, isStreaming = isStreaming)

        if (blocks.isEmpty()) {
            root.addView(makePlainText(context, markdown, fg, 12.5f))
            return root
        }

        blocks.forEachIndexed { idx, block ->
            val view: View = when (block) {
                is RichBlock.Heading -> {
                    val sz = when (block.level) { 1 -> 15f; 2 -> 14f; else -> 13f }
                    TextView(context).apply {
                        text = buildSpannable(block.inlines, fg, accent, isUser)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, sz)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(fg)
                    }
                }
                is RichBlock.Paragraph -> TextView(context).apply {
                    text = buildSpannable(block.inlines, fg, accent, isUser)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(fg)
                }
                is RichBlock.BulletList -> LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    block.items.forEach { item ->
                        val row = TextView(context).apply {
                            val ssb = SpannableStringBuilder("• ")
                            ssb.setSpan(ForegroundColorSpan(accent), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            ssb.append(buildSpannable(item, fg, accent, isUser))
                            text = ssb
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                            setTextColor(fg)
                        }
                        addView(row)
                    }
                }
                is RichBlock.OrderedList -> LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    block.items.forEach { (num, item) ->
                        val row = TextView(context).apply {
                            val prefix = "$num. "
                            val ssb = SpannableStringBuilder(prefix)
                            ssb.setSpan(ForegroundColorSpan(accent), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            ssb.append(buildSpannable(item, fg, accent, isUser))
                            text = ssb
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                            setTextColor(fg)
                        }
                        addView(row)
                    }
                }
                is RichBlock.TaskList -> LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    block.items.forEach { (done, item) ->
                        addView(TextView(context).apply {
                            val ssb = SpannableStringBuilder(if (done) "☑ " else "☐ ")
                            ssb.append(buildSpannable(item, fg, accent, isUser))
                            text = ssb
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                            setTextColor(fg)
                        })
                    }
                }
                is RichBlock.Blockquote -> LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    val bar = View(context).apply {
                        setBackgroundColor(accent)
                        layoutParams = LinearLayout.LayoutParams((2.5f * density).toInt(), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                            marginEnd = (7 * density).toInt()
                        }
                    }
                    val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                    block.blocks.forEach { b ->
                        if (b is RichBlock.Paragraph) {
                            col.addView(TextView(context).apply {
                                text = buildSpannable(b.inlines, fg, accent, isUser)
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                                setTextColor(0xFFD0D6DEL.toInt())
                            })
                        }
                    }
                    addView(bar)
                    addView(col)
                }
                is RichBlock.MathBlock -> {
                    val pretty = LatexAstParser.toPrettyUnicode(block.latex)
                    TextView(context).apply {
                        text = pretty + if (!block.isComplete) " …" else ""
                        typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        setTextColor(0xFFF3F5F8L.toInt())
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            cornerRadius = 10 * density
                            setColor(0xFF14181FL.toInt())
                            setStroke((1 * density).toInt(), 0x28FFFFFF)
                        }
                        setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
                    }
                }
                is RichBlock.CodeBlock -> buildCodeView(context, block.language, block.code, density)
                is RichBlock.Table -> buildTableView(context, block, fg, accent, isUser, density)
                is RichBlock.PlotBlock -> buildPlotView(context, block.spec, density)
                is RichBlock.Divider -> View(context).apply {
                    setBackgroundColor(0x28FFFFFF)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * density).toInt())
                }
            }
            if (idx > 0) {
                val lp = (view.layoutParams as? LinearLayout.LayoutParams)
                    ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.topMargin = (5 * density).toInt()
                view.layoutParams = lp
            }
            root.addView(view)
        }
        return root
    }

    private fun buildSpannable(
        spans: List<InlineSpan>,
        fg: Int,
        accent: Int,
        isUser: Boolean
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        fun appendAll(list: List<InlineSpan>) {
            list.forEach { sp ->
                val start = sb.length
                when (sp) {
                    is InlineSpan.Text -> sb.append(sp.text)
                    is InlineSpan.Bold -> {
                        appendAll(sp.children)
                        sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineSpan.Italic -> {
                        appendAll(sp.children)
                        sb.setSpan(StyleSpan(Typeface.ITALIC), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineSpan.Strike -> {
                        appendAll(sp.children)
                        sb.setSpan(StrikethroughSpan(), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineSpan.Code -> {
                        sb.append(" ${sp.code} ")
                        sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(
                            BackgroundColorSpan(if (isUser) 0x22000000 else 0x26FFFFFF),
                            start,
                            sb.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    is InlineSpan.InlineMath -> {
                        sb.append(" ${LatexAstParser.toPrettyUnicode(sp.latex)} ")
                        sb.setSpan(TypefaceSpan("serif"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(StyleSpan(Typeface.ITALIC), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineSpan.Link -> {
                        sb.append(sp.label)
                        sb.setSpan(ForegroundColorSpan(accent), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            }
        }
        appendAll(spans)
        return sb
    }

    private fun buildCodeView(
        context: Context,
        language: String,
        code: String,
        density: Float
    ): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 10 * density
                setColor(0xFF0E1217L.toInt())
                setStroke((1 * density).toInt(), 0x28FFFFFF)
            }
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF171C23L.toInt())
            setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
        }
        header.addView(TextView(context).apply {
            text = language.ifBlank { "code" }.uppercase()
            setTextColor(0xFFA6B0BDL.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(context).apply {
            text = "Копировать"
            setTextColor(0xFF9BAA82L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setOnClickListener {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("code", code))
                text = "Скопировано"
            }
        })
        box.addView(header)

        val ssb = SpannableStringBuilder()
        SyntaxHighlighter.tokenize(code, language).forEach { tok ->
            val st = ssb.length
            ssb.append(tok.text)
            val color = when (tok.kind) {
                CodeTokenKind.KEYWORD -> 0xFFB5C794L.toInt()
                CodeTokenKind.STRING -> 0xFFD9C7A3L.toInt()
                CodeTokenKind.NUMBER -> 0xFFC6D4E1L.toInt()
                CodeTokenKind.COMMENT -> 0xFF6E7784L.toInt()
                CodeTokenKind.TYPE -> 0xFFE5EAF0L.toInt()
                CodeTokenKind.ANNOTATION -> 0xFF9BAA82L.toInt()
                CodeTokenKind.PLAIN -> 0xFFD6DCE4L.toInt()
            }
            ssb.setSpan(ForegroundColorSpan(color), st, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val codeText = TextView(context).apply {
            text = ssb
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
        }
        box.addView(HorizontalScrollView(context).apply { addView(codeText) })
        return box
    }

    private fun buildTableView(
        context: Context,
        table: RichBlock.Table,
        fg: Int,
        accent: Int,
        isUser: Boolean,
        density: Float
    ): View {
        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 8 * density
                setStroke((1 * density).toInt(), 0x28FFFFFF)
            }
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0x1FFFFFFF)
        }
        table.headers.forEach { cell ->
            headerRow.addView(TextView(context).apply {
                text = buildSpannable(cell, fg, accent, isUser)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(fg)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding((7 * density).toInt(), (5 * density).toInt(), (7 * density).toInt(), (5 * density).toInt())
            })
        }
        grid.addView(headerRow)
        table.rows.forEach { row ->
            val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            table.headers.indices.forEach { c ->
                r.addView(TextView(context).apply {
                    text = buildSpannable(row.getOrNull(c).orEmpty(), fg, accent, isUser)
                    setTextColor(fg)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setPadding((7 * density).toInt(), (4 * density).toInt(), (7 * density).toInt(), (4 * density).toInt())
                })
            }
            grid.addView(r)
        }
        return HorizontalScrollView(context).apply { addView(grid) }
    }

    private fun buildPlotView(context: Context, spec: PlotSpec, density: Float): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 10 * density
                setColor(0xFF12161CL.toInt())
                setStroke((1 * density).toInt(), 0x28FFFFFF)
            }
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
        }
        box.addView(TextView(context).apply {
            text = "${spec.title} · y = ${spec.expression}"
            setTextColor(0xFF9BAA82L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        })
        box.addView(MiniPlotView(context, spec).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (108 * density).toInt()
            ).apply {
                topMargin = (4 * density).toInt()
            }
        })
        return box
    }

    private fun makePlainText(context: Context, text: String, fg: Int, sp: Float): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        }

    private class MiniPlotView(context: Context, private val spec: PlotSpec) : View(context) {
        private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x70AAB3C0
            strokeWidth = 2f
        }
        private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9BAA82L.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
            strokeCap = Paint.Cap.ROUND
        }
        private val samples: List<Pair<Double, Double>> = (0..120).map { i ->
            val x = spec.xMin + (spec.xMax - spec.xMin) * (i.toDouble() / 120.0)
            val y = MathEvaluator.evaluateAt(spec.expression, x) ?: Double.NaN
            x to y
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val validY = samples.map { it.second }.filter { it.isFinite() && kotlin.math.abs(it) < 1e6 }
            if (validY.size < 2) return
            val rawMin = validY.minOrNull() ?: -1.0
            val rawMax = validY.maxOrNull() ?: 1.0
            val pad = ((rawMax - rawMin) * 0.1).takeIf { it > 1e-6 } ?: 1.0
            val yMin = rawMin - pad
            val yMax = rawMax + pad
            val w = width.toFloat()
            val h = height.toFloat()
            fun sx(x: Double) = (((x - spec.xMin) / (spec.xMax - spec.xMin)) * w).toFloat()
            fun sy(y: Double) = (h - ((y - yMin) / (yMax - yMin)) * h).toFloat()

            if (0.0 in spec.xMin..spec.xMax) canvas.drawLine(sx(0.0), 0f, sx(0.0), h, axisPaint)
            if (0.0 in yMin..yMax) canvas.drawLine(0f, sy(0.0), w, sy(0.0), axisPaint)

            val path = Path()
            var started = false
            for ((x, y) in samples) {
                if (!y.isFinite() || kotlin.math.abs(y) > 1e6) {
                    started = false; continue
                }
                if (!started) { path.moveTo(sx(x), sy(y)); started = true }
                else path.lineTo(sx(x), sy(y))
            }
            canvas.drawPath(path, curvePaint)
        }
    }
}
