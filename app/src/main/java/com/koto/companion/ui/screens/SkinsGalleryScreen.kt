package com.koto.companion.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotSkinRules
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.MascotSkinSpec
import com.koto.companion.domain.model.MascotState
import com.koto.companion.domain.model.SkinAtmosphere
import com.koto.companion.domain.model.SkinCategory
import com.koto.companion.ui.components.ChatInsetsMath
import com.koto.companion.ui.components.LiquidGlassSlider
import com.koto.companion.ui.components.LiquidGlassTextField
import com.koto.companion.ui.glass.LiquidGlassContainer
import com.koto.companion.ui.glass.LiquidGlassMaterial
import com.koto.companion.ui.glass.LocalMeasuredDockHeightDp
import com.koto.companion.ui.mascot.CustomSkinManager
import com.koto.companion.ui.mascot.KotoMascotView
import com.koto.companion.ui.mascot.MascotSkinCatalog
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.viewmodel.KotoViewModel
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class PreviewAnimOption(
    val id: String,
    val label: String,
    val state: MascotState,
    val speaking: Boolean = false,
    val progress: Float? = null
)

private val PREVIEW_ANIMATIONS = listOf(
    PreviewAnimOption("idle", "Дыхание", MascotState.IDLE_BREATHING),
    PreviewAnimOption("walk", "Ходьба", MascotState.WALK),
    PreviewAnimOption("sleep", "Сон", MascotState.SLEEP),
    PreviewAnimOption("joy", "Радость", MascotState.JOY),
    PreviewAnimOption("speak", "Речь", MascotState.IDLE_BREATHING, speaking = true),
    PreviewAnimOption("work", "Работа", MascotState.EAR_WIGGLE, progress = 0.68f)
)

/**
 * Redesigned Liquid Glass Skins Gallery for Koto.
 * - Lazy 2-column grid with compact mini-cards & unique themed Canvas backgrounds per skin.
 * - Zero simultaneous idle animations in the grid for smooth 120 Hz performance.
 * - Fullscreen interactive preview with angle selector, animation demos, scale slider,
 *   favorites, custom PNG/WebP/ZIP import, random pick, and time-of-day auto-switching.
 */
