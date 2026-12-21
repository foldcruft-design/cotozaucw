package com.koto.companion.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.theme.LocalLiquidGlassSettings

/**
 * Pure-JVM testable WindowInsets & keyboard clearance math.
 * Guarantees zero double-padding between IME, navigation bar, and floating dock.
 */
object ChatInsetsMath {
    const val FLOATING_DOCK_HEIGHT_DP = 64
    const val FLOATING_DOCK_VERTICAL_MARGIN_DP = 10
    const val INPUT_ABOVE_IME_GAP_DP = 10

    fun dockReserveDp(navBarBottomDp: Int, dockVisible: Boolean): Int {
        if (!dockVisible) return navBarBottomDp.coerceAtLeast(0)
        return navBarBottomDp.coerceAtLeast(0) + FLOATING_DOCK_HEIGHT_DP + FLOATING_DOCK_VERTICAL_MARGIN_DP * 2
    }

    /**
     * Bottom inset applied directly to the chat input bar wrapper so it sits:
     * - 10 dp above the software keyboard when IME is open (no double navBar padding!)
     * - directly above the floating dock when IME is closed
     */
    fun chatInputBottomClearanceDp(
        imeBottomDp: Int,
        navBarBottomDp: Int,
        dockVisible: Boolean
    ): Int {
        return if (imeBottomDp > 0) {
            imeBottomDp + INPUT_ABOVE_IME_GAP_DP
        } else {
            dockReserveDp(navBarBottomDp, dockVisible) + KotoSpacing.sm.value.toInt()
        }
    }

    fun isImeOpen(imeBottomPx: Int): Boolean = imeBottomPx > 0
}

