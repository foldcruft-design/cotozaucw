package com.koto.companion.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.koto.companion.ui.glass.LiquidGlassContainer
import com.koto.companion.ui.glass.LiquidGlassMaterial
import com.koto.companion.ui.glass.LiquidGlassMorphEngine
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
 * Backward-compatible facade over the Koto Liquid Glass optical renderer ([LiquidGlassContainer]).
 * Uses real AGSL SDF refraction + backdrop sampling on API 33+, RenderEffect blur on API 31–32,
 * and crisp GPU frosted fallback on older APIs / Eco mode. Text and icons are never blurred.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    strong: Boolean = false,
    enableBlurLayer: Boolean = false,
    material: LiquidGlassMaterial? = null,
    padding: PaddingValues = PaddingValues(KotoSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    val resolvedMaterial = material ?: when {
        g.isAmoled -> LiquidGlassMaterial.AMOLED
        strong && g.isDark -> LiquidGlassMaterial.REGULAR
        strong -> LiquidGlassMaterial.CRYSTAL
        enableBlurLayer -> LiquidGlassMaterial.CLEAR
        else -> LiquidGlassMaterial.REGULAR
    }
    LiquidGlassContainer(
        modifier = modifier,
        material = resolvedMaterial,
        cornerRadius = cornerRadius,
        sampleBackdrop = enableBlurLayer,
        padding = padding,
        onClick = onClick,
        content = content
    )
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
    modifier: Modifier = Modifier,
    onMeasuredHeightDp: ((Float) -> Unit)? = null
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val allowMotion = cfg.animationsEnabled && !cfg.reducedMotion

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (allowMotion) {
            slideInVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f),
                initialOffsetY = { it + 48 }
            ) + fadeIn(tween(180))
        } else fadeIn(tween(0)),
        exit = if (allowMotion) {
            slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it + 48 }
            ) + fadeOut(tween(140))
        } else fadeOut(tween(0))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Ultra-light edge feather so live wallpaper & scrolling content refract clearly through the dock
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            (if (g.isAmoled) Color.Black else g.bgBottom).copy(alpha = if (g.isDark) 0.14f else 0.10f)
                        )
                    )
                )
                .onGloballyPositioned { coords ->
                    val dp = with(density) { coords.size.height.toDp().value }
                    onMeasuredHeightDp?.invoke(dp)
                }
                .navigationBarsPadding()
                .padding(horizontal = KotoSpacing.md, vertical = KotoSpacing.sm + 2.dp),
            contentAlignment = Alignment.Center
        ) {
            val dockMaterial = if (g.isAmoled) {
                LiquidGlassMaterial.AMOLED
            } else {
                LiquidGlassMaterial.fromName(cfg.materialPreset)
            }
            LiquidGlassContainer(
                modifier = Modifier.fillMaxWidth(),
                material = dockMaterial,
                cornerRadius = 30.dp,
                sampleBackdrop = true,
                opacityScale = if (g.isDark) 0.90f else 0.92f,
                refractionBoost = 1.15f,
                thicknessBoost = 1.12f,
                padding = PaddingValues(KotoSpacing.xs + 2.dp)
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val count = destinations.size.coerceAtLeast(1)
                    val itemWidth = maxWidth / count
                    val clampedTarget = selectedIndex.coerceIn(0, count - 1)
                    val animatedPosition by animateFloatAsState(
                        targetValue = clampedTarget.toFloat(),
                        animationSpec = if (allowMotion) {
                            spring(stiffness = 340f, dampingRatio = 0.68f)
                        } else tween(0),
                        label = "dockLiquidPos"
                    )
                    // Liquid droplet horizontal stretch & slight vertical squash while travelling
                    val travelDelta = (animatedPosition - kotlin.math.floor(animatedPosition.toDouble()).toFloat())
                    val stretchX = if (allowMotion) LiquidGlassMorphEngine.pillStretchFactor(travelDelta, 0.30f) else 1f
                    val squashY = if (allowMotion) LiquidGlassMorphEngine.pillSquashScaleY(stretchX) else 1f
                    val indicatorOffset = itemWidth * animatedPosition

                    // Transparent volumetric liquid lens pill (refractive rim, clear core, soft caustic glow)
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(itemWidth)
                            .height(50.dp)
                            .padding(horizontal = 2.dp)
                            .graphicsLayer {
                                scaleX = stretchX
                                scaleY = squashY
                            }
                            .clip(RoundedCornerShape(23.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (g.isDark) 0.24f else 0.56f),
                                        Color.White.copy(alpha = if (g.isDark) 0.06f else 0.16f),
                                        Color.White.copy(alpha = if (g.isDark) 0.14f else 0.34f)
                                    )
                                )
                            )
                            .border(
                                if (cfg.highContrast) 1.3.dp else 1.0.dp,
                                Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (g.isDark) 0.62f else 0.94f),
                                        if (cfg.prismRainbowsEnabled && !cfg.highContrast) Color(0xFFB6E0FF).copy(alpha = 0.52f)
                                        else g.glassBorder,
                                        if (cfg.prismRainbowsEnabled && !cfg.highContrast) Color(0xFFFFCEE6).copy(alpha = 0.42f)
                                        else Color.White.copy(alpha = 0.22f)
                                    )
                                ),
                                RoundedCornerShape(23.dp)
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
                                    tint = if (selected) g.textPrimary else g.textSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = dest.label,
                                    color = if (selected) g.textPrimary else g.textSecondary,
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
