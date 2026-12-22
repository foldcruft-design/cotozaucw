package com.koto.companion

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.koto.companion.domain.model.AppThemeMode
import com.koto.companion.domain.model.LiquidGlassSettings
import com.koto.companion.ui.components.DockDestination
import com.koto.companion.ui.components.LiquidGlassNavigation
import com.koto.companion.ui.components.ModelBrandGlassContainer
import com.koto.companion.ui.components.ModelBrandIconResolver
import com.koto.companion.ui.components.ModelCard
import com.koto.companion.ui.components.ModelCardData
import com.koto.companion.ui.glass.LiquidGlassBackdropProvider
import com.koto.companion.ui.glass.LiquidGlassQuality
import com.koto.companion.ui.glass.rememberLiquidGlassBackdropState
import com.koto.companion.ui.theme.KotoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Instrumentation screenshot test suite for Koto Liquid Glass UI, official brand logos,
 * bottom navigation dock optical refraction, compact ModelCard, and Light/Dark/AMOLED themes.
 *
 * Run on a real Android device/emulator (e.g. OnePlus Ace 3) via:
 *   ./gradlew connectedDebugAndroidTest
 *
 * Captured PNGs are saved inside the app's cacheDir/liquid_glass_screenshots/.
 */
@RunWith(AndroidJUnit4::class)
class LiquidGlassScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun saveScreenshot(tag: String, fileName: String) {
        val image = composeRule.onNodeWithTag(tag).captureToImage()
        val bitmap = image.asAndroidBitmap()
        assertTrue("Screenshot bitmap must be non-empty", bitmap.width > 0 && bitmap.height > 0)

