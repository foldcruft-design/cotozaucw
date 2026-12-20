package com.koto.companion.overlay

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.koto.companion.MainActivity
import com.koto.companion.R
import com.koto.companion.domain.model.AgentExecutionSnapshot
import com.koto.companion.domain.model.AgentStepStatus

/**
 * Compact frosted Glassmorphism floating AI chat & agent window
 * positioned directly beside the desktop mascot over other apps.
 */
class FloatingChatWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onSendCommand: (String) -> Unit,
    private val onMicClick: ((String) -> Unit) -> Unit,
    private val onCancelAgent: () -> Unit,
    private val onClose: () -> Unit
) {
    private var rootView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var messagesContainer: LinearLayout? = null
    private var scrollView: ScrollView? = null
    private var inputField: EditText? = null
    private var statusText: TextView? = null
    private var progressBar: ProgressBar? = null
    private var cancelBtn: TextView? = null
    private var isVisible = false

    fun show(anchorX: Int, anchorY: Int, mascotSize: Int) {
        if (isVisible) return
        val dm = context.resources.displayMetrics
        val density = dm.density
        val winW = (dm.widthPixels - (28 * density).toInt()).coerceAtMost((332 * density).toInt())
        val winH = (320 * density).toInt().coerceAtMost((dm.heightPixels * 0.48f).toInt())

        val lp = WindowManager.LayoutParams(
            winW,
            winH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            x = ((dm.widthPixels - winW) / 2).coerceAtLeast(14)
            val above = anchorY - winH - (10 * density).toInt()
            val below = anchorY + mascotSize + (10 * density).toInt()
            y = if (above > (44 * density).toInt()) above
            else below.coerceAtMost((dm.heightPixels - winH - (48 * density).toInt()).coerceAtLeast(48))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24 * density
                setColor(0xE81A1E24.toInt())
                setStroke((1 * density).toInt(), 0x38FFFFFF)
            }
            elevation = 14 * density
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
        }

        // Compact header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = ImageView(context).apply {
            setImageResource(R.drawable.koto_front)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams((32 * density).toInt(), (32 * density).toInt()).apply {
                marginEnd = (10 * density).toInt()
            }
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(context).apply {
            text = "Koto"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        })
        statusText = TextView(context).apply {
            text = "Готов помочь"
            setTextColor(0xFFAAB3C0.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(statusText)

        val expandBtn = makeHeaderBtn("Открыть", density) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MascotOverlayService.EXTRA_OPEN_CHAT, true)
            }
            context.startActivity(intent)
            hide()
        }
        val closeBtn = makeHeaderBtn("×", density) { hide() }

        header.addView(avatar)
        header.addView(titleCol)
        header.addView(expandBtn)
        header.addView(closeBtn)
        container.addView(header)

        // Agent progress bar + cancel
        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (6 * density).toInt()
            ).apply {
                topMargin = (8 * density).toInt()
            }
        }
        container.addView(progressBar)

        cancelBtn = TextView(context).apply {
            text = "Прервать задачу"
            setTextColor(0xFFE07A7A.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            visibility = View.GONE
            setPadding(0, (4 * density).toInt(), 0, 0)
            setOnClickListener { onCancelAgent() }
        }
        container.addView(cancelBtn)

        // Scrollable chat & step feed
        messagesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = (8 * density).toInt()
                bottomMargin = (8 * density).toInt()
            }
            addView(messagesContainer)
        }
        container.addView(scrollView)

        appendMessage(isUser = false, text = "Чем помочь? Могу создать заметку, задачу, найти файл или выполнить план действий.")

        // Input row (full-width input + mic + send)
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val micBtn = makeActionChip("Мик", 0xFF2B313B.toInt(), density) {
            onMicClick { transcript ->
                inputField?.setText(transcript)
            }
        }
        val edit = EditText(context).apply {
            hint = "Поручение для Koto…"
            setHintTextColor(0xFF8C96A5.toInt())
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 2
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(0x28FFFFFF)
            }
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (6 * density).toInt()
                marginEnd = (6 * density).toInt()
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitInput()
                    true
                } else false
            }
        }
        inputField = edit

        val sendBtn = makeActionChip("→", 0xFF6F7D56.toInt(), density) { submitInput() }

        inputRow.addView(micBtn)
        inputRow.addView(edit)
        inputRow.addView(sendBtn)
        container.addView(inputRow)

        rootView = container
        params = lp
        runCatching {
            windowManager.addView(container, lp)
            isVisible = true
        }
    }

    private fun submitInput() {
        val text = inputField?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        inputField?.setText("")
        hideKeyboard()
        appendMessage(isUser = true, text = text)
        onSendCommand(text)
    }

    fun appendMessage(isUser: Boolean, text: String) {
        val container = messagesContainer ?: return
        val density = context.resources.displayMetrics.density
        val bubble = TextView(context).apply {
            this.text = text
            setTextColor(if (isUser) 0xFF14181D.toInt() else 0xFFF2F4F7.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(if (isUser) 0xFFE6E9EE.toInt() else 0x1FFFFFFF)
            }
            setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = if (isUser) Gravity.END else Gravity.START
                bottomMargin = (6 * density).toInt()
            }
        }
        container.addView(bubble)
        scrollView?.post { scrollView?.fullScroll(View.FOCUS_DOWN) }
    }

    fun renderAgentSnapshot(snapshot: AgentExecutionSnapshot) {
        statusText?.text = snapshot.statusLabel.ifBlank {
            if (snapshot.isRunning) "Выполняю шаги…" else "Готов помочь"
        }
        progressBar?.visibility = if (snapshot.isRunning) View.VISIBLE else View.GONE
        progressBar?.progress = (snapshot.progress * 100f).toInt().coerceIn(0, 100)
        cancelBtn?.visibility = if (snapshot.isRunning) View.VISIBLE else View.GONE

        if (!snapshot.isRunning && snapshot.summary.isNotBlank()) {
            val doneSummary = buildString {
                append(snapshot.summary)
                snapshot.steps.forEach { st ->
                    val mark = when (st.status) {
                        AgentStepStatus.VERIFIED -> "✓"
                        AgentStepStatus.FAILED -> "✕"
                        AgentStepStatus.CANCELLED -> "–"
                        else -> "…"
                    }
                    append("\n$mark ${st.step.title}")
                }
            }
            appendMessage(isUser = false, text = doneSummary)
        }
    }

    fun hide() {
        if (!isVisible) return
        hideKeyboard()
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        isVisible = false
        onClose()
    }

    fun isShowing(): Boolean = isVisible

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        inputField?.windowToken?.let { imm?.hideSoftInputFromWindow(it, 0) }
    }

    private fun makeHeaderBtn(label: String, density: Float, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextColor(0xFFD5DCE6.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 10 * density
                setColor(0x1CFFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (6 * density).toInt()
            }
            setOnClickListener { onClick() }
        }

    private fun makeActionChip(label: String, color: Int, density: Float, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(color)
            }
            setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (9 * density).toInt())
            setOnClickListener { onClick() }
        }
}
