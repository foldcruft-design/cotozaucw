package com.koto.companion.ui.components

import androidx.compose.foundation.background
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
import com.koto.companion.ui.glass.KotoCalmCard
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

    KotoCalmCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        highlighted = data.isHighlighted || data.statusIsActive,
        padding = PaddingValues(horizontal = KotoSpacing.md + 2.dp, vertical = KotoSpacing.md),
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
                    size = 40.dp,
                    active = false
                )
                Spacer(Modifier.width(KotoSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = data.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = g.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (data.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(1.dp))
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
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (data.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Избранное",
                            tint = if (data.isFavorite) g.textPrimary else g.textTertiary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            if (data.description.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = data.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary,
                    maxLines = 2,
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
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    when {
                                        data.statusIsError -> g.dangerSoft
                                        data.statusIsActive -> g.buttonPrimaryBg.copy(alpha = 0.12f)
                                        else -> g.buttonSubtleBg
                                    }
                                )
                                .padding(horizontal = KotoSpacing.sm, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        when {
                                            data.statusIsError -> g.danger
                                            data.statusIsActive -> g.textPrimary
                                            else -> g.textTertiary
                                        }
                                    )
                            )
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
