package dev.antigravityx.ui.screens.swarm

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmMember
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

@Composable
internal fun SwarmGraphTab(
    swarm: SwarmSnapshot,
    summary: SwarmSummary,
    onSelectMemberPosts: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    val totalMsgs = swarm.messages.size
    val lastIdx = (totalMsgs - 1).coerceAtLeast(0)

    var followLive by rememberSaveable(swarm.swarmId) { mutableStateOf(true) }
    var cursorIndex by rememberSaveable(swarm.swarmId) { mutableIntStateOf(lastIdx) }
    var isPlaying by rememberSaveable { mutableStateOf(false) }
    var graphMode by rememberSaveable { mutableStateOf("hive") }
    var evenPacing by rememberSaveable { mutableStateOf(true) }
    var speedIdx by rememberSaveable { mutableIntStateOf(1) }
    var selectedCluster by remember { mutableStateOf<String?>(null) }

    val speeds = remember { listOf(0.5f, 1f, 2f, 4f) }
    val speed = speeds[speedIdx.coerceIn(0, speeds.lastIndex)]

    LaunchedEffect(totalMsgs, followLive) {
        if (followLive) {
            cursorIndex = lastIdx
        } else if (cursorIndex > lastIdx) {
            cursorIndex = lastIdx
        }
    }

    LaunchedEffect(isPlaying, cursorIndex, totalMsgs, evenPacing, speed, reducedMotion) {
        if (!isPlaying || totalMsgs <= 1) return@LaunchedEffect
        if (cursorIndex >= lastIdx) {
            isPlaying = false
            followLive = true
            return@LaunchedEffect
        }
        val stepMs = if (evenPacing) {
            (900L / speed).toLong().coerceIn(180L, 2200L)
        } else {
            val curTs = parseTimestampMsFallback(swarm.messages[cursorIndex])
            val nextTs = parseTimestampMsFallback(swarm.messages[cursorIndex + 1])
            val rawDelta = if (curTs > 0L && nextTs > curTs) nextTs - curTs else 1200L
            ((rawDelta.coerceIn(400L, 4000L)) / speed).toLong().coerceIn(220L, 2500L)
        }
        delay(stepMs)
        cursorIndex = (cursorIndex + 1).coerceAtMost(lastIdx)
        if (cursorIndex == lastIdx) {
            isPlaying = false
            followLive = true
        }
    }

    val effectiveCursor = if (followLive) lastIdx else cursorIndex.coerceIn(0, lastIdx)
    val frame = remember(swarm, effectiveCursor) {
        computeGraphFrame(swarm, effectiveCursor)
    }
    val cardShape = RoundedCornerShape(AgxRadius.md)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.68f else 0.90f))
                .border(1.dp, colors.borderHairline, cardShape)
                .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GraphIconButton(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = "First post",
                    enabled = totalMsgs > 0 && effectiveCursor > 0,
                    onClick = {
                        isPlaying = false
                        followLive = false
                        cursorIndex = 0
                    },
                )
                GraphIconButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous post",
                    enabled = totalMsgs > 0 && effectiveCursor > 0,
                    onClick = {
                        isPlaying = false
                        followLive = false
                        cursorIndex = (effectiveCursor - 1).coerceAtLeast(0)
                    },
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (totalMsgs > 1) accent else colors.surfaceSubtle,
                        )
                        .clickable(
                            enabled = totalMsgs > 1,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (effectiveCursor >= lastIdx && !isPlaying) {
                                    followLive = false
                                    cursorIndex = 0
                                } else {
                                    followLive = false
                                }
                                isPlaying = !isPlaying
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause replay" else "Play replay",
                        tint = if (totalMsgs > 1) colors.textOnAccent else colors.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                GraphIconButton(
                    icon = Icons.Rounded.ChevronRight,
                    contentDescription = "Next post",
                    enabled = totalMsgs > 0 && effectiveCursor < lastIdx,
                    onClick = {
                        isPlaying = false
                        val next = (effectiveCursor + 1).coerceAtMost(lastIdx)
                        cursorIndex = next
                        followLive = next == lastIdx
                    },
                )

                Slider(
                    value = if (lastIdx > 0) effectiveCursor.toFloat() else 1f,
                    onValueChange = { value ->
                        if (lastIdx > 0) {
                            isPlaying = false
                            val next = value.roundToInt().coerceIn(0, lastIdx)
                            cursorIndex = next
                            followLive = next == lastIdx
                        }
                    },
                    valueRange = 0f..lastIdx.coerceAtLeast(1).toFloat(),
                    enabled = lastIdx > 0,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = colors.surfaceSubtle,
                    ),
                    modifier = Modifier.weight(1f),
                )

                OpticalPill(
                    containerColor = if (followLive && swarm.workingCount > 0) {
                        colors.successSurface
                    } else if (followLive) {
                        accent.copy(alpha = 0.16f)
                    } else {
                        colors.surfaceSubtle
                    },
                    borderColor = if (followLive && swarm.workingCount > 0) {
                        colors.success.copy(alpha = 0.45f)
                    } else {
                        colors.borderHairline
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isPlaying = false
                        followLive = true
                        cursorIndex = lastIdx
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OndaOrbitalPulse(
                            isActive = followLive && swarm.workingCount > 0,
                            color = if (followLive) colors.success else colors.textMuted,
                            modifier = Modifier.size(8.dp),
                        )
                        Text(
                            text = "Live",
                            style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = if (followLive) colors.textPrimary else colors.textMuted,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val statsLine = when {
                    totalMsgs == 0 -> "No board events recorded yet"
                    followLive && summary.durationLabel.isNotEmpty() ->
                        "${swarm.effectiveTotalMessages} posts over ${summary.durationLabel}"
                    followLive -> "${swarm.effectiveTotalMessages} posts"
                    frame.currentMessage != null -> {
                        val t = formatShortBoardTime(frame.currentMessage.time)
                        if (t.isNotEmpty()) {
                            "Post #${frame.currentMessage.seq} / ${frame.totalMessages} · $t"
                        } else {
                            "Post #${frame.currentMessage.seq} / ${frame.totalMessages}"
                        }
                    }
                    else -> "$totalMsgs posts"
                }
                Text(
                    text = statsLine,
                    style = AgxTextStyles.badge,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.surfaceSubtle)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.pill))
                            .padding(2.dp),
                    ) {
                        listOf("hive" to "Hive", "mentions" to "Mentions").forEach { (modeKey, modeLabel) ->
                            val active = graphMode == modeKey
                            val pillBg by animateColorAsState(
                                targetValue = if (active) colors.surfaceGlassElevated else Color.Transparent,
                                animationSpec = AgxMotion.snappySpec(reducedMotion),
                                label = "graph_mode_pill_$modeKey",
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(AgxRadius.pill))
                                    .background(pillBg)
                                    .clickable(
                                        role = Role.Tab,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            graphMode = modeKey
                                        },
                                    )
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = modeLabel,
                                    style = AgxTextStyles.badge.copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (active) colors.textPrimary else colors.textMuted,
                                )
                            }
                        }
                    }

                    OpticalPill(
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderSubtle,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = {
                            evenPacing = !evenPacing
                        },
                    ) {
                        Text(
                            text = if (evenPacing) "Even pacing" else "Real time",
                            style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                            color = colors.textSecondary,
                        )
                    }

                    OpticalPill(
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderSubtle,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = {
                            speedIdx = (speedIdx + 1) % speeds.size
                        },
                    ) {
                        Text(
                            text = if (speed == 0.5f) "0.5x" else "${speed.toInt()}x",
                            style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = accent,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.58f else 0.86f))
                .border(1.dp, colors.borderHairline, cardShape)
                .padding(AgxSpacing.sm),
        ) {
            if (graphMode == "hive") {
                HoneycombHiveGraph(
                    swarm = swarm,
                    frame = frame,
                    selectedCluster = selectedCluster,
                    onSelectCluster = { cluster ->
                        selectedCluster = if (selectedCluster == cluster) null else cluster
                    },
                    onTapMember = onSelectMemberPosts,
                )
            } else {
                MentionsNetworkGraph(
                    swarm = swarm,
                    frame = frame,
                    onTapMember = onSelectMemberPosts,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            LegendItem(label = "Tasks done", color = colors.accentPrismBlue, dashed = false)
            LegendItem(label = "Message just sent", color = accent, dashed = false)
            LegendItem(label = "Waiting on", color = colors.textMuted, dashed = true)
        }

        val inspectedMembers = when (selectedCluster) {
            "working" -> frame.workingMembers
            "done" -> frame.doneMembers
            "resting" -> frame.restingMembers
            else -> null
        }

        if (inspectedMembers != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(colors.surfaceSubtle.copy(alpha = 0.82f))
                    .border(1.dp, colors.borderHairline, cardShape)
                    .padding(AgxSpacing.md),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = "${selectedCluster?.replaceFirstChar { it.uppercase() }} (${inspectedMembers.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                if (inspectedMembers.isEmpty()) {
                    Text(
                        text = "No workers in this bucket at this timeline point.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                } else {
                    inspectedMembers.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AgxRadius.sm))
                                .clickable { onSelectMemberPosts(member.name) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SwarmPixelAvatar(
                                name = member.name,
                                isWorking = member.state.equals("working", ignoreCase = true),
                                size = 26.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "@${member.name}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                )
                                val sub = member.activity.ifBlank { member.task }
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (frame.currentMessage != null) {
            val cur = frame.currentMessage
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(colors.surfaceSubtle.copy(alpha = 0.78f))
                    .border(1.dp, colors.borderSubtle, cardShape)
                    .clickable { onSelectMemberPosts(cur.agent) }
                    .padding(AgxSpacing.md),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                SwarmPixelAvatar(
                    name = cur.agent.ifBlank { "coordinator" },
                    isCoordinator = cur.agent.equals("coordinator", ignoreCase = true),
                    size = 28.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "#${cur.seq} @${cur.agent}${
                            if (frame.latestRecipients.isNotEmpty()) {
                                " -> ${frame.latestRecipients.take(2).joinToString(" ") { "@$it" }}"
                            } else {
                                ""
                            }
                        }",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = cur.text.replace(Regex("\\s+"), " ").trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.textPrimary else colors.textMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun LegendItem(
    label: String,
    color: Color,
    dashed: Boolean,
) {
    val colors = AgxTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(width = 16.dp, height = 8.dp)) {
            val y = size.height * 0.5f
            drawLine(
                color = color,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 2.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) else null,
            )
        }
        Text(
            text = label,
            style = AgxTextStyles.badge.copy(fontSize = 10.sp),
            color = colors.textMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun HoneycombHiveGraph(
    swarm: SwarmSnapshot,
    frame: SwarmGraphFrame,
    selectedCluster: String?,
    onSelectCluster: (String) -> Unit,
    onTapMember: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    val density = LocalDensity.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(312.dp),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val hexRadiusPx = (minOf(widthPx * 0.19f, heightPx * 0.24f)).coerceAtLeast(36f)
        val dx = hexRadiusPx * sqrt(3f) * 0.56f
        val dy = hexRadiusPx * 1.56f
        val center = Offset(widthPx * 0.5f, heightPx * 0.52f)
        val topCenter = Offset(center.x, center.y - dy)
        val doneCenter = Offset(center.x - dx * 1.15f, center.y + dy * 0.56f)
        val restingCenter = Offset(center.x + dx * 1.15f, center.y + dy * 0.56f)

        val doneGlow = frame.doneMembers.isNotEmpty()
        val hasWaitingOn = frame.mentionEdges.any { it.isWaitingOn }

        Canvas(modifier = Modifier.fillMaxSize()) {
            drawHexagonCell(
                center = center,
                radius = hexRadiusPx,
                fillColor = colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.90f else 0.95f),
                borderColor = if (frame.coordinatorHasMessage) accent else colors.borderHairline,
                strokeWidth = if (frame.coordinatorHasMessage) 2.2.dp.toPx() else 1.2.dp.toPx(),
            )
            drawHexagonCell(
                center = topCenter,
                radius = hexRadiusPx,
                fillColor = colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.85f else 0.92f),
                borderColor = when {
                    selectedCluster == "working" -> colors.success
                    frame.activeBucketTarget == "working" -> accent
                    frame.workingMembers.isNotEmpty() -> colors.accentPrismBlue.copy(alpha = 0.72f)
                    else -> colors.borderHairline
                },
                strokeWidth = if (selectedCluster == "working" || frame.activeBucketTarget == "working") 2.2.dp.toPx() else 1.2.dp.toPx(),
            )
            drawHexagonCell(
                center = doneCenter,
                radius = hexRadiusPx,
                fillColor = if (doneGlow) {
                    colors.successSurface.copy(alpha = if (colors.isDark) 0.45f else 0.75f)
                } else {
                    colors.surfaceSubtle.copy(alpha = 0.82f)
                },
                borderColor = when {
                    selectedCluster == "done" -> colors.success
                    doneGlow -> colors.accentPrismBlue
                    frame.activeBucketTarget == "done" -> accent
                    else -> colors.borderHairline
                },
                strokeWidth = if (doneGlow || selectedCluster == "done") 2.4.dp.toPx() else 1.2.dp.toPx(),
            )
            drawHexagonCell(
                center = restingCenter,
                radius = hexRadiusPx,
                fillColor = colors.surfaceSubtle.copy(alpha = 0.82f),
                borderColor = when {
                    selectedCluster == "resting" -> accent
                    frame.activeBucketTarget == "resting" -> accent
                    else -> colors.borderHairline
                },
                strokeWidth = if (selectedCluster == "resting" || frame.activeBucketTarget == "resting") 2.2.dp.toPx() else 1.2.dp.toPx(),
            )

            val targetCenter = when (frame.activeBucketTarget) {
                "working" -> topCenter
                "done" -> doneCenter
                "resting" -> restingCenter
                else -> null
            }
            if (targetCenter != null) {
                drawLine(
                    color = accent.copy(alpha = 0.85f),
                    start = center,
                    end = targetCenter,
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            if (hasWaitingOn && frame.restingMembers.isNotEmpty()) {
                drawLine(
                    color = colors.textMuted.copy(alpha = 0.75f),
                    start = center,
                    end = restingCenter,
                    strokeWidth = 1.6.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                )
            }
        }

        val nodeBoxWidth = with(density) { (hexRadiusPx * 1.56f).toDp() }
        val nodeBoxHeight = with(density) { (hexRadiusPx * 1.56f).toDp() }
        val halfW = with(density) { (nodeBoxWidth / 2).toPx() }
        val halfH = with(density) { (nodeBoxHeight / 2).toPx() }

        Box(
            modifier = Modifier
                .offset { IntOffset((topCenter.x - halfW).roundToInt(), (topCenter.y - halfH).roundToInt()) }
                .size(nodeBoxWidth, nodeBoxHeight)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = { onSelectCluster("working") }),
            contentAlignment = Alignment.Center,
        ) {
            HexBucketContent(
                title = "Working",
                members = frame.workingMembers,
                onTapMember = onTapMember,
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset((center.x - halfW).roundToInt(), (center.y - halfH).roundToInt()) }
                .size(nodeBoxWidth, nodeBoxHeight)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = { onTapMember("coordinator") }),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                SwarmPixelAvatar(
                    name = "coordinator",
                    isCoordinator = true,
                    isWorking = swarm.workingCount > 0,
                    size = 30.dp,
                )
                Text(
                    text = "Coordinator",
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = "${frame.doneTasks} of ${frame.totalTasks} done",
                    style = AgxTextStyles.badge.copy(fontSize = 9.5.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }

        Box(
            modifier = Modifier
                .offset { IntOffset((doneCenter.x - halfW).roundToInt(), (doneCenter.y - halfH).roundToInt()) }
                .size(nodeBoxWidth, nodeBoxHeight)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = { onSelectCluster("done") }),
            contentAlignment = Alignment.Center,
        ) {
            HexBucketContent(
                title = "Done",
                members = frame.doneMembers,
                onTapMember = onTapMember,
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset((restingCenter.x - halfW).roundToInt(), (restingCenter.y - halfH).roundToInt()) }
                .size(nodeBoxWidth, nodeBoxHeight)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = { onSelectCluster("resting") }),
            contentAlignment = Alignment.Center,
        ) {
            HexBucketContent(
                title = "Resting",
                members = frame.restingMembers,
                onTapMember = onTapMember,
            )
        }
    }
}

@Composable
private fun HexBucketContent(
    title: String,
    members: List<SwarmMember>,
    onTapMember: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Text(
            text = title,
            style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
        )
        Text(
            text = "${members.size}",
            style = AgxTextStyles.badge.copy(fontSize = 9.5.sp),
            color = colors.textMuted,
        )
        if (members.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                members.take(3).forEach { member ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(34.dp)
                            .clickable(onClick = { onTapMember(member.name) }),
                    ) {
                        SwarmPixelAvatar(
                            name = member.name,
                            isWorking = member.state.equals("working", ignoreCase = true),
                            size = 22.dp,
                        )
                        Text(
                            text = member.name,
                            style = AgxTextStyles.badge.copy(fontSize = 8.sp),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawHexagonCell(
    center: Offset,
    radius: Float,
    fillColor: Color,
    borderColor: Color,
    strokeWidth: Float,
) {
    val path = Path()
    for (i in 0 until 6) {
        val angleRad = (60.0 * i - 30.0) * (PI / 180.0)
        val px = center.x + radius * cos(angleRad).toFloat()
        val py = center.y + radius * sin(angleRad).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    drawPath(path = path, color = fillColor)
    drawPath(
        path = path,
        color = borderColor,
        style = Stroke(width = strokeWidth),
    )
}

@Composable
private fun MentionsNetworkGraph(
    swarm: SwarmSnapshot,
    frame: SwarmGraphFrame,
    onTapMember: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    val density = LocalDensity.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    val workers = remember(swarm.members) {
        swarm.members.filterNot(::isCoordinatorMember)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(312.dp),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val center = Offset(widthPx * 0.5f, heightPx * 0.5f)
        val orbitRadius = (minOf(widthPx, heightPx) * 0.34f).coerceAtLeast(70f)

        val nodePositions = remember(workers, widthPx, heightPx) {
            val map = LinkedHashMap<String, Offset>()
            map["coordinator"] = center
            val count = workers.size.coerceAtLeast(1)
            workers.forEachIndexed { index, member ->
                val angle = -PI / 2.0 + (2.0 * PI * index / count)
                map[member.name.lowercase()] = Offset(
                    x = center.x + orbitRadius * cos(angle).toFloat(),
                    y = center.y + orbitRadius * sin(angle).toFloat(),
                )
            }
            map
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            for (edge in frame.mentionEdges) {
                val p1 = nodePositions[edge.from] ?: continue
                val p2 = nodePositions[edge.to] ?: continue
                val mid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
                val dx = p2.x - p1.x
                val dy = p2.y - p1.y
                val ctrl = Offset(mid.x - dy * 0.14f, mid.y + dx * 0.14f)
                val edgePath = Path().apply {
                    moveTo(p1.x, p1.y)
                    quadraticTo(ctrl.x, ctrl.y, p2.x, p2.y)
                }
                val edgeColor = when {
                    edge.isLatest -> accent
                    edge.isWaitingOn -> colors.textMuted.copy(alpha = 0.72f)
                    else -> colors.accentPrismBlue.copy(alpha = 0.45f)
                }
                val widthDp = when {
                    edge.isLatest -> 2.8.dp.toPx()
                    edge.count > 2 -> 2.0.dp.toPx()
                    else -> 1.3.dp.toPx()
                }
                drawPath(
                    path = edgePath,
                    color = edgeColor,
                    style = Stroke(
                        width = widthDp,
                        cap = StrokeCap.Round,
                        pathEffect = if (edge.isWaitingOn && !edge.isLatest) {
                            PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        } else {
                            null
                        },
                    ),
                )
                val arrowAngle = atan2((p2.y - ctrl.y).toDouble(), (p2.x - ctrl.x).toDouble())
                val tipDist = 22.dp.toPx()
                val tip = Offset(
                    x = p2.x - tipDist * cos(arrowAngle).toFloat(),
                    y = p2.y - tipDist * sin(arrowAngle).toFloat(),
                )
                val wing = 6.dp.toPx()
                drawLine(
                    color = edgeColor,
                    start = tip,
                    end = Offset(
                        tip.x - wing * cos(arrowAngle - 0.5).toFloat(),
                        tip.y - wing * sin(arrowAngle - 0.5).toFloat(),
                    ),
                    strokeWidth = widthDp,
                )
                drawLine(
                    color = edgeColor,
                    start = tip,
                    end = Offset(
                        tip.x - wing * cos(arrowAngle + 0.5).toFloat(),
                        tip.y - wing * sin(arrowAngle + 0.5).toFloat(),
                    ),
                    strokeWidth = widthDp,
                )
            }
        }

        val itemSizeDp = 56.dp
        val halfItemPx = with(density) { (itemSizeDp / 2).toPx() }

        Column(
            modifier = Modifier
                .offset {
                    IntOffset((center.x - halfItemPx).roundToInt(), (center.y - halfItemPx).roundToInt())
                }
                .size(itemSizeDp)
                .clip(RoundedCornerShape(AgxRadius.sm))
                .clickable(role = Role.Button, onClick = { onTapMember("coordinator") }),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            SwarmPixelAvatar(
                name = "coordinator",
                isCoordinator = true,
                isWorking = swarm.workingCount > 0,
                size = 34.dp,
            )
            Text(
                text = "@coord",
                style = AgxTextStyles.badge.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
            )
        }

        workers.forEach { worker ->
            val pos = nodePositions[worker.name.lowercase()] ?: center
            Column(
                modifier = Modifier
                    .offset {
                        IntOffset((pos.x - halfItemPx).roundToInt(), (pos.y - halfItemPx).roundToInt())
                    }
                    .size(itemSizeDp)
                    .clip(RoundedCornerShape(AgxRadius.sm))
                    .clickable(role = Role.Button, onClick = { onTapMember(worker.name) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SwarmPixelAvatar(
                    name = worker.name,
                    isWorking = frame.workingMembers.any { it.name.equals(worker.name, ignoreCase = true) },
                    size = 30.dp,
                )
                Text(
                    text = "@${worker.name}",
                    style = AgxTextStyles.badge.copy(fontSize = 8.5.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
