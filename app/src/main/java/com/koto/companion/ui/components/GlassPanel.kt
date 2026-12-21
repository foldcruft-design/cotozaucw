package com.koto.companion.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.domain.model.PendingConfirmation
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import com.koto.companion.ui.theme.LocalLiquidGlassSettings

/**
 * Ambient monochrome optical backdrop for Koto Liquid Glass.
 * Subtle silver/graphite light orbs provide realistic optical depth beneath translucent surfaces
 * without any purple or muddy-green tones.
 */
@Composable
fun KotoBackdrop(content: @Composable () -> Unit) {
    val g = LocalKotoGlass.current
    val cfg = LocalLiquidGlassSettings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(g.bgTop, g.bgBottom)))
    ) {
        if (!cfg.batterySaverEffects && !g.isAmoled) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(g.ambientOrbPrimary, Color.Transparent),
                        center = Offset(w * 0.16f, h * 0.12f),
                        radius = w * 0.65f
                    ),
                    radius = w * 0.65f,
                    center = Offset(w * 0.16f, h * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(g.ambientOrbSecondary, Color.Transparent),
                        center = Offset(w * 0.88f, h * 0.68f),
                        radius = w * 0.58f
                    ),
                    radius = w * 0.58f,
                    center = Offset(w * 0.88f, h * 0.68f)
                )
            }
        }
        content()
    }
}

@Composable
fun KotoGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    strong: Boolean = false,
    padding: PaddingValues = PaddingValues(KotoSpacing.lg),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    LiquidGlassSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        strong = strong,
        padding = padding,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun KotoPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    LiquidGlassButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        primary = true,
        enabled = enabled
    )
}

@Composable
fun KotoSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    active: Boolean = false
) {
    LiquidGlassButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        primary = false,
        active = active
    )
}

@Composable
fun KotoSegmentedBar(
    items: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(g.buttonSubtleBg)
            .border(0.8.dp, g.glassBorder, RoundedCornerShape(16.dp))
            .padding(KotoSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(KotoSpacing.xs)
    ) {
        items.forEach { (id, label) ->
            val selected = id == selectedId
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) g.glassSurfaceStrong else Color.Transparent)
                    .then(
                        if (selected) Modifier.border(0.8.dp, g.glassHighlight, RoundedCornerShape(12.dp))
                        else Modifier
                    )
                    .clickable(onClick = { onSelect(id) })
                    .padding(horizontal = KotoSpacing.xs + 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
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

@Composable
fun KotoExpandableSection(
    title: String,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val g = LocalKotoGlass.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    KotoGlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = KotoSpacing.lg, vertical = KotoSpacing.md + 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = g.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = g.textSecondary
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(
                modifier = Modifier.padding(
                    start = KotoSpacing.lg,
                    end = KotoSpacing.lg,
                    bottom = KotoSpacing.lg
                ),
                verticalArrangement = Arrangement.spacedBy(KotoSpacing.sm + 2.dp),
                content = content
            )
        }
    }
}

@Composable
fun KotoStatusIndicator(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val g = LocalKotoGlass.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (active) g.textPrimary else g.textTertiary.copy(alpha = 0.6f))
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) g.textSecondary else g.textTertiary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

data class DockDestination(val label: String, val icon: ImageVector)

@Composable
fun KotoFloatingDock(
    destinations: List<DockDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    LiquidGlassNavigation(
        destinations = destinations,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        visible = visible,
        modifier = modifier
    )
}

@Composable
fun ConfirmationSheetDialog(
    pending: PendingConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val g = LocalKotoGlass.current
    LiquidGlassDialog(
        onDismissRequest = onDismiss,
        title = pending.title,
        buttons = {
            LiquidGlassButton(text = "Отмена", onClick = onDismiss)
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(g.danger)
                    .clickable(onClick = onConfirm)
                    .padding(horizontal = KotoSpacing.lg, vertical = KotoSpacing.sm + 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Подтвердить",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    ) {
        Text(pending.kind.label, style = MaterialTheme.typography.labelMedium, color = g.textSecondary)
        Text(pending.description, style = MaterialTheme.typography.bodyMedium, color = g.textPrimary)
    }
}

@Composable
fun ExportJsonDialog(
    jsonText: String,
    onDismiss: () -> Unit,
    onShare: (String) -> Unit
) {
    val g = LocalKotoGlass.current
    LiquidGlassDialog(
        onDismissRequest = onDismiss,
        title = "Экспорт памяти Koto",
        buttons = {
            LiquidGlassButton(text = "Закрыть", onClick = onDismiss)
            LiquidGlassButton(text = "Поделиться", primary = true, onClick = { onShare(jsonText) })
        }
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(jsonText, style = MaterialTheme.typography.bodySmall, color = g.textSecondary)
        }
    }
}
