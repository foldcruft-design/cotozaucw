package com.koto.companion.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.koto.companion.R
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.LiquidGlassSettings
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.KotoGlassCard
import com.koto.companion.ui.components.KotoSegmentedBar
import com.koto.companion.ui.components.LiquidGlassSlider
import com.koto.companion.ui.components.SettingToggleRow
import com.koto.companion.ui.glass.LiquidGlassBackdropProvider
import com.koto.companion.ui.glass.LiquidGlassBackgroundResolver
import com.koto.companion.ui.glass.LiquidGlassContainer
import com.koto.companion.ui.glass.LiquidGlassMaterial
import com.koto.companion.ui.glass.LiquidGlassQualityManager
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.glass.rememberLiquidGlassBackdropState
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import kotlin.math.roundToInt

/**
 * Interactive optical verification test bench for Koto Liquid Glass.
 * Displays a crisp high-contrast geometric grid + calibration spectrum + active wallpaper
 * inside a dedicated [LiquidGlassBackdropProvider]. Drag the convex lens across the grid:
 * lines INSIDE the glass bend and disperse via real AGSL SDF refraction, while lines
 * OUTSIDE stay perfectly straight and untouched.
 */
@Composable
fun GlassPreviewScreen(
    vm: KotoViewModel,
    onBack: () -> Unit
) {
    val g = LocalKotoGlass.current
    val settings by vm.liquidGlassSettings.collectAsState()
    val hardware by vm.deviceHardware.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val density = LocalDensity.current

    val selectedMaterial = LiquidGlassMaterial.fromName(settings.materialPreset)
    val quality = remember(settings, hardware.thermalLevel, themeMode) {
        LiquidGlassQualityManager.currentQuality(
            settings = settings,
            thermalLevel = hardware.thermalLevel,
            isStreamingLocalLlm = false,
            isAmoledTheme = themeMode == AppThemeMode.AMOLED
        )
    }
    val previewBackdrop = rememberLiquidGlassBackdropState(
        quality = quality,
        thermalLevel = hardware.thermalLevel,
        isStreamingLocalLlm = false
    )

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val dockBottom = maxOf(
        measuredDockDp.dp,
        navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp
    ) + KotoSpacing.lg

    var lensOffsetX by remember { mutableFloatStateOf(0f) }
    var lensOffsetY by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = KotoSpacing.lg,
                end = KotoSpacing.lg,
                top = KotoSpacing.sm,
                bottom = dockBottom
            ),
        verticalArrangement = Arrangement.spacedBy(KotoSpacing.md)
    ) {
        // Compact glass top bar
        LiquidGlassContainer(
            modifier = Modifier.fillMaxWidth(),
            material = selectedMaterial,
            cornerRadius = 22.dp,
            padding = PaddingValues(horizontal = KotoSpacing.xs, vertical = KotoSpacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Назад",
                        tint = g.textPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Тест-стенд стекла",
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Двигайте линзу · ${quality.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = g.textPrimary,
                    modifier = Modifier.padding(end = KotoSpacing.md).size(20.dp)
                )
            }
        }

        // Optical verification stage: grid + calibration photo in Layer 1, draggable Prism lens in Layer 2
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, g.glassBorderStrong, RoundedCornerShape(24.dp))
        ) {
            val stageW = with(density) { maxWidth.toPx() }
            val stageH = with(density) { maxHeight.toPx() }
            val lensW = with(density) { 196.dp.toPx() }
            val lensH = with(density) { 118.dp.toPx() }
            val maxShiftX = ((stageW - lensW) * 0.5f).coerceAtLeast(0f)
            val maxShiftY = ((stageH - lensH) * 0.5f).coerceAtLeast(0f)

            val preset = LiquidGlassBackgroundResolver.parsePreset(settings.backgroundPreset)
            val bgRes = LiquidGlassBackgroundResolver.drawableResFor(preset) ?: R.drawable.koto_bg_silver

            LiquidGlassBackdropProvider(
                backdropState = previewBackdrop,
                backdropContent = {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(bgRes),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // High-contrast test grid & optical calibration strip
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val step = 28.dp.toPx()
                            val lineColor = Color.White.copy(alpha = 0.58f)
                            val accentLine = Color.Black.copy(alpha = 0.34f)
                            var x = step
                            while (x < size.width) {
                                drawLine(accentLine, Offset(x + 1f, 0f), Offset(x + 1f, size.height), strokeWidth = 2f)
                                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.6f)
                                x += step
                            }
                            var y = step
                            while (y < size.height) {
                                drawLine(accentLine, Offset(0f, y + 1f), Offset(size.width, y + 1f), strokeWidth = 2f)
                                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.6f)
                                y += step
                            }
                            // Horizontal spectrum bar to reveal real RGB chromatic dispersion
                            val barTop = size.height * 0.72f
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFFF4D6D),
                                        Color(0xFFFFC107),
                                        Color(0xFF00E676),
                                        Color(0xFF00B0FF),
                                        Color(0xFF7C4DFF)
                                    )
                                ),
                                topLeft = Offset(0f, barTop),
                                size = Size(size.width, 10.dp.toPx())
                            )
                        }
                        Text(
                            text = "ОПТИКА KOTO · 12345",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp)
                        )
                        Text(
                            text = "Линии снаружи прямые — внутри искажаются",
                            color = Color.White.copy(alpha = 0.92f),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)
                        )
                    }
                },
                overlayContent = {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset {
                                IntOffset(
                                    lensOffsetX.coerceIn(-maxShiftX, maxShiftX).roundToInt(),
                                    lensOffsetY.coerceIn(-maxShiftY, maxShiftY).roundToInt()
                                )
                            }
                            .width(196.dp)
                            .height(118.dp)
                            .pointerInput(maxShiftX, maxShiftY) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    lensOffsetX = (lensOffsetX + dragAmount.x).coerceIn(-maxShiftX, maxShiftX)
                                    lensOffsetY = (lensOffsetY + dragAmount.y).coerceIn(-maxShiftY, maxShiftY)
                                }
                            }
                    ) {
                        LiquidGlassContainer(
                            modifier = Modifier.fillMaxSize(),
                            material = selectedMaterial,
                            cornerRadius = 36.dp,
                            sampleBackdrop = true,
                            refractionBoost = 1.25f,
                            thicknessBoost = 1.15f,
                            padding = PaddingValues(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenWith,
                                    contentDescription = "Перетащить линзу",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = selectedMaterial.displayName,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            )
        }

        // Material selector
        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Материал линзы", style = MaterialTheme.typography.titleSmall, color = g.textPrimary)
            Spacer(Modifier.height(8.dp))
            KotoSegmentedBar(
                items = listOf(
                    "PRISM" to "Prism",
                    "CLEAR" to "Clear",
                    "CRYSTAL" to "Крист.",
                    "REGULAR" to "Обыч.",
                    "TINTED" to "Тон"
                ),
                selectedId = settings.materialPreset,
                onSelect = { preset ->
                    vm.updateLiquidGlassSettings(settings.copy(materialPreset = preset))
                }
            )
        }

        // Real-time optical parameters
        KotoGlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Оптические параметры", style = MaterialTheme.typography.titleSmall, color = g.textPrimary)
            Spacer(Modifier.height(8.dp))

            Text("Преломление: ${(settings.refractionStrength * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.refractionStrength,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(refractionStrength = it)) },
                valueRange = LiquidGlassSettings.MIN_REFRACTION_STRENGTH..LiquidGlassSettings.MAX_REFRACTION_STRENGTH
            )

            Text("Толщина линзы: ${(settings.lensThickness * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.lensThickness,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(lensThickness = it)) },
                valueRange = LiquidGlassSettings.MIN_LENS_THICKNESS..LiquidGlassSettings.MAX_LENS_THICKNESS
            )

            Text("Хроматическая дисперсия: ${(settings.dispersionStrength * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.dispersionStrength,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(dispersionStrength = it)) },
                valueRange = LiquidGlassSettings.MIN_DISPERSION_STRENGTH..LiquidGlassSettings.MAX_DISPERSION_STRENGTH
            )

            Text("Размытие фона: ${(settings.blurIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.blurIntensity,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(blurIntensity = it)) },
                valueRange = LiquidGlassSettings.MIN_BLUR_INTENSITY..LiquidGlassSettings.MAX_BLUR_INTENSITY
            )

            Text("Плотность стекла: ${(settings.glassOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.glassOpacity,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(glassOpacity = it)) },
                valueRange = LiquidGlassSettings.MIN_GLASS_OPACITY..LiquidGlassSettings.MAX_GLASS_OPACITY
            )

            Text("Блики: ${(settings.specularIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.specularIntensity,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(specularIntensity = it)) },
                valueRange = LiquidGlassSettings.MIN_SPECULAR_INTENSITY..LiquidGlassSettings.MAX_SPECULAR_INTENSITY
            )

            Text("Насыщенность сквозь линзу: ${(settings.saturation * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
            LiquidGlassSlider(
                value = settings.saturation,
                onValueChange = { vm.updateLiquidGlassSettings(settings.copy(saturation = it)) },
                valueRange = LiquidGlassSettings.MIN_SATURATION..LiquidGlassSettings.MAX_SATURATION
            )

            Spacer(Modifier.height(4.dp))
            SettingToggleRow("Радужные блики (Prism)", settings.prismRainbowsEnabled) {
                vm.updateLiquidGlassSettings(settings.copy(prismRainbowsEnabled = it))
            }
        }
    }
}