@Composable
fun SkinsGalleryScreen(
    vm: KotoViewModel,
    onImportCustomSkin: () -> Unit,
    onBack: () -> Unit
) {
    val g = LocalKotoGlass.current
    val skinSettings by vm.mascotSkinSettings.collectAsState()
    val currentHour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val effectiveSkinId = remember(skinSettings, currentHour) {
        MascotSkinRules.resolveEffectiveSkinId(skinSettings, currentHour)
    }
    val allSkins = remember(skinSettings.customSkins) {
        MascotSkinCatalog.allSkins(skinSettings.customSkins)
    }
    val activeSpec = remember(effectiveSkinId, allSkins) {
        allSkins.firstOrNull { it.id == effectiveSkinId } ?: allSkins.first()
    }
    val rawActiveAccent = Color(activeSpec.accentArgb.toInt())
    val activeAccent = remember(rawActiveAccent, g.isDark) {
        if (g.isDark) rawActiveAccent else lerp(rawActiveAccent, Color(0xFF1E242D), 0.42f)
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SkinCategory.ALL) }
    var showOptionsRow by remember { mutableStateOf(false) }
    var previewSkin by remember { mutableStateOf<MascotSkinSpec?>(null) }

    val filteredSkins = remember(allSkins, searchQuery, selectedCategory, skinSettings.favoriteSkinIds) {
        val q = searchQuery.trim().lowercase()
        allSkins.filter { skin ->
            val matchesCat = when (selectedCategory) {
                SkinCategory.ALL -> true
                SkinCategory.FAVORITES -> skin.id in skinSettings.favoriteSkinIds
                SkinCategory.CUSTOM -> !skin.isBuiltIn
                else -> skin.category == selectedCategory
            }
            val matchesSearch = q.isEmpty() ||
                skin.name.lowercase().contains(q) ||
                skin.subtitle.lowercase().contains(q) ||
                skin.description.lowercase().contains(q)
            matchesCat && matchesSearch
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measuredDockDp = LocalMeasuredDockHeightDp.current
    val bottomPad = maxOf(
        measuredDockDp.dp,
        navBarBottom + (ChatInsetsMath.FLOATING_DOCK_HEIGHT_DP + ChatInsetsMath.FLOATING_DOCK_VERTICAL_MARGIN_DP * 2).dp
    ) + KotoSpacing.lg

    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = PaddingValues(
                start = KotoSpacing.md,
                end = KotoSpacing.md,
                top = KotoSpacing.sm,
                bottom = bottomPad
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassContainer(
                        material = LiquidGlassMaterial.CLEAR,
                        cornerRadius = 16.dp,
                        padding = PaddingValues(0.dp),
                        onClick = onBack,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Назад",
                                tint = g.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Скины",
                            style = MaterialTheme.typography.titleLarge,
                            color = g.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = if (skinSettings.autoByTimeOfDay) "Авто · ${activeSpec.name}" else "Активен · ${activeSpec.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    LiquidGlassContainer(
                        material = LiquidGlassMaterial.CLEAR,
                        cornerRadius = 16.dp,
                        padding = PaddingValues(0.dp),
                        onClick = { vm.pickRandomMascotSkin() },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Shuffle,
                                contentDescription = "Случайный скин",
                                tint = g.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    LiquidGlassContainer(
                        material = LiquidGlassMaterial.CLEAR,
                        cornerRadius = 16.dp,
                        padding = PaddingValues(0.dp),
                        onClick = { showOptionsRow = !showOptionsRow },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Tune,
                                contentDescription = "Опции скинов",
                                tint = if (showOptionsRow) activeAccent else g.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Search bar
            item(span = { GridItemSpan(maxLineSpan) }) {
                LiquidGlassContainer(
                    modifier = Modifier.fillMaxWidth(),
                    material = if (g.isAmoled) LiquidGlassMaterial.AMOLED else LiquidGlassMaterial.PRISM,
                    cornerRadius = 20.dp,
                    padding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    LiquidGlassTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Поиск по названию или стилю…",
                        singleLine = true,
                        maxLines = 1,
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                tint = g.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "Очистить",
                                        tint = g.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }

            // Category chips + quick Import button
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkinCategory.entries.forEach { cat ->
                        val isSelected = selectedCategory == cat
                        val count = when (cat) {
                            SkinCategory.ALL -> allSkins.size
                            SkinCategory.FAVORITES -> skinSettings.favoriteSkinIds.size
                            SkinCategory.CUSTOM -> skinSettings.customSkins.size
                            else -> allSkins.count { it.category == cat }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) rawActiveAccent.copy(alpha = if (g.isDark) 0.24f else 0.18f)
                                    else Color.White.copy(alpha = if (g.isDark) 0.08f else 0.36f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) activeAccent.copy(alpha = 0.72f) else g.glassBorder.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedCategory = cat }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (cat == SkinCategory.FAVORITES || cat == SkinCategory.CUSTOM) "${cat.label} $count" else cat.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) g.textPrimary else g.textSecondary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = if (g.isDark) 0.12f else 0.48f))
                            .border(1.dp, g.glassBorder, RoundedCornerShape(14.dp))
                            .clickable { onImportCustomSkin() }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(
                                Icons.Outlined.UploadFile,
                                contentDescription = null,
                                tint = g.textPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Свой скин",
                                style = MaterialTheme.typography.labelMedium,
                                color = g.textPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Expandable options card (auto-switch, animations toggle, import PNG/WebP/ZIP, reset Classic)
            if (showOptionsRow) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LiquidGlassContainer(
                        modifier = Modifier.fillMaxWidth(),
                        material = LiquidGlassMaterial.REGULAR,
                        cornerRadius = 22.dp,
                        padding = PaddingValues(KotoSpacing.md)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                SettingToggleRow(
                                    label = "Автосмена по времени суток",
                                    checked = skinSettings.autoByTimeOfDay,
                                    onCheckedChange = { vm.setSkinAutoByTime(it) }
                                )
                                Text(
                                    text = "Утром Snow, днём Business, вечером Cozy, ночью Dark",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textSecondary,
                                    maxLines = 2
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                SettingToggleRow(
                                    label = "Отключить анимации маскота",
                                    checked = skinSettings.animationsDisabled,
                                    onCheckedChange = { vm.setSkinAnimationsDisabled(it) }
                                )
                                Text(
                                    text = "Экономия заряда и статичный вид котика",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textSecondary,
                                    maxLines = 2
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SmallGlassActionButton(
                                    label = "Импорт PNG/ZIP",
                                    icon = Icons.Outlined.UploadFile,
                                    modifier = Modifier.weight(1f),
                                    onClick = onImportCustomSkin
                                )
                                SmallGlassActionButton(
                                    label = "Стандартный",
                                    icon = Icons.Outlined.Restore,
                                    modifier = Modifier.weight(1f),
                                    onClick = { vm.resetMascotSkinToClassic() }
                                )
                            }
                        }
                    }
                }
            }

            // Empty state when search/filter finds nothing
            if (filteredSkins.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LiquidGlassContainer(
                        modifier = Modifier.fillMaxWidth(),
                        material = LiquidGlassMaterial.CLEAR,
                        cornerRadius = 22.dp,
                        padding = PaddingValues(KotoSpacing.xl)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = g.textSecondary,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = when (selectedCategory) {
                                    SkinCategory.FAVORITES -> "Добавьте любимые скины сердечком"
                                    SkinCategory.CUSTOM -> "Импортируйте PNG, WebP или ZIP-пак со своим Koto"
                                    else -> "По вашему запросу ничего не найдено"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = g.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (selectedCategory == SkinCategory.CUSTOM) {
                                SmallGlassActionButton(
                                    label = "Выбрать файл",
                                    icon = Icons.Outlined.UploadFile,
                                    onClick = onImportCustomSkin
                                )
                            }
                        }
                    }
                }
            } else {
                // 2-column compact mini-cards (NO simultaneous idle animation in grid!)
                items(filteredSkins, key = { it.id }) { skin ->
                    val isActive = skin.id == effectiveSkinId
                    val isFav = skin.id in skinSettings.favoriteSkinIds
                    SkinMiniCard(
                        skin = skin,
                        isActive = isActive,
                        isFavorite = isFav,
                        onOpenPreview = { previewSkin = skin },
                        onApply = { vm.selectMascotSkin(skin.id) },
                        onToggleFavorite = { vm.toggleFavoriteSkin(skin.id) }
                    )
                }
            }

            // Compact footer hint + quick reset button
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${allSkins.size} скинов · работают офлайн",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textTertiary
                    )
                    if (effectiveSkinId != MascotSkinSettings.DEFAULT_SKIN_ID || skinSettings.autoByTimeOfDay) {
                        Text(
                            text = "Вернуть стандартный",
                            style = MaterialTheme.typography.labelSmall,
                            color = activeAccent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { vm.resetMascotSkinToClassic() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Fullscreen interactive preview overlay
        AnimatedVisibility(
            visible = previewSkin != null,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.96f),
            modifier = Modifier.fillMaxSize()
        ) {
            val activePreview = previewSkin
            if (activePreview != null) {
                SkinFullscreenPreview(
                    skin = activePreview,
                    isActive = activePreview.id == effectiveSkinId,
                    isFavorite = activePreview.id in skinSettings.favoriteSkinIds,
                    animationsDisabledGlobal = skinSettings.animationsDisabled,
                    previewScale = skinSettings.previewScale,
                    customSkins = skinSettings.customSkins,
                    onScaleChange = { vm.setSkinPreviewScale(it) },
                    onToggleFavorite = { vm.toggleFavoriteSkin(activePreview.id) },
                    onApply = {
                        vm.selectMascotSkin(activePreview.id)
                        previewSkin = null
                    },
                    onResetClassic = {
                        vm.resetMascotSkinToClassic()
                        previewSkin = null
                    },
                    onDeleteCustom = {
                        vm.deleteCustomSkin(activePreview.id)
                        previewSkin = null
                    },
                    onClose = { previewSkin = null }
                )
            }
        }
    }
}

