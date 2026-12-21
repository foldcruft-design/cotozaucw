package com.koto.companion.ui.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.theme.LocalLiquidGlassSettings

/**
 * Primary reusable optical Liquid Glass container.
 * Reserve for floating navigation, top control bars, message input capsule,
 * buttons, menus, dialogs, sheets, search bars, and active pills — NOT every list card.
 */
@Composable
fun LiquidGlassContainer(
    modifier: Modifier = Modifier,
    material: LiquidGlassMaterial = LiquidGlassMaterial.REGULAR,
    cornerRadius: Dp = 24.dp,
    sampleBackdrop: Boolean = true,
    overrideTint: Color? = null,
    opacityScale: Float = 1.0f,
    isInsideBackdropSource: Boolean = false,
    padding: PaddingValues = PaddingValues(KotoSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val shape = RoundedCornerShape(cornerRadius)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val glassTouch = rememberLiquidGlassInteractionState()

    val allowMotion = cfg.animationsEnabled && !cfg.reducedMotion
    val useScale = allowMotion && onClick != null
    val scale by animateFloatAsState(
        targetValue = if (useScale && pressed) 0.972f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "glassContainerScale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.92f else 1f,
        animationSpec = tween(durationMillis = if (allowMotion) 110 else 0),
        label = "glassContainerAlpha"
    )
    val specStrength = rememberAnimatedSpecularStrength(glassTouch, allowMotion)

    val elevation = when {
        cfg.batterySaverEffects || cfg.reducedTransparency || g.isAmoled -> 0.dp
        material == LiquidGlassMaterial.CLEAR -> if (g.isDark) 4.dp else 8.dp
        g.isDark -> 4.dp
        else -> 8.dp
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
                        ambientColor = Color.Black.copy(alpha = if (g.isDark) 0.36f else 0.10f),
                        spotColor = Color.Black.copy(alpha = if (g.isDark) 0.44f else 0.14f)
                    )
                } else Modifier
            )
            .clip(shape)
            .liquidGlassTouchSpecular(glassTouch, enabled = allowMotion && onClick != null)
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
        LiquidGlassOpticalSubstrate(
            material = material,
            cornerRadius = cornerRadius,
            interactionState = glassTouch,
            specularStrength = specStrength,
            overrideTint = overrideTint,
            sampleBackdrop = sampleBackdrop,
            opacityScale = opacityScale,
            isInsideBackdropSource = isInsideBackdropSource,
            modifier = Modifier.matchParentSize()
        )
        Box(modifier = Modifier.padding(padding), content = content)
    }
}

/**
 * Morphing optical capsule that transitions smoothly between a rounded rectangle
 * and a full circle/pill using [LiquidGlassMorphEngine.cornerRadiusMorph].
 */
@Composable
fun LiquidGlassMorphPill(
    morphToCircle: Float,
    modifier: Modifier = Modifier,
    heightDp: Dp = 44.dp,
    rectCornerRadius: Dp = 14.dp,
    material: LiquidGlassMaterial = LiquidGlassMaterial.CLEAR,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val cfg = LocalLiquidGlassSettings.current
    val targetRadius = LiquidGlassMorphEngine.cornerRadiusMorph(
        halfMinDim = heightDp.value * 0.5f,
        rectCornerRadius = rectCornerRadius.value,
        morphToCircle = morphToCircle
    ).dp
    val corner by animateDpAsState(
        targetValue = targetRadius,
        animationSpec = if (cfg.animationsEnabled && !cfg.reducedMotion) {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.76f)
        } else tween(0),
        label = "morphCorner"
    )
    LiquidGlassContainer(
        modifier = modifier,
        material = material,
        cornerRadius = corner,
        padding = PaddingValues(horizontal = KotoSpacing.md, vertical = KotoSpacing.xs),
        onClick = onClick,
        content = content
    )
}

/**
 * Calm, readable, flat surface for catalog rows, settings sections, and long-form content.
 * Eliminates "glass on glass" clutter and avoids applying GPU blur to every LazyColumn card.
 */
@Composable
fun KotoCalmCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    highlighted: Boolean = false,
    padding: PaddingValues = PaddingValues(KotoSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val shape = RoundedCornerShape(cornerRadius)

    val bg = when {
        highlighted && g.isAmoled -> Color(0xFF14181F)
        highlighted && g.isDark -> Color(0xFF212630)
        highlighted -> Color(0xFFFFFFFF)
        g.isAmoled -> Color(0xFF0D1014)
        g.isDark -> Color(0xFF181C23)
        else -> Color(0xFFFFFFFF).copy(alpha = if (cfg.reducedTransparency) 1f else 0.92f)
    }

    val borderColor = when {
        cfg.highContrast -> if (g.isDark) Color.White.copy(alpha = 0.34f) else Color(0xFF14171C).copy(alpha = 0.28f)
        highlighted -> g.glassBorderStrong
        else -> g.divider
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(if (highlighted || cfg.highContrast) 1.dp else 0.7.dp, borderColor, shape)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(padding),
        content = content
    )
}
