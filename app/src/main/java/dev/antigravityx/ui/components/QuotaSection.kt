package dev.antigravityx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import java.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.isActive

@Composable
internal fun QuotaSection(
    quotaBuckets: ImmutableList<QuotaBucket>,
    isQuotaLoading: Boolean,
    onRefreshQuota: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion

    val groupedBuckets = remember(quotaBuckets) {
        val gemini = quotaBuckets.filter { it.group.contains("gemini", ignoreCase = true) }
        val claude = quotaBuckets.filter {
            it.group.contains("claude", ignoreCase = true) ||
                it.group.contains("gpt", ignoreCase = true)
        }
        val others = quotaBuckets.filter { bucket ->
            bucket !in gemini && bucket !in claude
        }
        buildList {
            if (gemini.isNotEmpty()) add(Triple("Gemini", "gemini", gemini))
            if (claude.isNotEmpty()) add(Triple("Claude / GPT", "claude", claude))
            if (others.isNotEmpty()) add(Triple("Other Models", "other", others))
        }
    }

    val minRemaining = remember(quotaBuckets) {
        quotaBuckets.minOfOrNull { it.remainingPercent }
    }
    val (statusLabel, statusColor, statusBg) = when {
        minRemaining == null -> Triple(
            if (isQuotaLoading) "Syncing" else "Idle",
            colors.textMuted,
            colors.surfaceGlass,
        )
        minRemaining >= 50 -> Triple(
            "Healthy",
            colors.success,
            colors.successSurface,
        )
        minRemaining >= 25 -> Triple(
            "Moderate",
            colors.accentPrismBlue,
            colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
        )
        minRemaining >= 10 -> Triple(
            "Low",
            colors.warning,
            colors.warningSurface,
        )
        else -> Triple(
            "Critical",
            colors.error,
            colors.errorSurface,
        )
    }

    val refreshSpinState = remember { mutableFloatStateOf(0f) }
    val shouldSpinRefresh = isQuotaLoading && !reducedMotion

    LaunchedEffect(shouldSpinRefresh) {
        if (!shouldSpinRefresh) {
            refreshSpinState.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    refreshSpinState.floatValue = (refreshSpinState.floatValue + dt * 400f) % 360f
                }
                lastNanos = frameNanos
            }
        }
    }

    val refreshInteraction = remember { MutableInteractionSource() }
    val refreshPressed by refreshInteraction.collectIsPressedAsState()
    val refreshScale = rememberPressScaleState(
        pressed = refreshPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.88f,
    )
    val familyCardShape = remember { RoundedCornerShape(16.dp) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = "Usage Quota",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)))
                        .background(statusBg)
                        .border(
                            width = 1.dp,
                            color = statusColor.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = statusLabel,
                        style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                        maxLines = 1,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .graphicsLayer {
                        scaleX = refreshScale.value
                        scaleY = refreshScale.value
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = refreshInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onRefreshQuota,
                    )
                    .semantics { contentDescription = "Refresh model quota" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceGlass)
                        .border(width = 1.dp, color = colors.borderHairline, shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = if (isQuotaLoading) colors.accentPrismBlue else colors.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                rotationZ = refreshSpinState.floatValue
                            },
                    )
                }
            }
        }

        if (groupedBuckets.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(familyCardShape)
                    .background(colors.surfaceGlass.copy(alpha = 0.72f))
                    .border(1.dp, colors.borderSubtle, familyCardShape)
                    .clickable(
                        role = Role.Button,
                        onClick = onRefreshQuota,
                    )
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = if (isQuotaLoading) {
                        "Loading live agy quota..."
                    } else {
                        "Tap refresh to load live agy quota"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                groupedBuckets.forEach { (familyLabel, glyphKey, buckets) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(familyCardShape)
                            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
                            .border(width = 1.dp, color = colors.borderSubtle, shape = familyCardShape)
                            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ModelFamilyGlyph(
                                family = glyphKey,
                                modelId = glyphKey,
                                isSelected = true,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = familyLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                        buckets.forEach { bucket ->
                            QuotaBucketRow(
                                bucket = bucket,
                                showGroupPrefix = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuotaBucketRow(
    bucket: QuotaBucket,
    showGroupPrefix: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val clampedPct = bucket.remainingPercent.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedPct / 100f,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_quota_bar_progress",
    )

    val barColor = when {
        clampedPct >= 50 -> colors.accentPrismBlue
        clampedPct >= 25 -> if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        clampedPct >= 10 -> colors.warning
        else -> colors.error
    }
    val baseWindowTitle = when {
        bucket.windowKey.equals("5h", ignoreCase = true) ||
            bucket.windowLabel.contains("five hour", ignoreCase = true) -> "5h window"
        bucket.windowKey.equals("weekly", ignoreCase = true) ||
            bucket.windowLabel.contains("weekly", ignoreCase = true) -> "Weekly"
        else -> bucket.windowLabel
    }
    val title = if (showGroupPrefix) {
        val shortGroup = when {
            bucket.group.contains("gemini", ignoreCase = true) -> "Gemini"
            bucket.group.contains("claude", ignoreCase = true) -> "Claude/GPT"
            else -> bucket.group
        }
        "$shortGroup $baseWindowTitle"
    } else {
        baseWindowTitle
    }
    val countdown = remember(bucket.resetAt, clampedPct) {
        formatResetCountdown(bucket.resetAt, clampedPct)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "$clampedPct%",
                    style = AgxTextStyles.codeInline.copy(
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)))
                        .background(colors.surfaceSubtle)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = countdown,
                        style = AgxTextStyles.codeInline.copy(
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.textMuted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        val trackRadius = AgxRadius.pill.coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(trackRadius))
                .background(colors.surfaceSubtle),
        ) {
            if (animatedProgress > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(trackRadius))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    barColor.copy(alpha = 0.72f),
                                    barColor,
                                ),
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
internal fun PopoverActionPill(
    label: String,
    isActive: Boolean,
    accentTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showStatusDot: Boolean = false,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    val bgColor by animateColorAsState(
        targetValue = if (isActive) {
            accentTint.copy(alpha = if (colors.isDark) 0.22f else 0.13f)
        } else {
            colors.surfaceGlass
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_popover_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) accentTint.copy(alpha = 0.50f) else colors.borderHairline,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_popover_pill_border",
    )

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(pillShape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = pillShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        if (showStatusDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isActive) accentTint else colors.textMuted),
            )
        }
        Text(
            text = label,
            style = AgxTextStyles.badge.copy(
                fontFamily = if (label.startsWith("/")) FontFamily.Monospace else FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (isActive || label.startsWith("/")) accentTint else colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun TelemetryMiniBadge(
    label: String,
    value: String,
    dotColor: Color,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .clip(shape)
            .background(colors.surfaceGlass)
            .border(width = 1.dp, color = colors.borderSubtle, shape = shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = "$label $value",
            style = AgxTextStyles.badge.copy(fontSize = 10.5.sp),
            color = colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

internal fun formatResetCountdown(
    resetAt: String,
    remainingPercent: Int,
): String {
    if (remainingPercent >= 100 || resetAt.isBlank() || resetAt.startsWith("1970-01-01")) {
        return "Full"
    }
    val targetMillis = runCatching { Instant.parse(resetAt).toEpochMilli() }.getOrNull()
        ?: return "--"
    val diffMillis = targetMillis - System.currentTimeMillis()
    if (diffMillis <= 0L) return "Ready"
    val totalMinutes = (diffMillis / 60_000L).coerceAtLeast(1L)
    val days = totalMinutes / (24L * 60L)
    val hours = (totalMinutes % (24L * 60L)) / 60L
    val mins = totalMinutes % 60L
    return when {
        days > 0L -> "${days}d ${hours}h"
        hours > 0L -> "${hours}h ${mins}m"
        else -> "${mins}m"
    }
}