/**
 * Koto Liquid Glass optical surface.
 * Uses multi-layer translucent gradients, soft edge refraction, dynamic top specular highlight,
 * hairline reflective border, and optional hardware-accelerated blur (Android 12+ RenderEffect
 * applied ONLY to a background layer — text stays razor sharp, never per-message heavy blur).
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    strong: Boolean = false,
    enableBlurLayer: Boolean = false,
    padding: PaddingValues = PaddingValues(KotoSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val shape = RoundedCornerShape(cornerRadius)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val useScale = cfg.animationsEnabled && onClick != null
    val scale by animateFloatAsState(
        targetValue = if (useScale && pressed) 0.975f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassScale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.88f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "glassAlpha"
    )

    val baseSurface = if (strong) g.glassSurfaceStrong else g.glassSurface
    // Rendering-only readability clamp (separate from stored LiquidGlassSettings 0.20f..1.0f bounds).
    val effOpacity = (baseSurface.alpha * (0.45f + 0.72f * cfg.glassOpacity)).coerceIn(0.20f, 0.96f)
    val surfaceColor = baseSurface.copy(alpha = effOpacity)
    val specStrength = if (cfg.batterySaverEffects) cfg.specularIntensity * 0.45f else cfg.specularIntensity
    val canBlur = enableBlurLayer &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !cfg.batterySaverEffects &&
        cfg.blurIntensity > 0.05f

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            g.glassHighlight.copy(alpha = (g.glassHighlight.alpha * (0.4f + 0.85f * specStrength)).coerceIn(0f, 1f)),
            g.glassBorder.copy(alpha = (g.glassBorder.alpha * (0.6f + 0.6f * specStrength)).coerceIn(0f, 1f)),
            if (g.isDark) Color.White.copy(alpha = 0.08f * specStrength) else g.glassBorderStrong.copy(alpha = 0.55f)
        ),
        start = Offset(0f, 0f),
        end = Offset(600f, 600f)
    )

    val elevation = when {
        cfg.batterySaverEffects -> 0.dp
        g.isAmoled -> 0.dp
        g.isDark -> if (strong) 6.dp else 2.dp
        else -> if (strong) 10.dp else 4.dp
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = pressAlpha
            }
            .then(
                if (elevation > 0.dp) {
                    Modifier.shadow(
                        elevation = elevation,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (g.isDark) 0.45f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (g.isDark) 0.55f else 0.18f)
                    )
                } else Modifier
            )
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
    ) {
        // Optional blurred optical substrate (Android 12+ RenderEffect, never blurs foreground text)
        if (canBlur) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur((10f + 16f * cfg.blurIntensity).dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                g.glassRefractionTop.copy(alpha = g.glassRefractionTop.alpha * 0.9f),
                                surfaceColor,
                                g.glassRefractionBottom
                            )
                        )
                    )
            )
        }

        // Core translucent glass layer + soft diagonal refraction sheen
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(surfaceColor)
                .drawWithContent {
                    drawContent()
                    if (specStrength > 0.02f) {
                        // Top specular lens highlight
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (if (g.isDark) 0.11f else 0.34f) * specStrength),
                                    Color.Transparent
                                ),
                                endY = size.height * 0.42f
                            )
                        )
                        // Subtle bottom refraction bounce
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    (if (g.isDark) Color.White else Color.Black).copy(alpha = 0.03f * specStrength)
                                ),
                                startY = size.height * 0.65f
                            )
                        )
                    }
                }
                .border(BorderStroke(0.9.dp, borderBrush), shape)
        )

        Box(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun LiquidGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    cornerRadius: Dp = 16.dp
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (cfg.animationsEnabled && pressed && enabled) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "btnScale"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bg = when {
        !enabled -> g.buttonSubtleBg.copy(alpha = 0.5f)
        primary -> g.buttonPrimaryBg
        active -> g.glassSurfaceStrong
        else -> g.buttonSubtleBg
    }
    val fg = when {
        !enabled -> g.textTertiary
        primary -> g.buttonPrimaryFg
        active -> g.textPrimary
        else -> g.buttonSubtleFg
    }
    val borderColor = when {
        primary -> Color.Transparent
        active -> g.glassBorderStrong
        else -> g.glassBorder
    }

    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .border(BorderStroke(0.9.dp, borderColor), shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = KotoSpacing.lg, vertical = KotoSpacing.sm + 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(KotoSpacing.sm))
            }
            Text(
                text = text,
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (primary || active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun LiquidGlassNavigation(
    destinations: List<DockDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val haptics = LocalHapticFeedback.current

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (cfg.animationsEnabled) {
            slideInVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f),
                initialOffsetY = { it + 48 }
            ) + fadeIn(tween(180))
        } else fadeIn(tween(0)),
        exit = if (cfg.animationsEnabled) {
            slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it + 48 }
            ) + fadeOut(tween(140))
        } else fadeOut(tween(0))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm + 2.dp),
            contentAlignment = Alignment.Center
        ) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                strong = true,
                enableBlurLayer = true,
                padding = PaddingValues(KotoSpacing.xs + 2.dp)
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val count = destinations.size.coerceAtLeast(1)
                    val itemWidth = maxWidth / count
                    val indicatorOffset by animateDpAsState(
                        targetValue = itemWidth * selectedIndex.coerceIn(0, count - 1),
                        animationSpec = if (cfg.animationsEnabled) {
                            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.78f)
                        } else tween(0),
                        label = "dockPill"
                    )

                    // Sliding refracted crystal indicator pill
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(itemWidth)
                            .height(50.dp)
                            .padding(horizontal = 2.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        if (g.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.92f),
                                        if (g.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE7ECF2).copy(alpha = 0.72f)
                                    )
                                )
                            )
                            .border(
                                0.8.dp,
                                Brush.verticalGradient(listOf(g.glassHighlight, g.glassBorder)),
                                RoundedCornerShape(22.dp)
                            )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            val selected = idx == selectedIndex
                            val interaction = remember { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable(interactionSource = interaction, indication = null) {
                                        if (!selected) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelect(idx)
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = dest.icon,
                                    contentDescription = dest.label,
                                    tint = if (selected) g.textPrimary else g.textTertiary,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = dest.label,
                                    color = if (selected) g.textPrimary else g.textTertiary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LiquidGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    minLines: Int = 1,
    maxLines: Int = 5,
    singleLine: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    contentPadding: PaddingValues = PaddingValues(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm + 2.dp)
) {
    val g = LocalKotoGlass.current
    Row(
        modifier = modifier.padding(contentPadding),
        verticalAlignment = if (maxLines > 1) Alignment.Bottom else Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(KotoSpacing.xs))
        }
        Box(modifier = Modifier.weight(1f).padding(vertical = KotoSpacing.xs)) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    style = textStyle,
                    color = g.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                textStyle = textStyle.copy(color = g.textPrimary),
                cursorBrush = SolidColor(g.textPrimary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(KotoSpacing.xs))
            trailingIcon()
        }
    }
}

@Composable
fun LiquidGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = if (g.isDark) g.buttonPrimaryFg else Color.White,
            checkedTrackColor = g.textPrimary,
            uncheckedThumbColor = g.textSecondary,
            uncheckedTrackColor = g.buttonSubtleBg,
            uncheckedBorderColor = g.glassBorder
        )
    )
}

@Composable
fun LiquidGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = g.textPrimary,
            activeTrackColor = g.textPrimary,
            inactiveTrackColor = g.buttonSubtleBg
        )
    )
}

@Composable
fun LiquidGlassDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    buttons: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = KotoSpacing.xl),
            contentAlignment = Alignment.Center
        ) {
            LiquidGlassSurface(
                modifier = modifier.fillMaxWidth(),
                cornerRadius = 28.dp,
                strong = true,
                enableBlurLayer = true,
                padding = PaddingValues(KotoSpacing.xl)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary
                    )
                    content()
                    Spacer(Modifier.height(KotoSpacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(KotoSpacing.sm, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        buttons()
                    }
                }
            }
        }
    }
}

@Composable
fun LiquidGlassBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(if (cfg.animationsEnabled) 180 else 0)),
        exit = fadeOut(tween(if (cfg.animationsEnabled) 150 else 0))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (g.isDark) 0.52f else 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            LiquidGlassSurface(
                modifier = modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(KotoSpacing.md)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { /* consume */ }
                    ),
                cornerRadius = 28.dp,
                strong = true,
                enableBlurLayer = true,
                padding = PaddingValues(KotoSpacing.lg)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(g.textTertiary.copy(alpha = 0.5f))
                    )
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = g.textPrimary
                        )
                    }
                    content()
                }
            }
        }
    }
}

