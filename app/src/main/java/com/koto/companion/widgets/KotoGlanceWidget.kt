package com.koto.companion.widgets

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import android.appwidget.AppWidgetManager
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.koto.companion.MainActivity
import com.koto.companion.R
import com.koto.companion.data.local.KotoDatabase
import com.koto.companion.data.local.SettingsStore
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotSkinRules
import com.koto.companion.ui.mascot.CustomSkinManager
import com.koto.companion.ui.mascot.MascotSkinCatalog
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val KEY_WIDGET_ID = ActionParameters.Key<Long>("koto_widget_id")
private val KEY_ITEM_ID = ActionParameters.Key<String>("koto_item_id")
private val KEY_ACTION_KIND = ActionParameters.Key<String>("koto_action_kind")

/**
 * Interactive Jetpack Glance widget using the Koto Glass design system.
 * Uses multi-layered translucent glass surfaces, silver rim borders, soft highlights,
 * monochrome cues, zero purple accents, and real interactive callbacks synced to Room.
 */
class KotoGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = KotoDatabase.getInstance(context)
        val appWidgetId = runCatching { GlanceAppWidgetManager(context).getAppWidgetId(id) }
            .getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
        val activeWidget = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            KotoWidgetManager.resolveWidgetForAppWidget(db, appWidgetId)
        } else {
            null
        }
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        val app = context.applicationContext as? com.koto.companion.KotoApplication
        val localRuntimeState = app?.localInferenceEngine?.state?.value
        val deviceSnapshot = if (activeWidget?.template == WidgetTemplate.LOCAL_MODEL) {
            runCatching { app?.deviceProfiler?.snapshot() }.getOrNull()
        } else {
            null
        }
        val agentSnapshot = if (activeWidget?.template == WidgetTemplate.AGENT_STATUS) {
            app?.agentEngine?.snapshot?.value
        } else {
            null
        }

        val skinStore = app?.settingsStore ?: SettingsStore(context)
        val skinSettings = runCatching { skinStore.mascotSkinSettingsFlow.first() }.getOrNull()
        val effectiveSkinId = if (skinSettings != null) {
            MascotSkinRules.resolveEffectiveSkinId(skinSettings, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        } else {
            "classic"
        }
        val activeSpec = MascotSkinCatalog.findById(effectiveSkinId, skinSettings?.customSkins.orEmpty())
        val mascotProvider = if (!activeSpec.isBuiltIn && activeSpec.customDirName != null) {
            CustomSkinManager.loadPoseBitmap(context, activeSpec.customDirName, MascotPose.FRONT, maxDimPx = 192)
                ?.let { ImageProvider(it) }
                ?: ImageProvider(R.drawable.koto_front)
        } else {
            ImageProvider(MascotSkinCatalog.resolvePreviewDrawable(effectiveSkinId))
        }

        provideContent {
            if (activeWidget == null) {
                EmptyGlassWidget(context, systemDark, appWidgetId, mascotProvider)
            } else {
                KotoGlassWidgetBody(
                    context = context,
                    spec = activeWidget,
                    systemDark = systemDark,
                    mascotProvider = mascotProvider,
                    localRuntimeState = localRuntimeState,
                    deviceSnapshot = deviceSnapshot,
                    agentSnapshot = agentSnapshot
                )
            }
        }
    }
}

class KotoGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KotoGlanceWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == KotoWidgetManager.ACTION_WIDGET_PINNED) {
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
            val widgetId = intent.getLongExtra(KotoWidgetManager.EXTRA_PIN_WIDGET_ID, -1L)
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && widgetId > 0L) {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db = KotoDatabase.getInstance(context)
                        KotoWidgetManager.bindAppWidget(context, db, appWidgetId, widgetId)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = KotoDatabase.getInstance(context)
                appWidgetIds.forEach { appWidgetId ->
                    KotoWidgetManager.unbindAppWidget(db, appWidgetId)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class KotoWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val widgetId = parameters[KEY_WIDGET_ID] ?: return
        val actionKind = parameters[KEY_ACTION_KIND] ?: return
        val itemId = parameters[KEY_ITEM_ID].orEmpty()
        val db = KotoDatabase.getInstance(context)

        when (actionKind) {
            "toggle_item" -> KotoWidgetManager.toggleItemDone(context, db, widgetId, itemId)
            "toggle_timer" -> KotoWidgetManager.toggleTimer(context, db, widgetId)
            "reset_timer" -> KotoWidgetManager.resetTimer(context, db, widgetId)
            "progress_inc" -> KotoWidgetManager.bumpProgress(context, db, widgetId, +1)
            "progress_dec" -> KotoWidgetManager.bumpProgress(context, db, widgetId, -1)
            "refresh_weather" -> KotoWidgetManager.refreshWeather(context, db, widgetId)
        }
    }
}