        val dir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "liquid_glass_screenshots"
        ).apply { mkdirs() }
        FileOutputStream(File(dir, fileName)).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun captureBrandLogos_lightAndDark() {
        val brands = listOf(
            ModelBrandIconResolver.BrandKey.GEMINI,
            ModelBrandIconResolver.BrandKey.CLAUDE,
            ModelBrandIconResolver.BrandKey.QWEN,
            ModelBrandIconResolver.BrandKey.DEEPSEEK,
            ModelBrandIconResolver.BrandKey.GEMMA,
            ModelBrandIconResolver.BrandKey.META,
            ModelBrandIconResolver.BrandKey.MISTRAL,
            ModelBrandIconResolver.BrandKey.PHI,
            ModelBrandIconResolver.BrandKey.HUGGINGFACE,
            ModelBrandIconResolver.BrandKey.OPENAI,
            ModelBrandIconResolver.BrandKey.ANTHROPIC,
            ModelBrandIconResolver.BrandKey.GROQ,
            ModelBrandIconResolver.BrandKey.OPENROUTER,
            ModelBrandIconResolver.BrandKey.XAI
        )

        listOf(AppThemeMode.LIGHT to "light", AppThemeMode.DARK to "dark", AppThemeMode.AMOLED to "amoled").forEach { (mode, suffix) ->
            composeRule.setContent {
                KotoTheme(mode = mode) {
                    Column(
                        modifier = Modifier
                            .testTag("brands_$suffix")
                            .fillMaxWidth()
                            .background(if (mode == AppThemeMode.LIGHT) Color(0xFFF3F5F8) else Color(0xFF0A0C10))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        brands.chunked(5).forEach { rowBrands ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                rowBrands.forEach { key ->
                                    ModelBrandGlassContainer(
                                        brandKey = key,
                                        contentDescription = key.name,
                                        size = 44.dp
                                    )
                                }
                            }
                        }
                    }
                }
            }
            composeRule.waitForIdle()
            saveScreenshot("brands_$suffix", "brands_$suffix.png")
        }
    }

    @Test
    fun captureLiquidGlassDockAndModelCard_allThemes() {
        val destinations = listOf(
            DockDestination("Главная", Icons.Outlined.Home),
            DockDestination("Чат", Icons.Outlined.ChatBubbleOutline),
            DockDestination("Модели", Icons.Outlined.AutoAwesome),
            DockDestination("Рабочий", Icons.Outlined.Dashboard),
            DockDestination("Опции", Icons.Outlined.Settings)
        )
        val sampleCard = ModelCardData(
            id = "gemini-2.5-flash",
            title = "Google Gemini",
            subtitle = "gemini-2.5-flash",
            description = "Мультимодальная модель с быстрой генерацией и поддержкой инструментов.",
            brandKey = ModelBrandIconResolver.BrandKey.GEMINI,
            supportsVision = true,
            supportsTools = true,
            statusBadge = "Используется сейчас",
            statusIsActive = true
        )

        listOf(AppThemeMode.LIGHT to "light", AppThemeMode.DARK to "dark", AppThemeMode.AMOLED to "amoled").forEach { (mode, suffix) ->
            composeRule.setContent {
                KotoTheme(
                    mode = mode,
                    glassSettings = LiquidGlassSettings()
                ) {
                    val backdropState = rememberLiquidGlassBackdropState(
                        quality = LiquidGlassQuality.ULTRA
                    )
                    GlassSceneFixture(
                        tag = "scene_$suffix",
                        mode = mode,
                        backdropState = backdropState,
                        card = sampleCard,
                        destinations = destinations
                    )
                }
            }
            composeRule.waitForIdle()
            saveScreenshot("scene_$suffix", "dock_and_card_$suffix.png")
        }
    }

    @Test
    fun capturePrismLensOverGrid() {
        composeRule.setContent {
            KotoTheme(
                mode = AppThemeMode.DARK,
                glassSettings = LiquidGlassSettings(
                    materialPreset = "PRISM",
                    refractionStrength = 1.0f,
                    lensThickness = 1.1f,
                    dispersionStrength = 0.9f,
                    prismRainbowsEnabled = true
                )
            ) {
                val backdropState = rememberLiquidGlassBackdropState(quality = LiquidGlassQuality.ULTRA)
                GlassSceneFixture(
                    tag = "prism_grid",
                    mode = AppThemeMode.DARK,
                    backdropState = backdropState,
                    card = ModelCardData(
                        id = "qwen3",
                        title = "Qwen3",
                        subtitle = "qwen3-1.7b",
                        description = "Проверка преломления линий и текста сквозь Prism Glass.",
                        brandKey = ModelBrandIconResolver.BrandKey.QWEN,
                        supportsTools = true
                    ),
                    destinations = listOf(
                        DockDestination("Koto", Icons.Outlined.Home),
                        DockDestination("Чат", Icons.Outlined.ChatBubbleOutline),
                        DockDestination("Дела", Icons.Outlined.Dashboard),
                        DockDestination("ИИ", Icons.Outlined.AutoAwesome),
                        DockDestination("Опции", Icons.Outlined.Settings)
                    )
                )
            }
        }
        composeRule.waitForIdle()
        saveScreenshot("prism_grid", "prism_grid_dark.png")
    }

    @Composable
    private fun GlassSceneFixture(
        tag: String,
        mode: AppThemeMode,
        backdropState: com.koto.companion.ui.glass.LiquidGlassBackdropState,
        card: ModelCardData,
        destinations: List<DockDestination>
    ) {
        val bgBrush = when (mode) {
            AppThemeMode.LIGHT -> Brush.verticalGradient(listOf(Color(0xFFEEF2F6), Color(0xFFDDE5EF)))
            AppThemeMode.DARK -> Brush.verticalGradient(listOf(Color(0xFF12151B), Color(0xFF1E2430)))
            AppThemeMode.AMOLED, AppThemeMode.SYSTEM -> Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF080A0D)))
        }
        Box(modifier = Modifier.testTag(tag).fillMaxSize().background(bgBrush)) {
            LiquidGlassBackdropProvider(
                backdropState = backdropState,
                backdropContent = {
                    com.koto.companion.ui.glass.LiquidGlassWallpaperLayer()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Koto Liquid Glass — ${mode.label}",
                            color = if (mode == AppThemeMode.LIGHT) Color(0xFF14171C) else Color(0xFFF6F8FA)
                        )
                        ModelCard(data = card)
                    }
                },
                overlayContent = {
                    LiquidGlassNavigation(
                        destinations = destinations,
                        selectedIndex = 2,
                        onSelect = {},
                        visible = true,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            )
        }
    }
}
