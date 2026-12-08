package ai.antigem.ui.models

import ai.antigem.ui.components.MotionTokens
import ai.antigem.ui.components.rememberReduceMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun EffortIntensitySlider(
    modelName: String,
    effortLabels: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val supportsEffort = effortLabels.size > 1
    val safeIndex = if (supportsEffort) selectedIndex.coerceIn(0, effortLabels.lastIndex) else 0
    val targetFraction = if (supportsEffort) safeIndex.toFloat() / effortLabels.lastIndex.toFloat() else 1f

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(targetFraction) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else targetFraction,
        animationSpec = MotionTokens.spec(reduceMotion, MotionTokens.DetentSpring),
        label = "effort_slider_fraction"
    )

    val twinklePhase = if (supportsEffort && !reduceMotion) {
        val inf = rememberInfiniteTransition(label = "effort_star_twinkle")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 6.28318f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "effort_star_phase"
        ).value
    } else 1.2f

    val starsX = remember { val r = Random(91); FloatArray(22) { r.nextFloat() } }
    val starsY = remember { val r = Random(92); FloatArray(22) { 0.16f + r.nextFloat() * 0.68f } }
    val starsPhase = remember { val r = Random(93); FloatArray(22) { r.nextFloat() * 6.28318f } }
    val starsSize = remember { val r = Random(94); FloatArray(22) { 0.7f + r.nextFloat() * 1.1f } }

    val containerBg = if (isDark) Color(0xFF141522).copy(alpha = 0.92f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val borderCol = if (isDark) Color.White.copy(alpha = 0.10f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
    val activeLabel = if (supportsEffort) effortLabels[safeIndex] else "${effortLabels.firstOrNull().orEmpty().ifBlank { "Standard" }} (Fixed)"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerBg,
        border = BorderStroke(1.dp, borderCol),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Thinking Intensity",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFFF1F5F9) else MaterialTheme.colorScheme.onSurface
                    )
                    if (modelName.isNotBlank()) {
                        Text(
                            text = modelName,
                            fontSize = 11.sp,
                            color = if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AnimatedContent(
                    targetState = activeLabel,
                    transitionSpec = { MotionTokens.pillSwapTransition(reduceMotion) },
                    label = "effort_label_swap"
                ) { label ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (supportsEffort) Color(0xFF7C6AE6).copy(alpha = 0.20f)
                                else Color.White.copy(alpha = if (isDark) 0.06f else 0.08f)
                            )
                            .border(
                                1.dp,
                                if (supportsEffort) Color(0xFFA78BFA).copy(alpha = 0.42f) else borderCol,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (!supportsEffort) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(11.dp).padding(end = 3.dp)
                            )
                        }
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (supportsEffort) Color(0xFFD8CCFF)
                            else if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (supportsEffort) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .semantics {
                            contentDescription = "Thinking intensity for $modelName: $activeLabel"
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                current = safeIndex.toFloat(),
                                range = 0f..effortLabels.lastIndex.toFloat(),
                                steps = (effortLabels.size - 2).coerceAtLeast(0)
                            )
                            setProgress { target ->
                                val idx = target.roundToInt().coerceIn(0, effortLabels.lastIndex)
                                onSelectIndex(idx)
                                true
                            }
                        }
                        .pointerInput(effortLabels) {
                            detectTapGestures { offset ->
                                val pad = 16.dp.toPx()
                                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                val f = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                                val idx = (f * effortLabels.lastIndex).roundToInt().coerceIn(0, effortLabels.lastIndex)
                                if (idx != safeIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectIndex(idx)
                                }
                            }
                        }
                        .pointerInput(effortLabels, safeIndex) {
                            var lastEmitted = safeIndex
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isDragging = true
                                    val pad = 16.dp.toPx()
                                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                    dragFraction = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                                    lastEmitted = safeIndex
                                },
                                onDragEnd = {
                                    val idx = (dragFraction * effortLabels.lastIndex).roundToInt().coerceIn(0, effortLabels.lastIndex)
                                    isDragging = false
                                    if (idx != safeIndex) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectIndex(idx)
                                    }
                                },
                                onDragCancel = { isDragging = false },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val pad = 16.dp.toPx()
                                    val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                                    val f = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
                                    dragFraction = f
                                    val idx = (f * effortLabels.lastIndex).roundToInt().coerceIn(0, effortLabels.lastIndex)
                                    if (idx != lastEmitted) {
                                        lastEmitted = idx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectIndex(idx)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    ) {
                        val trackH = 26.dp.toPx()
                        val trackY = (size.height - trackH) / 2f
                        val radius = trackH / 2f
                        val pad = radius
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val thumbX = pad + usable * animatedFraction.coerceIn(0f, 1f)

                        drawRoundRect(
                            color = if (isDark) Color(0xFF0D0E17) else Color(0xFF1A1C2B).copy(alpha = 0.2f),
                            topLeft = Offset(0f, trackY),
                            size = Size(size.width, trackH),
                            cornerRadius = CornerRadius(radius, radius)
                        )

                        val fillWidth = (thumbX + radius * 0.55f).coerceIn(trackH, size.width)
                        clipRect(left = 0f, top = trackY, right = fillWidth, bottom = trackY + trackH) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xFF4338CA),
                                        Color(0xFF6D5AE6),
                                        Color(0xFF8B5CF6),
                                        Color(0xFF60A5FA)
                                    ),
                                    startX = 0f,
                                    endX = size.width
                                ),
                                topLeft = Offset(0f, trackY),
                                size = Size(size.width, trackH),
                                cornerRadius = CornerRadius(radius, radius)
                            )

                            for (i in starsX.indices) {
                                val sx = starsX[i] * size.width
                                if (sx <= fillWidth - 4.dp.toPx()) {
                                    val sy = trackY + starsY[i] * trackH
                                    val alpha = 0.28f + 0.65f * (0.5f + 0.5f * sin(twinklePhase + starsPhase[i]))
                                    drawCircle(
                                        color = Color.White.copy(alpha = alpha),
                                        radius = starsSize[i].dp.toPx(),
                                        center = Offset(sx, sy)
                                    )
                                }
                            }
                        }

                        for (i in effortLabels.indices) {
                            val tx = pad + usable * (i.toFloat() / effortLabels.lastIndex.toFloat())
                            val isCovered = tx <= thumbX
                            drawCircle(
                                color = if (isCovered) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.22f),
                                radius = 2.dp.toPx(),
                                center = Offset(tx, size.height / 2f)
                            )
                        }

                        val haloR = if (isDragging) 20.dp.toPx() else 16.dp.toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFC4B5FD).copy(alpha = 0.55f), Color.Transparent),
                                center = Offset(thumbX, size.height / 2f),
                                radius = haloR
                            ),
                            radius = haloR,
                            center = Offset(thumbX, size.height / 2f)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isDragging) 9.5.dp.toPx() else 8.dp.toPx(),
                            center = Offset(thumbX, size.height / 2f)
                        )
                        drawCircle(
                            color = Color(0xFF7C3AED),
                            radius = 3.2.dp.toPx(),
                            center = Offset(thumbX, size.height / 2f)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    effortLabels.forEachIndexed { idx, lbl ->
                        val active = idx == safeIndex
                        Text(
                            text = lbl,
                            fontSize = 10.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) Color(0xFFD8CCFF)
                            else if (isDark) Color(0xFF787E99) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
