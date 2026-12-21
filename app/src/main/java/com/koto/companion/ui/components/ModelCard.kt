package com.koto.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.koto.companion.ui.theme.KotoSpacing
import com.koto.companion.ui.theme.LocalKotoGlass
import java.util.Locale

data class ModelCardData(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String = "",
    val brandKey: ModelBrandIconResolver.BrandKey,
    val paramsLabel: String? = null,
    val quantizationLabel: String? = null,
    val fileSizeLabel: String? = null,
    val ramEstimateLabel: String? = null,
    val measuredTokPerSec: Double = 0.0,
    val supportsVision: Boolean = false,
    val supportsTools: Boolean = false,
    val statusBadge: String? = null,
    val statusIsError: Boolean = false,
    val statusIsActive: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadDetail: String? = null,
    val isFavorite: Boolean = false,
    val isHighlighted: Boolean = false
)

/**
 * Unified Koto Liquid Glass ModelCard used across BOTH local GGUF models
 * and cloud AI provider/model catalogs. Zero fabricated performance numbers —
 * tok/s is rendered strictly when measured (> 0.0).
 */
@Composable
fun ModelCard(
    data: ModelCardData,
    modifier: Modifier = Modifier,
    onToggleFavorite: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    val g = LocalKotoGlass.current

    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        strong = data.isHighlighted || data.statusIsActive,
        padding = PaddingValues(KotoSpacing.lg),
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModelBrandGlassContainer(
                    brandKey = data.brandKey,
                    contentDescription = data.title,
                    size = 46.dp,
                    active = data.statusIsActive
                )
                Spacer(Modifier.width(KotoSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = data.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (data.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = data.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (onToggleFavorite != null) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (data.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Избранное",
                            tint = if (data.isFavorite) g.textPrimary else g.textTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (data.description.isNotBlank()) {
                Spacer(Modifier.height(KotoSpacing.sm))
                Text(
                    text = data.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Compact factual metadata line (never fabricated!)
            val chips = buildList {
                if (!data.paramsLabel.isNullOrBlank()) add(data.paramsLabel)
                if (!data.quantizationLabel.isNullOrBlank()) add(data.quantizationLabel)
                if (!data.fileSizeLabel.isNullOrBlank()) add(data.fileSizeLabel)
                if (!data.ramEstimateLabel.isNullOrBlank()) add(data.ramEstimateLabel)
                if (data.measuredTokPerSec > 0.0) {
                    add(String.format(Locale.US, "%.1f tok/s", data.measuredTokPerSec))
                }
            }
            if (chips.isNotEmpty() || data.supportsVision || data.supportsTools || !data.statusBadge.isNullOrBlank()) {
                Spacer(Modifier.height(KotoSpacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(KotoSpacing.xs + 2.dp)
                ) {
                    if (!data.statusBadge.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        data.statusIsError -> g.dangerSoft
                                        data.statusIsActive -> g.buttonPrimaryBg.copy(alpha = 0.14f)
                                        else -> g.buttonSubtleBg
                                    }
                                )
                                .border(
                                    0.7.dp,
                                    if (data.statusIsError) g.danger.copy(alpha = 0.3f) else g.glassBorder,
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = KotoSpacing.sm, vertical = 3.dp)
                        ) {
                            Text(
                                text = data.statusBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (data.statusIsError) g.danger else g.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (chips.isNotEmpty()) {
                        Text(
                            text = chips.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textTertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (data.supportsVision) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = "Поддержка изображений",
                            tint = g.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (data.supportsTools) {
                        Icon(
                            imageVector = Icons.Outlined.Build,
                            contentDescription = "Поддержка инструментов",
                            tint = g.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            if (data.downloadProgress != null) {
                Spacer(Modifier.height(KotoSpacing.sm))
                LinearProgressIndicator(
                    progress = { data.downloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = g.textPrimary,
                    trackColor = g.buttonSubtleBg
                )
                if (!data.downloadDetail.isNullOrBlank()) {
                    Spacer(Modifier.height(KotoSpacing.xs))
                    Text(
                        text = data.downloadDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (actions != null) {
                Spacer(Modifier.height(KotoSpacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KotoSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
}