@Composable
private fun EmptyGlassWidget(
    context: Context,
    systemDark: Boolean,
    appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    mascotProvider: ImageProvider = ImageProvider(R.drawable.koto_front)
) {
    val palette = KotoGlassTokens.resolve(WidgetGlassStyle(), systemDark)
    val openIntent = Intent(context, MainActivity::class.java).apply {
        putExtra(EXTRA_OPEN_WIDGETS, true)
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            putExtra(EXTRA_CONFIGURE_APPWIDGET_ID, appWidgetId)
        }
    }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(26.dp)
            .background(ColorProvider(Color(palette.rimBorderArgb.toInt())))
            .padding(1.dp)
            .clickable(androidx.glance.appwidget.action.actionStartActivity(openIntent))
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(25.dp)
                .background(ColorProvider(Color(palette.surfaceArgb.toInt())))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                provider = mascotProvider,
                contentDescription = "Koto",
                modifier = GlanceModifier.size(44.dp)
            )
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = "Koto Glass",
                style = TextStyle(
                    color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Text(
                text = "Нажмите, чтобы создать виджет",
                style = TextStyle(
                    color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                    fontSize = 11.sp
                )
            )
        }
    }
}

@Composable
private fun KotoGlassWidgetBody(
    context: Context,
    spec: WidgetSpec,
    systemDark: Boolean,
    mascotProvider: ImageProvider = ImageProvider(R.drawable.koto_front),
    localRuntimeState: com.koto.companion.data.localai.LocalRuntimeState? = null,
    deviceSnapshot: com.koto.companion.data.localai.DeviceHardwareSnapshot? = null,
    agentSnapshot: com.koto.companion.domain.model.AgentExecutionSnapshot? = null
) {
    val palette = KotoGlassTokens.resolve(spec.style, systemDark)
    val radius = spec.style.cornerRadiusDp.dp
    val innerRadius = (spec.style.cornerRadiusDp - 1).coerceAtLeast(22).dp
    val isCompact = spec.style.layoutMode == WidgetLayoutMode.COMPACT

    val openIntent = Intent(context, MainActivity::class.java).apply {
        putExtra(EXTRA_OPEN_WIDGETS, true)
    }

    // Outer translucent silver rim simulates frosted glass edge highlight reliably on all Android launchers
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(radius)
            .background(ColorProvider(Color(palette.rimBorderArgb.toInt())))
            .padding(1.dp)
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(innerRadius)
                .background(ColorProvider(Color(palette.surfaceArgb.toInt())))
        ) {
            // Subtle top glass sheen band
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(ColorProvider(Color(palette.topHighlightArgb.toInt())))
            ) {}

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(if (isCompact) 10.dp else 14.dp)
            ) {
                // Header row
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(androidx.glance.appwidget.action.actionStartActivity(openIntent)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (spec.style.showMascot) {
                        Image(
                            provider = mascotProvider,
                            contentDescription = "Koto",
                            modifier = GlanceModifier.size(if (isCompact) 22.dp else 28.dp)
                        )
                        Spacer(modifier = GlanceModifier.width(8.dp))
                    }
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = spec.title,
                            maxLines = 1,
                            style = TextStyle(
                                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                                fontSize = if (isCompact) 13.sp else 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        if (!isCompact && spec.subtitle.isNotBlank()) {
                            Text(
                                text = spec.subtitle,
                                maxLines = 1,
                                style = TextStyle(
                                    color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = GlanceModifier.height(if (isCompact) 6.dp else 10.dp))

                when (spec.template) {
                    WidgetTemplate.CHECKLIST, WidgetTemplate.REMINDER -> ChecklistContent(spec, palette, isCompact, GlanceModifier.fillMaxWidth().defaultWeight())
                    WidgetTemplate.HABITS -> HabitsContent(spec, palette, isCompact)
                    WidgetTemplate.SCHEDULE -> ScheduleContent(spec, palette, isCompact)
                    WidgetTemplate.CALENDAR -> CalendarContent(spec, palette, isCompact)
                    WidgetTemplate.TIMER -> TimerContent(spec, palette)
                    WidgetTemplate.COUNTDOWN -> CountdownContent(spec, palette)
                    WidgetTemplate.PROGRESS -> ProgressContent(spec, palette)
                    WidgetTemplate.WEATHER -> WeatherContent(spec, palette)
                    WidgetTemplate.CLOCK -> ClockContent(palette)
                    WidgetTemplate.QUICK_LAUNCH -> QuickLaunchContent(palette)
                    WidgetTemplate.NOTE -> NoteContent(spec, palette)
                    WidgetTemplate.LOCAL_MODEL -> LocalModelStatusContent(localRuntimeState, deviceSnapshot, palette)
                    WidgetTemplate.AGENT_STATUS -> AgentStatusContent(agentSnapshot, spec, palette)
                }
            }
        }
    }
}

@Composable
private fun ChecklistContent(
    spec: WidgetSpec,
    palette: KotoGlassPalette,
    isCompact: Boolean,
    listModifier: GlanceModifier
) {
    val maxRows = if (isCompact) 2 else 4
    val shown = spec.items.take(maxRows)
    Column(modifier = listModifier) {
        shown.forEach { item ->
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clickable(
                        actionRunCallback<KotoWidgetActionCallback>(
                            actionParametersOf(
                                KEY_WIDGET_ID to spec.id,
                                KEY_ACTION_KIND to "toggle_item",
                                KEY_ITEM_ID to item.id
                            )
                        )
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(16.dp)
                        .cornerRadius(8.dp)
                        .background(
                            ColorProvider(
                                Color(if (item.done) palette.accentArgb.toInt() else palette.subtleChipArgb.toInt())
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.done) {
                        Text(
                            text = "✓",
                            style = TextStyle(
                                color = ColorProvider(Color(palette.accentTextArgb.toInt())),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = item.label,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(
                            Color(if (item.done) palette.secondaryTextArgb.toInt() else palette.primaryTextArgb.toInt())
                        ),
                        fontSize = 12.sp,
                        textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None
                    )
                )
            }
        }
    }
    val done = spec.items.count { it.done }
    val total = spec.items.size
    Text(
        text = "$done/$total выполнено",
        style = TextStyle(
            color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    )
}

@Composable
private fun HabitsContent(spec: WidgetSpec, palette: KotoGlassPalette, isCompact: Boolean) {
    val shown = spec.items.take(if (isCompact) 2 else 3)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        shown.forEach { item ->
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clickable(
                        actionRunCallback<KotoWidgetActionCallback>(
                            actionParametersOf(
                                KEY_WIDGET_ID to spec.id,
                                KEY_ACTION_KIND to "toggle_item",
                                KEY_ITEM_ID to item.id
                            )
                        )
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(16.dp)
                        .cornerRadius(5.dp)
                        .background(
                            ColorProvider(
                                Color(if (item.done) palette.accentArgb.toInt() else palette.subtleChipArgb.toInt())
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.done) {
                        Text(
                            text = "✓",
                            style = TextStyle(
                                color = ColorProvider(Color(palette.accentTextArgb.toInt())),
                                fontSize = 10.sp
                            )
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = item.label,
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                        fontSize = 12.sp
                    )
                )
                Text(
                    text = "${item.streak} дн.",
                    style = TextStyle(
                        color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                        fontSize = 10.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun ScheduleContent(spec: WidgetSpec, palette: KotoGlassPalette, isCompact: Boolean) {
    val shown = spec.items.take(if (isCompact) 2 else 4)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        shown.forEach { item ->
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.timeLabel.ifBlank { "—" },
                    modifier = GlanceModifier.width(42.dp),
                    style = TextStyle(
                        color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Text(
                    text = item.label,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                        fontSize = 12.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun CalendarContent(spec: WidgetSpec, palette: KotoGlassPalette, isCompact: Boolean) {
    val cal = Calendar.getInstance()
    val today = cal.get(Calendar.DAY_OF_MONTH)
    val dayFmt = SimpleDateFormat("EE", Locale.forLanguageTag("ru"))
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (offset in -2..2) {
            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, offset) }
            val num = c.get(Calendar.DAY_OF_MONTH)
            val isToday = num == today && offset == 0
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .cornerRadius(10.dp)
                    .background(ColorProvider(Color(if (isToday) palette.accentArgb.toInt() else 0x00000000)))
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = dayFmt.format(c.time).take(2).uppercase(),
                    style = TextStyle(
                        color = ColorProvider(Color(if (isToday) palette.accentTextArgb.toInt() else palette.secondaryTextArgb.toInt())),
                        fontSize = 9.sp
                    )
                )
                Text(
                    text = num.toString(),
                    style = TextStyle(
                        color = ColorProvider(Color(if (isToday) palette.accentTextArgb.toInt() else palette.primaryTextArgb.toInt())),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
    Spacer(modifier = GlanceModifier.height(6.dp))
    ScheduleContent(spec, palette, isCompact)
}

@Composable
private fun TimerContent(spec: WidgetSpec, palette: KotoGlassPalette) {
    val formatted = KotoWidgetManager.formatDuration(spec.effectiveTimerRemainingSeconds())
    Column(
        modifier = GlanceModifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = formatted,
            style = TextStyle(
                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassActionButton(
                label = if (spec.timerRunning) "Пауза" else "Старт",
                bgArgb = palette.accentArgb,
                fgArgb = palette.accentTextArgb,
                onClick = actionRunCallback<KotoWidgetActionCallback>(
                    actionParametersOf(KEY_WIDGET_ID to spec.id, KEY_ACTION_KIND to "toggle_timer")
                )
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            GlassActionButton(
                label = "Сброс",
                bgArgb = palette.subtleChipArgb,
                fgArgb = palette.primaryTextArgb,
                onClick = actionRunCallback<KotoWidgetActionCallback>(
                    actionParametersOf(KEY_WIDGET_ID to spec.id, KEY_ACTION_KIND to "reset_timer")
                )
            )
        }
    }
}

@Composable
private fun CountdownContent(spec: WidgetSpec, palette: KotoGlassPalette) {
    val target = spec.targetEpochMillis ?: (System.currentTimeMillis() + 14 * 86_400_000L)
    val daysLeft = ((target - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0L)
    val filledDots = ((30 - daysLeft.coerceAtMost(30L)) / 3).toInt().coerceIn(1, 10)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Text(
            text = "$daysLeft дн.",
            style = TextStyle(
                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 10) {
                Box(
                    modifier = GlanceModifier
                        .size(8.dp)
                        .cornerRadius(4.dp)
                        .background(
                            ColorProvider(
                                Color(if (i < filledDots) palette.accentArgb.toInt() else palette.progressTrackArgb.toInt())
                            )
                        )
                ) {}
                Spacer(modifier = GlanceModifier.width(4.dp))
            }
        }
    }
}

@Composable
private fun ProgressContent(spec: WidgetSpec, palette: KotoGlassPalette) {
    val pct = (spec.completionRatio() * 100f).toInt()
    val filledBars = (pct / 10).coerceIn(0, 10)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$pct%",
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            GlassActionButton(
                label = "−",
                bgArgb = palette.subtleChipArgb,
                fgArgb = palette.primaryTextArgb,
                onClick = actionRunCallback<KotoWidgetActionCallback>(
                    actionParametersOf(KEY_WIDGET_ID to spec.id, KEY_ACTION_KIND to "progress_dec")
                )
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            GlassActionButton(
                label = "+",
                bgArgb = palette.accentArgb,
                fgArgb = palette.accentTextArgb,
                onClick = actionRunCallback<KotoWidgetActionCallback>(
                    actionParametersOf(KEY_WIDGET_ID to spec.id, KEY_ACTION_KIND to "progress_inc")
                )
            )
        }
        Spacer(modifier = GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 10) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(10.dp)
                        .cornerRadius(3.dp)
                        .background(
                            ColorProvider(
                                Color(if (i < filledBars) palette.accentArgb.toInt() else palette.progressTrackArgb.toInt())
                            )
                        )
                ) {}
                if (i < 9) Spacer(modifier = GlanceModifier.width(3.dp))
            }
        }
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = "${spec.progressCurrent} из ${spec.progressTotal}",
            style = TextStyle(
                color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                fontSize = 11.sp
            )
        )
    }
}

@Composable
private fun WeatherContent(spec: WidgetSpec, palette: KotoGlassPalette) {
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .clickable(
                actionRunCallback<KotoWidgetActionCallback>(
                    actionParametersOf(KEY_WIDGET_ID to spec.id, KEY_ACTION_KIND to "refresh_weather")
                )
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = spec.weatherTempC?.let { "$it°" } ?: "—°",
            style = TextStyle(
                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = spec.weatherCondition.ifBlank { "Нажмите, чтобы обновить" },
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                fontSize = 11.sp
            )
        )
        if (spec.weatherHighC != null && spec.weatherLowC != null) {
            Text(
                text = "Макс ${spec.weatherHighC}° · Мин ${spec.weatherLowC}°",
                style = TextStyle(
                    color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                    fontSize = 10.sp
                )
            )
        }
    }
}

@Composable
private fun ClockContent(palette: KotoGlassPalette) {
    val now = java.util.Date()
    val timeFmt = SimpleDateFormat("HH:mm", Locale.forLanguageTag("ru"))
    val dateFmt = SimpleDateFormat("EEEE, d MMMM", Locale.forLanguageTag("ru"))
    Column(
        modifier = GlanceModifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = timeFmt.format(now),
            style = TextStyle(
                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = dateFmt.format(now).replaceFirstChar { it.uppercase() },
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                fontSize = 11.sp
            )
        )
    }
}

@Composable
private fun QuickLaunchContent(palette: KotoGlassPalette) {
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .cornerRadius(12.dp)
                .background(ColorProvider(Color(palette.accentArgb.toInt())))
                .padding(vertical = 8.dp, horizontal = 10.dp)
                .clickable(actionStartActivity<MainActivity>()),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Чат Koto",
                style = TextStyle(
                    color = ColorProvider(Color(palette.accentTextArgb.toInt())),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(modifier = GlanceModifier.width(8.dp))
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .cornerRadius(12.dp)
                .background(ColorProvider(Color(palette.subtleChipArgb.toInt())))
                .padding(vertical = 8.dp, horizontal = 10.dp)
                .clickable(actionStartActivity<MainActivity>()),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Открыть",
                style = TextStyle(
                    color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

@Composable
private fun NoteContent(spec: WidgetSpec, palette: KotoGlassPalette) {
    Text(
        text = spec.noteBody.ifBlank { "Заметка пуста" },
        maxLines = 5,
        style = TextStyle(
            color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
            fontSize = 12.sp
        )
    )
}

@Composable
private fun LocalModelStatusContent(
    rt: com.koto.companion.data.localai.LocalRuntimeState?,
    hw: com.koto.companion.data.localai.DeviceHardwareSnapshot?,
    palette: KotoGlassPalette
) {
    val modelLine = rt?.loadedModelName?.ifBlank { "Не загружена" } ?: "Офлайн"
    val metricLine = when {
        rt != null && rt.lastDecodeTokPerSec > 0.1 ->
            String.format(Locale.US, "%.1f tok/s · ctx %d", rt.lastDecodeTokPerSec, rt.activeCtx)
        hw != null -> "Свободно ${hw.availableRamMb} МБ RAM"
        else -> "ARM64 NEON"
    }
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Text(
            text = modelLine,
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = metricLine,
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                fontSize = 11.sp
            )
        )
        if (hw != null) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = String.format(Locale.US, "%.1f °C · %s", hw.batteryTempC, hw.thermalLevel.label),
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                    fontSize = 10.sp
                )
            )
        }
    }
}

@Composable
private fun AgentStatusContent(
    snap: com.koto.companion.domain.model.AgentExecutionSnapshot?,
    spec: WidgetSpec,
    palette: KotoGlassPalette
) {
    val pct = if (snap != null && snap.isRunning) (snap.progress * 100f).toInt().coerceIn(0, 100)
    else (spec.completionRatio() * 100f).toInt()
    val status = snap?.statusLabel?.ifBlank { "Ожидание поручений" } ?: spec.subtitle.ifBlank { "Ожидание поручений" }
    val filledBars = (pct / 10).coerceIn(0, 10)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Text(
            text = status,
            maxLines = 2,
            style = TextStyle(
                color = ColorProvider(Color(palette.primaryTextArgb.toInt())),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 10) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(8.dp)
                        .cornerRadius(3.dp)
                        .background(
                            ColorProvider(
                                Color(if (i < filledBars) palette.accentArgb.toInt() else palette.progressTrackArgb.toInt())
                            )
                        )
                ) {}
                if (i < 9) Spacer(modifier = GlanceModifier.width(3.dp))
            }
        }
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = if (snap != null && snap.steps.isNotEmpty()) "${snap.steps.count { it.status == com.koto.companion.domain.model.AgentStepStatus.VERIFIED }}/${snap.steps.size} шагов" else "$pct%",
            style = TextStyle(
                color = ColorProvider(Color(palette.secondaryTextArgb.toInt())),
                fontSize = 10.sp
            )
        )
    }
}

@Composable
private fun GlassActionButton(
    label: String,
    bgArgb: Long,
    fgArgb: Long,
    onClick: androidx.glance.action.Action
) {
    Box(
        modifier = GlanceModifier
            .cornerRadius(10.dp)
            .background(ColorProvider(Color(bgArgb.toInt())))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clickable(onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = ColorProvider(Color(fgArgb.toInt())),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

const val EXTRA_OPEN_WIDGETS = "extra_open_widgets"
const val EXTRA_CONFIGURE_APPWIDGET_ID = "extra_configure_appwidget_id"