@Composable
private fun SkinMiniCard(
    skin: MascotSkinSpec,
    isActive: Boolean,
    isFavorite: Boolean,
    onOpenPreview: () -> Unit,
    onApply: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val g = LocalKotoGlass.current
    val accent = Color(skin.accentArgb.toInt())
    val borderColor = if (isActive) accent.copy(alpha = 0.92f) else g.glassBorder.copy(alpha = 0.55f)
    val borderWidth = if (isActive) 1.7.dp else 1.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .border(borderWidth, borderColor, RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenPreview)
    ) {
        // Unique atmospheric background strictly per skin
        SkinAtmosphereBackdrop(
            skin = skin,
            modifier = Modifier.matchParentSize()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Preview stage (full-body cat, crisp & static for grid performance)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.02f)
            ) {
                StaticSkinThumbnail(
                    skin = skin,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )

                // Top-left active dot or multi-angle badge
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.28f))
                            .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Активен",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                } else if (skin.isMultiAngle) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.36f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${skin.supportedPoses.size} угл.",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFE7ECF2),
                            maxLines = 1
                        )
                    }
                }

                // Top-right favorite button
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.30f))
                        .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                        .clickable { onToggleFavorite() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "В избранное",
                        tint = if (isFavorite) Color(0xFFFF7A90) else Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Frosted bottom info bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.34f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = skin.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = skin.category.label,
                        fontSize = 10.5.sp,
                        color = Color(0xFFD2DBE6).copy(alpha = 0.86f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isActive) accent.copy(alpha = 0.30f)
                                else Color.White.copy(alpha = 0.16f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isActive) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(onClick = onApply)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (isActive) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Text(
                                text = if (isActive) "Выбран" else "Применить",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StaticSkinThumbnail(
    skin: MascotSkinSpec,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    if (!skin.isBuiltIn && skin.customDirName != null) {
        var bmp by remember(skin.id, skin.customDirName) { mutableStateOf<Bitmap?>(null) }
        DisposableEffect(skin.id, skin.customDirName) {
            val loaded = CustomSkinManager.loadPoseBitmap(context, skin.customDirName, MascotPose.FRONT, maxDimPx = 256)
            bmp = loaded
            onDispose {
                if (loaded != null && !loaded.isRecycled) loaded.recycle()
                if (bmp === loaded) bmp = null
            }
        }
        val activeBmp = bmp
        if (activeBmp != null && !activeBmp.isRecycled) {
            Image(
                bitmap = activeBmp.asImageBitmap(),
                contentDescription = skin.name,
                contentScale = ContentScale.Fit,
                modifier = modifier
            )
            return
        }
    }
    val resId = remember(skin.id) { MascotSkinCatalog.resolvePreviewDrawable(skin.id) }
    Image(
        painter = painterResource(id = resId),
        contentDescription = skin.name,
        contentScale = ContentScale.Fit,
        modifier = modifier
    )
}

@Composable
private fun SkinFullscreenPreview(
    skin: MascotSkinSpec,
    isActive: Boolean,
    isFavorite: Boolean,
    animationsDisabledGlobal: Boolean,
    previewScale: Float,
    customSkins: List<com.koto.companion.domain.model.CustomSkinRecord>,
    onScaleChange: (Float) -> Unit,
    onToggleFavorite: () -> Unit,
    onApply: () -> Unit,
    onResetClassic: () -> Unit,
    onDeleteCustom: () -> Unit,
    onClose: () -> Unit
) {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val accent = Color(skin.accentArgb.toInt())

    var selectedAnim by remember(skin.id) { mutableStateOf(PREVIEW_ANIMATIONS.first()) }
    var selectedPose by remember(skin.id) { mutableStateOf<MascotPose?>(null) }

    val angleChoices: List<Pair<String, MascotPose?>> = remember(skin) {
        if (skin.isMultiAngle) {
            listOf("Авто" to null) + skin.supportedPoses.map { poseLabel(it) to it }
        } else {
            listOf(
                "Анфас" to MascotPose.FRONT,
                "Зеркало" to MascotPose.THREE_QUARTER_LEFT
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Dedicated full-bleed themed atmosphere behind the glass sheets
        SkinAtmosphereBackdrop(
            skin = skin,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.24f))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = KotoSpacing.md,
                    end = KotoSpacing.md,
                    top = KotoSpacing.sm,
                    bottom = navBarBottom + KotoSpacing.lg
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Закрыть", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = skin.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = skin.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFDDE4EE).copy(alpha = 0.84f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .clickable(onClick = onToggleFavorite),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Избранное",
                        tint = if (isFavorite) Color(0xFFFF7A90) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (!skin.isBuiltIn) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0x38EF4444))
                            .border(1.dp, Color(0x66FCA5A5), CircleShape)
                            .clickable(onClick = onDeleteCustom),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Удалить скин",
                            tint = Color(0xFFFECACA),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Large interactive mascot showcase stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.2.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(30.dp)),
                contentAlignment = Alignment.Center
            ) {
                KotoMascotView(
                    state = selectedAnim.state,
                    skinId = skin.id,
                    customSkins = customSkins,
                    forcedPose = selectedPose,
                    animationsEnabled = !animationsDisabledGlobal,
                    isSpeaking = selectedAnim.speaking,
                    agentProgress = selectedAnim.progress,
                    glowTint = Color(skin.glowArgb.toInt()),
                    size = (232f * previewScale.coerceIn(0.72f, 1.24f)).dp,
                    onTap = {
                        selectedAnim = PREVIEW_ANIMATIONS.first { it.id == "joy" }
                    }
                )
            }

            // Description + Angle & Animation controls inside Liquid Glass panel
            LiquidGlassContainer(
                modifier = Modifier.fillMaxWidth(),
                material = LiquidGlassMaterial.PRISM,
                cornerRadius = 26.dp,
                padding = PaddingValues(KotoSpacing.md)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = skin.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFEAF0F7)
                    )

                    // Angles selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (skin.isMultiAngle) "Ракурсы" else "Вид",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            angleChoices.forEach { (label, pose) ->
                                val picked = selectedPose == pose
                                PreviewChoiceChip(
                                    label = label,
                                    selected = picked,
                                    accent = accent,
                                    onClick = { selectedPose = pose }
                                )
                            }
                        }
                    }

                    // Animation demo switcher
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Предпросмотр анимаций",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PREVIEW_ANIMATIONS.forEach { option ->
                                PreviewChoiceChip(
                                    label = option.label,
                                    selected = selectedAnim.id == option.id,
                                    accent = accent,
                                    onClick = {
                                        selectedAnim = option
                                        if (option.id == "walk" && skin.isMultiAngle) selectedPose = null
                                    }
                                )
                            }
                        }
                    }

                    // Scale adjustment slider
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Размер предпросмотра",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                            Text(
                                text = "${(previewScale * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                        LiquidGlassSlider(
                            value = previewScale,
                            onValueChange = onScaleChange,
                            valueRange = MascotSkinSettings.MIN_PREVIEW_SCALE..MascotSkinSettings.MAX_PREVIEW_SCALE
                        )
                    }
                }
            }

            // Bottom action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(accent.copy(alpha = if (isActive) 0.28f else 0.86f))
                        .border(1.dp, accent.copy(alpha = 0.95f), RoundedCornerShape(18.dp))
                        .clickable(onClick = onApply)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isActive) "Скин уже активен" else "Применить скин",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isActive) Color.White else Color(0xFF0E1319),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                if (skin.id != MascotSkinSettings.DEFAULT_SKIN_ID) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
                            .clickable(onClick = onResetClassic)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Стандартный",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewChoiceChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.20f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun SmallGlassActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val g = LocalKotoGlass.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (g.isDark) 0.12f else 0.42f))
            .border(1.dp, g.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = g.textPrimary, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = g.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Distinct procedural optical atmosphere rendered behind each skin card and fullscreen preview.
 */
@Composable
private fun SkinAtmosphereBackdrop(
    skin: MascotSkinSpec,
    modifier: Modifier = Modifier
) {
    val topColor = Color(skin.bgTopArgb.toInt())
    val bottomColor = Color(skin.bgBottomArgb.toInt())
    val glowColor = Color(skin.glowArgb.toInt())
    val accent = Color(skin.accentArgb.toInt())

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(topColor, bottomColor)
            )
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor, Color.Transparent),
                center = Offset(w * 0.5f, h * 0.36f),
                radius = w * 0.72f
            )
        )

        when (skin.atmosphere) {
            SkinAtmosphere.SILVER_MINIMAL -> {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent),
                        start = Offset(0f, h * 0.1f),
                        end = Offset(w, h * 0.65f)
                    ),
                    start = Offset(0f, h * 0.1f),
                    end = Offset(w, h * 0.65f),
                    strokeWidth = w * 0.22f
                )
            }
            SkinAtmosphere.GRAPHITE_EXEC -> {
                val step = (w / 7f).coerceAtLeast(18f)
                var x = -h
                while (x < w + h) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.045f),
                        start = Offset(x, 0f),
                        end = Offset(x + h * 0.5f, h),
                        strokeWidth = 2f
                    )
                    x += step
                }
                drawLine(
                    color = accent.copy(alpha = 0.24f),
                    start = Offset(0f, h * 0.06f),
                    end = Offset(w * 0.48f, h * 0.06f),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )
            }
            SkinAtmosphere.DARK_CODE -> {
                val rows = 8
                for (i in 0..rows) {
                    val y = h * (0.08f + i * 0.11f)
                    val len = w * (0.18f + ((i * 37) % 50) / 100f)
                    val startX = w * (((i * 19) % 35) / 100f)
                    drawLine(
                        color = accent.copy(alpha = if (i % 2 == 0) 0.14f else 0.07f),
                        start = Offset(startX, y),
                        end = Offset((startX + len).coerceAtMost(w * 0.94f), y),
                        strokeWidth = 2.2f,
                        cap = StrokeCap.Round
                    )
                }
            }
            SkinAtmosphere.VELVET_SILVER -> {
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = w * 0.38f,
                    center = Offset(w * 0.5f, h * 0.35f),
                    style = Stroke(width = 1.5f)
                )
                val pts = listOf(Offset(0.18f, 0.22f), Offset(0.82f, 0.18f), Offset(0.24f, 0.72f), Offset(0.84f, 0.62f))
                pts.forEach { p ->
                    drawCircle(Color.White.copy(alpha = 0.32f), radius = 2.6f, center = Offset(w * p.x, h * p.y))
                }
            }
            SkinAtmosphere.CYBER_NEON -> {
                val horizon = h * 0.66f
                drawLine(accent.copy(alpha = 0.32f), Offset(0f, horizon), Offset(w, horizon), strokeWidth = 1.8f)
                for (i in -3..3) {
                    drawLine(
                        accent.copy(alpha = 0.16f),
                        Offset(w * 0.5f + i * w * 0.12f, horizon),
                        Offset(w * 0.5f + i * w * 0.38f, h),
                        strokeWidth = 1.4f
                    )
                }
                drawArc(
                    color = accent.copy(alpha = 0.34f),
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(w * 0.12f, h * 0.06f),
                    size = Size(w * 0.76f, w * 0.76f),
                    style = Stroke(width = 2.4f, cap = StrokeCap.Round)
                )
            }
            SkinAtmosphere.ICY_SNOW -> {
                val flakes = listOf(
                    Triple(0.16f, 0.18f, 8f),
                    Triple(0.82f, 0.20f, 10f),
                    Triple(0.24f, 0.56f, 7f),
                    Triple(0.76f, 0.60f, 6f),
                    Triple(0.52f, 0.12f, 5f)
                )
                flakes.forEach { (fx, fy, r) ->
                    val cx = w * fx
                    val cy = h * fy
                    for (k in 0..2) {
                        val ang = (k * 60.0) * PI / 180.0
                        val dx = (cos(ang) * r).toFloat()
                        val dy = (sin(ang) * r).toFloat()
                        drawLine(
                            Color.White.copy(alpha = 0.42f),
                            Offset(cx - dx, cy - dy),
                            Offset(cx + dx, cy + dy),
                            strokeWidth = 1.4f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
            SkinAtmosphere.OBSIDIAN_SHIMMER -> {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, accent.copy(alpha = 0.18f), Color.Transparent),
                        start = Offset(w * 0.1f, h * 0.9f),
                        end = Offset(w * 0.9f, h * 0.08f)
                    ),
                    start = Offset(w * 0.1f, h * 0.9f),
                    end = Offset(w * 0.9f, h * 0.08f),
                    strokeWidth = 3f
                )
                drawCircle(
                    color = accent.copy(alpha = 0.14f),
                    radius = w * 0.28f,
                    center = Offset(w * 0.5f, h * 0.38f),
                    style = Stroke(width = 1.2f)
                )
            }
            SkinAtmosphere.WARM_COZY -> {
                val orbs = listOf(
                    Triple(0.22f, 0.24f, 0.18f),
                    Triple(0.78f, 0.28f, 0.16f),
                    Triple(0.46f, 0.70f, 0.22f)
                )
                orbs.forEach { (ox, oy, rr) ->
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(w * ox, h * oy),
                            radius = w * rr
                        ),
                        radius = w * rr,
                        center = Offset(w * ox, h * oy)
                    )
                }
            }
            SkinAtmosphere.ROYAL_GOLD -> {
                val sparkles = listOf(Offset(0.18f, 0.16f), Offset(0.84f, 0.22f), Offset(0.22f, 0.62f), Offset(0.78f, 0.58f), Offset(0.50f, 0.10f))
                sparkles.forEach { sp ->
                    drawCircle(accent.copy(alpha = 0.42f), radius = 3.2f, center = Offset(w * sp.x, h * sp.y))
                }
                drawArc(
                    color = accent.copy(alpha = 0.28f),
                    startAngle = 210f,
                    sweepAngle = 120f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.06f),
                    size = Size(w * 0.72f, w * 0.52f),
                    style = Stroke(width = 2.0f, cap = StrokeCap.Round)
                )
            }
            SkinAtmosphere.VINTAGE_DETECTIVE -> {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.36f)),
                        center = Offset(w * 0.5f, h * 0.44f),
                        radius = w * 0.75f
                    )
                )
                drawLine(
                    color = accent.copy(alpha = 0.18f),
                    start = Offset(w * 0.08f, h * 0.18f),
                    end = Offset(w * 0.92f, h * 0.18f),
                    strokeWidth = 1.4f
                )
            }
            SkinAtmosphere.CUSTOM_GLASS -> {
                drawCircle(
                    color = accent.copy(alpha = 0.18f),
                    radius = w * 0.36f,
                    center = Offset(w * 0.5f, h * 0.40f),
                    style = Stroke(width = 1.5f)
                )
            }
        }

        // Subtle crisp glass rim highlight along top edge
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.26f), Color.Transparent)
            ),
            start = Offset(w * 0.1f, 1.5f),
            end = Offset(w * 0.9f, 1.5f),
            strokeWidth = 2f
        )
    }
}

private fun poseLabel(pose: MascotPose): String = when (pose) {
    MascotPose.FRONT -> "Анфас"
    MascotPose.THREE_QUARTER_RIGHT -> "3/4 прав"
    MascotPose.THREE_QUARTER_LEFT -> "3/4 лев"
    MascotPose.SIDE_RIGHT -> "Сбоку прав"
    MascotPose.SIDE_LEFT -> "Сбоку лев"
    MascotPose.BACK -> "Спина"
    MascotPose.BACK_THREE_QUARTER -> "Сзади 3/4"
}
