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
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.koto.companion.MainActivity
import com.koto.companion.R
import com.koto.companion.domain.model.AgentExecutionSnapshot
import com.koto.companion.domain.model.AgentStepStatus

/**
 * Compact frosted Glassmorphism Desktop Agent Hub positioned directly beside the mascot.
 * Exposes task delegation, chat with the selected model, file/image attachment trigger,
 * folder/workspace launch, live step progress, inline approve/decline confirmation, and stop.
 */
class FloatingChatWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onSendCommand: (String) -> Unit,
    private val onMicClick: ((String) -> Unit) -> Unit,
    private val onCancelAgent: () -> Unit,
    private val onApproveStep: () -> Unit,
    private val onDeclineStep: () -> Unit,
    private val onOpenAttach: () -> Unit,
    private val onOpenWorkspace: () -> Unit,
    private val onOpenModels: () -> Unit,
    private val onOpenWidgets: () -> Unit = {},
    private val onOpenTools: () -> Unit = {},
    private val onClose: () -> Unit,
    private val onSpeak: (String) -> Unit = {},
    private val onRegenerate: (String) -> Unit = {}
) {
    private var rootView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var avatarView: ImageView? = null
    private var messagesContainer: LinearLayout? = null
    private var scrollView: ScrollView? = null
    private var inputField: EditText? = null
    private var statusText: TextView? = null
    private var modelBadge: TextView? = null
    private var progressBar: ProgressBar? = null
    private var cancelBtn: TextView? = null
    private var confirmRow: LinearLayout? = null
    private var confirmTitle: TextView? = null
    private var activeStreamWrapper: LinearLayout? = null
    private var lastPromptSent: String = ""
    private var isVisible = false
    private var lastSummaryRendered: String = ""

    fun show(
        anchorX: Int,
        anchorY: Int,
        mascotSize: Int,
        activeModelLabel: String = "Offline / Auto",
        skinAvatar: android.graphics.Bitmap? = null
    ) {
        if (isVisible) return
        val dm = context.resources.displayMetrics
        val density = dm.density
        val winW = (dm.widthPixels - (24 * density).toInt()).coerceAtMost((352 * density).toInt())
        val winH = (390 * density).toInt().coerceAtMost((dm.heightPixels * 0.56f).toInt())

        val lp = WindowManager.LayoutParams(
            winW,
            winH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            x = ((dm.widthPixels - winW) / 2).coerceAtLeast(12)
            val above = anchorY - winH - (10 * density).toInt()
            val below = anchorY + mascotSize + (10 * density).toInt()
            y = if (above > (44 * density).toInt()) above
            else below.coerceAtMost((dm.heightPixels - winH - (44 * density).toInt()).coerceAtLeast(44))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 26 * density
                setColor(0xEA0F1216L.toInt())
                setStroke((1 * density).toInt(), 0x42FFFFFF)
            }
            elevation = 16 * density
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = ImageView(context).apply {
            if (skinAvatar != null && !skinAvatar.isRecycled) {
                setImageBitmap(skinAvatar)
            } else {
                setImageResource(R.drawable.koto_front)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams((34 * density).toInt(), (34 * density).toInt()).apply {
                marginEnd = (10 * density).toInt()
            }
        }
        avatarView = avatar
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(context).apply {
            text = "Koto Agent"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        })
        statusText = TextView(context).apply {
            text = activeModelLabel
            setTextColor(0xFFAAB3C0L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(statusText)

        val openBtn = makeHeaderBtn("Приложение", density) {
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
        header.addView(openBtn)
        header.addView(closeBtn)
        container.addView(header)

        // Compact scrollable quick-actions panel (6 real desktop actions)
        val actionsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (9 * density).toInt()
            }
        }
        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actionsRow.addView(makeSubChip("Сообщение", density) {
            inputField?.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputField?.let { imm?.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT) }
        })
        actionsRow.addView(makeSubChip("Голос", density) {
            onMicClick { transcript -> inputField?.setText(transcript) }
        })
        actionsRow.addView(makeSubChip("Файл", density) {
            onOpenAttach()
            hide()
        })
        actionsRow.addView(makeSubChip("Виджет", density) {
            onOpenWidgets()
            hide()
        })
        actionsRow.addView(makeSubChip("Задача", density) {
            inputField?.setText("Задача: ")
            inputField?.setSelection(inputField?.text?.length ?: 0)
            inputField?.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputField?.let { imm?.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT) }
        })
        actionsRow.addView(makeSubChip("Инструменты", density) {
            onOpenTools()
            hide()
        })
        modelBadge = makeSubChip("Модели", density) {
            onOpenModels()
            hide()
        }
        actionsRow.addView(modelBadge)
        actionsRow.addView(makeSubChip("Проект", density) {
            onOpenWorkspace()
            hide()
        })
        actionsScroll.addView(actionsRow)
        container.addView(actionsScroll)

        // Agent progress + cancel
        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (5 * density).toInt()
            ).apply {
                topMargin = (8 * density).toInt()
            }
        }
        container.addView(progressBar)

        cancelBtn = TextView(context).apply {
            text = "Остановить выполнение"
            setTextColor(0xFFE08B8BL.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            visibility = View.GONE
            setPadding(0, (4 * density).toInt(), 0, 0)
            setOnClickListener { onCancelAgent() }
        }
        container.addView(cancelBtn)

        // Inline confirmation card
        confirmRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(0x28FFFFFF)
                setStroke((1 * density).toInt(), 0x48DCE2E8)
            }
            setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8 * density).toInt()
            }
        }
        confirmTitle = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
        }
        val confirmBtns = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * density).toInt()
            }
        }
        confirmBtns.addView(makeActionChip("Подтвердить", 0xFFF6F8FAL.toInt(), density, 0xFF08090BL.toInt()) { onApproveStep() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * density).toInt()
            }
        })
        confirmBtns.addView(makeActionChip("Отклонить", 0xFF282D36L.toInt(), density) { onDeclineStep() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        confirmRow?.addView(confirmTitle)
        confirmRow?.addView(confirmBtns)
        container.addView(confirmRow)

        // Scrollable chat / agent feed
        messagesContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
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

        appendMessage(
            isUser = false,
            text = "Готов к поручениям. Можно создать заметку, задачу, виджет, проверить статус модели или проиндексировать проект."
        )

        // Input bar
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val micBtn = makeActionChip("Мик", 0xFF2B313BL.toInt(), density) {
            onMicClick { transcript -> inputField?.setText(transcript) }
        }
        val edit = EditText(context).apply {
            hint = "Поручение или вопрос…"
            setHintTextColor(0xFF8C96A5L.toInt())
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

        val sendBtn = makeActionChip("→", 0xFFF6F8FAL.toInt(), density, 0xFF08090BL.toInt()) { submitInput() }
        inputRow.addView(micBtn)
        inputRow.addView(edit)
        inputRow.addView(sendBtn)
        container.addView(inputRow)

        val baseHeight = winH
        val baseY = lp.y
        val topSafePx = (40 * density).toInt()
        val imeGapPx = (10 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(container) { _, insets ->
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val bottomObstacle = maxOf(imeBottom, navBottom)
            val availableH = (dm.heightPixels - bottomObstacle - topSafePx - imeGapPx).coerceAtLeast((220 * density).toInt())
            val nextH = baseHeight.coerceAtMost(availableH)
            val maxY = (dm.heightPixels - bottomObstacle - nextH - imeGapPx).coerceAtLeast(topSafePx)
            val nextY = if (imeBottom > 0) maxY else baseY.coerceIn(topSafePx, maxY)
            if (lp.height != nextH || lp.y != nextY) {
                lp.height = nextH
                lp.y = nextY
                if (isVisible) runCatching { windowManager.updateViewLayout(container, lp) }
            }
            insets
        }

        rootView = container
        params = lp
        lastSummaryRendered = ""
        runCatching {
            windowManager.addView(container, lp)
            ViewCompat.requestApplyInsets(container)
            isVisible = true
        }
    }

    fun updateRuntimeLabel(label: String) {
        statusText?.text = label
    }

    fun updateSkinAvatar(skinAvatar: android.graphics.Bitmap?) {
        val view = avatarView ?: return
        if (skinAvatar != null && !skinAvatar.isRecycled) {
            view.setImageBitmap(skinAvatar)
        } else {
            view.setImageResource(R.drawable.koto_front)
        }
    }

    private fun submitInput() {
        val text = inputField?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        inputField?.setText("")
        hideKeyboard()
        lastPromptSent = text
        appendMessage(isUser = true, text = text)
        onSendCommand(text)
    }

    fun setGenerating(generating: Boolean) {
        cancelBtn?.text = if (generating) "Остановить генерацию" else "Остановить выполнение"
        cancelBtn?.visibility = if (generating) View.VISIBLE else View.GONE
    }

    fun updateStreamingMessage(markdown: String, isFinal: Boolean = false, tokPerSec: Double = 0.0, modelLabel: String = "") {
        val container = messagesContainer ?: return
        val density = context.resources.displayMetrics.density
        val wrapper = activeStreamWrapper ?: LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.START
                bottomMargin = (6 * density).toInt()
            }
        }.also {
            activeStreamWrapper = it
            container.addView(it)
        }
        wrapper.removeAllViews()
        val display = markdown.ifEmpty { "Обдумываю ответ…" }
        val bubble = OverlayRichRenderer.buildRichBubble(
            context = context,
            markdown = display,
            isUser = false,
            isStreaming = !isFinal,
            density = density
        )
        wrapper.addView(bubble)
        if (isFinal && markdown.isNotBlank()) {
            wrapper.addView(buildMessageActionsRow(markdown, modelLabel, tokPerSec, density))
            activeStreamWrapper = null
        }
        scrollView?.post { scrollView?.fullScroll(View.FOCUS_DOWN) }
    }

    fun appendMessage(
        isUser: Boolean,
        text: String,
        modelLabel: String = "",
        tokPerSec: Double = 0.0
    ) {
        val container = messagesContainer ?: return
        val density = context.resources.displayMetrics.density
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = if (isUser) Gravity.END else Gravity.START
                bottomMargin = (6 * density).toInt()
            }
        }
        wrapper.addView(
            OverlayRichRenderer.buildRichBubble(
                context = context,
                markdown = text,
                isUser = isUser,
                isStreaming = false,
                density = density
            )
        )
        if (!isUser && text.length > 1) {
            wrapper.addView(buildMessageActionsRow(text, modelLabel, tokPerSec, density))
        }
        container.addView(wrapper)
        scrollView?.post { scrollView?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun buildMessageActionsRow(
        text: String,
        modelLabel: String,
        tokPerSec: Double,
        density: Float
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding((2 * density).toInt(), (3 * density).toInt(), (2 * density).toInt(), 0)
        if (modelLabel.isNotBlank() || tokPerSec > 0.1) {
            val meta = buildString {
                if (modelLabel.isNotBlank()) append(modelLabel.take(18))
                if (tokPerSec > 0.1) {
                    if (isNotEmpty()) append(" · ")
                    append(String.format(java.util.Locale.US, "%.1f tok/s", tokPerSec))
                }
            }
            addView(TextView(context).apply {
                this.text = meta
                setTextColor(0xFF8C96A5L.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setPadding(0, 0, (8 * density).toInt(), 0)
            })
        }
        addView(makeMicroBtn("Копир.", density) { btn ->
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("koto_reply", text))
            btn.text = "✓"
        })
        addView(makeMicroBtn("Озвуч.", density) {
            onSpeak(text)
        })
        if (lastPromptSent.isNotBlank()) {
            addView(makeMicroBtn("Повтор", density) {
                onRegenerate(lastPromptSent)
            })
        }
    }

    private fun makeMicroBtn(label: String, density: Float, onClick: (TextView) -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextColor(0xFFDCE2E8L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setPadding((6 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
            setOnClickListener { onClick(this) }
        }

    fun renderAgentSnapshot(snapshot: AgentExecutionSnapshot) {
        statusText?.text = snapshot.statusLabel.ifBlank {
            if (snapshot.isRunning) "Выполняю шаги…" else "Готов помочь"
        }
        progressBar?.visibility = if (snapshot.isRunning) View.VISIBLE else View.GONE
        progressBar?.progress = (snapshot.progress * 100f).toInt().coerceIn(0, 100)
        cancelBtn?.visibility = if (snapshot.isRunning) View.VISIBLE else View.GONE

        val pending = snapshot.pendingStepConfirmation
        if (pending != null) {
            confirmTitle?.text = "Подтвердите: ${pending.step.title}"
            confirmRow?.visibility = View.VISIBLE
        } else {
            confirmRow?.visibility = View.GONE
        }

        if (!snapshot.isRunning && snapshot.summary.isNotBlank() && snapshot.summary != lastSummaryRendered) {
            lastSummaryRendered = snapshot.summary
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
        avatarView = null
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
            setTextColor(0xFFD5DCE6L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding((9 * density).toInt(), (4 * density).toInt(), (9 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 10 * density
                setColor(0x1CFFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (5 * density).toInt()
            }
            setOnClickListener { onClick() }
        }

    private fun makeSubChip(label: String, density: Float, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            maxLines = 1
            gravity = Gravity.CENTER
            setTextColor(0xFFD8DEE8L.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 10 * density
                setColor(0x1EFFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * density).toInt()
            }
            setOnClickListener { onClick() }
        }

    private fun makeActionChip(
        label: String,
        color: Int,
        density: Float,
        textColor: Int = Color.WHITE,
        onClick: () -> Unit
    ): TextView =
        TextView(context).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(color)
            }
            setPadding((11 * density).toInt(), (9 * density).toInt(), (11 * density).toInt(), (9 * density).toInt())
            setOnClickListener { onClick() }
        }
}