/**
 * Airy chat message container:
 * - Assistant answers are frameless & lightweight for long-form reading (Markdown, LaTeX, tables, code).
 * - User prompts sit inside a sleek translucent Liquid Glass bubble.
 */
@Composable
fun LiquidGlassChatBubble(
    isUser: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    if (isUser) {
        val shape = RoundedCornerShape(
            topStart = 22.dp,
            topEnd = 22.dp,
            bottomStart = 22.dp,
            bottomEnd = 8.dp
        )
        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            g.buttonPrimaryBg,
                            g.buttonPrimaryBg.copy(alpha = 0.90f)
                        )
                    )
                )
                .border(
                    0.8.dp,
                    if (g.isDark) Color.White.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.14f),
                    shape
                )
                .padding(horizontal = KotoSpacing.lg - 2.dp, vertical = KotoSpacing.sm + 2.dp)
        ) {
            Column(content = content)
        }
    } else if (isError) {
        val shape = RoundedCornerShape(18.dp)
        Box(
            modifier = modifier
                .clip(shape)
                .background(g.dangerSoft)
                .border(0.8.dp, g.danger.copy(alpha = 0.35f), shape)
                .padding(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm + 2.dp)
        ) {
            Column(content = content)
        }
    } else {
        // Lightweight airy AI response — zero heavy box frame around every answer
        Column(
            modifier = modifier
                .padding(horizontal = KotoSpacing.xs, vertical = KotoSpacing.xs),
            content = content
        )
    }
}

@Composable
fun <T> LiquidGlassDropdown(
    label: String,
    selectedText: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(g.buttonSubtleBg)
                .border(0.8.dp, g.glassBorder, RoundedCornerShape(14.dp))
                .clickable { expanded = true }
                .padding(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KotoSpacing.xs)
        ) {
            if (label.isNotBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = g.textTertiary,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = selectedText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = g.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = g.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(g.glassSurfaceStrong.copy(alpha = 0.96f))
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}
