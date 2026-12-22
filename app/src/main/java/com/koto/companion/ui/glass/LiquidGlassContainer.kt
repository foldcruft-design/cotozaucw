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
 * Features genuine liquid deformation on press (directional squash/stretch,
 * corner morphing via [LiquidGlassMorphEngine], subtle touch-driven tilt, and
 * live caustic specular tracking).
 */
@Composable
fun LiquidGlassContainer(
    modifier: Modifier = Modifier,
    material: LiquidGlassMaterial = LiquidGlassMaterial.REGULAR,
    cornerRadius: Dp = 24.dp,
    sampleBackdrop: Boolean = true,
    overrideTint: Color? = null,
    opacityScale: Float = 1.0f,
    refractionBoost: Float = 1.0f,
    thicknessBoost: Float = 1.0f,
    isInsideBackdropSource: Boolean = false,
    padding: PaddingValues = PaddingValues(KotoSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val glassTouch = rememberLiquidGlassInteractionState()

    val allowMotion = cfg.animationsEnabled && !cfg.reducedMotion
    val activeTouch = pressed || glassTouch.isPressed
    val interactive = onClick != null

    val morphProgress by animateFloatAsState(
        targetValue = if (allowMotion && interactive && activeTouch) 1f else 0f,
        animationSpec = if (allowMotion) {
            spring(stiffness = 380f, dampingRatio = 0.62f)
        } else tween(0),
        label = "glassMorphPress"
    )
    // True liquid squash & stretch + slight corner softening under finger pressure
    val deformX = 1f + morphProgress * 0.022f
    val deformY = 1f - morphProgress * 0.030f
    val dynamicCorner by animateDpAsState(
        targetValue = (cornerRadius.value + morphProgress * 3.5f).dp,
        animationSpec = if (allowMotion) {
            spring(stiffness = 420f, dampingRatio = 0.68f)
        } else tween(0),
        label = "glassMorphCorner"
    )
    val tiltX = if (allowMotion && interactive) (-glassTouch.dragDeltaNormalized.y * 2.4f * morphProgress) else 0f
    val tiltY = if (allowMotion && interactive) (glassTouch.dragDeltaNormalized.x * 2.4f * morphProgress) else 0f
    val specStrength = rememberAnimatedSpecularStrength(glassTouch, allowMotion)
    val shape = RoundedCornerShape(dynamicCorner)

    val elevation = when {
        cfg.batterySaverEffects || cfg.reducedTransparency || g.isAmoled -> 0.dp
        material == LiquidGlassMaterial.PRISM || material == LiquidGlassMaterial.CLEAR -> if (g.isDark) 6.dp else 10.dp
        g.isDark -> 4.dp
        else -> 8.dp
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = deformX
                scaleY = deformY
                rotationX = tiltX
                rotationY = tiltY
                cameraDistance = 12f * density
            }
            .then(
                if (elevation > 0.dp) {
                    Modifier.shadow(
                        elevation = elevation,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (g.isDark) 0.34f else 0.09f),
                        spotColor = Color.Black.copy(alpha = if (g.isDark) 0.42f else 0.13f)
                    )
                } else Modifier
            )
            .clip(shape)
            .liquidGlassTouchSpecular(glassTouch, enabled = allowMotion)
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
            cornerRadius = dynamicCorner,
            interactionState = glassTouch,
            specularStrength = specStrength,
            overrideTint = overrideTint,
            sampleBackdrop = sampleBackdrop,
            opacityScale = opacityScale,
            refractionBoost = refractionBoost,
            thicknessBoost = thicknessBoost,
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
    material: LiquidGlassMaterial = LiquidGlassMaterial.PRISM,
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
 * Calm, readable, slightly translucent surface for catalog rows, settings sections, and content.
 * Keeps background imagery softly felt without applying expensive GPU blur to every LazyColumn card.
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
        cfg.reducedTransparency && g.isAmoled -> Color(0xFF0E1116)
        cfg.reducedTransparency && g.isDark -> Color(0xFF1A1F28)
        cfg.reducedTransparency -> Color(0xFFFFFFFF)
        highlighted && g.isAmoled -> Color(0xFF141820).copy(alpha = 0.90f)
        highlighted && g.isDark -> Color(0xFF1E242F).copy(alpha = 0.86f)
        highlighted -> Color(0xFFFFFFFF).copy(alpha = 0.90f)
        g.isAmoled -> Color(0xFF0D1016).copy(alpha = 0.86f)
        g.isDark -> Color(0xFF151921).copy(alpha = 0.78f)
        else -> Color(0xFFFFFFFF).copy(alpha = 0.80f)
    }

    val borderColor = when {
        cfg.highContrast -> if (g.isDark) Color.White.copy(alpha = 0.36f) else Color(0xFF14171C).copy(alpha = 0.28f)
        highlighted -> g.glassBorderStrong
        else -> if (g.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.65f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(if (highlighted || cfg.highContrast) 1.dp else 0.75.dp, borderColor, shape)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(padding),
        content = content
    )
}
