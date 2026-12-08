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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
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
    val currentSafeIndex by rememberUpdatedState(safeIndex)
    val currentOnSelect by rememberUpdatedState(onSelectIndex)

    DisposableEffect(supportsEffort) {
        onDispose { isDragging = false }
    }

    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else targetFraction,
        animationSpec = MotionTokens.spec(reduceMotion, MotionTokens.DetentSpring),
        label = "effort_slider_fraction"
    )
    val thumbGlowBoost by animateFloatAsState(
        targetValue = if (isDragging) 1.35f else 1f,
        animationSpec = MotionTokens.spec(reduceMotion, MotionTokens.CrispSpring),
        label = "effort_thumb_glow"
    )

    val twinklePhase = if (supportsEffort && !reduceMotion) {
        val inf = rememberInfiniteTransition(label = "effort_star_twinkle")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 6.28318f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "effort_star_phase"
        ).value
    } else 1.2f

    val starsX = remember { FloatArray(28) { i -> ((i + 0.35f) / 28f + (Random(91 + i).nextFloat() - 0.5f) * 0.028f).coerceIn(0.02f, 0.98f) } }
    val starsY = remember { val r = Random(92); FloatArray(28) { 0.18f + r.nextFloat() * 0.64f } }
    val starsPhase = remember { val r = Random(93); FloatArray(28) { r.nextFloat() * 6.28318f } }
    val starsSize = remember { val r = Random(94); FloatArray(28) { 0.65f + r.nextFloat() * 1.15f } }
    val starSparklePath = remember {
        Path().apply {
            moveTo(0f, -1f)
            quadraticTo(0.18f, -0.18f, 1f, 0f)
            quadraticTo(0.18f, 0.18f, 0f, 1f)
            quadraticTo(-0.18f, 0.18f, -1f, 0f)
            quadraticTo(-0.18f, -0.18f, 0f, -1f)
            close()
        }
    }
    val capsuleClipPath = remember { Path() }

    val containerBg = if (isDark) Color(0xFF131420).copy(alpha = 0.88f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val borderCol = if (isDark) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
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
                                if (supportsEffort) Color(0xFF7C6AE6).copy(alpha = 0.18f)
                                else Color.White.copy(alpha = if (isDark) 0.06f else 0.08f)
                            )
                            .border(
                                1.dp,
                                if (supportsEffort) Color(0xFFA78BFA).copy(alpha = 0.36f) else borderCol,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp)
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
                            color = if (supportsEffort) Color(0xFFE0D7FF)
                            else if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (supportsEffort) {
                Spacer(modifier = Modifier.height(8.dp))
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
                                val pad = 13.dp.toPx()
                                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                val f = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                                val idx = (f * effortLabels.lastIndex).roundToInt().coerceIn(0, effortLabels.lastIndex)
                                if (idx != currentSafeIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(idx)
                                }
                            }
                        }
                        .pointerInput(effortLabels) {
                            var lastEmitted = currentSafeIndex
                            try {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        isDragging = true
                                        val pad = 13.dp.toPx()
                                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                        dragFraction = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                                        lastEmitted = currentSafeIndex
                                    },
                                    onDragEnd = {
                                        val idx = (dragFraction * effortLabels.lastIndex).roundToInt().coerceIn(0, effortLabels.lastIndex)
                                        isDragging = false
                                        if (idx != currentSafeIndex) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentOnSelect(idx)
                                        }
                                    },
                                    onDragCancel = { isDragging = false },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        val pad = 13.dp.toPx()
                                        val usable = (trackWidthPx - pad * 2f).coerceAtLeast(1f)
                                        val f = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
                                        dragFraction = f
                                        val idx = (f * effortLabels.lastIndex).roundToInt().coerceIn(0, effortLabels.lastIndex)
                                        if (idx != lastEmitted) {
                                            lastEmitted = idx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentOnSelect(idx)
                                        }
                                    }
                                )
                            } finally {
                                isDragging = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                    ) {
                        val trackH = 26.dp.toPx()
                        val trackY = (size.height - trackH) / 2f
                        val radius = trackH / 2f
                        val pad = radius
                        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                        val thumbX = pad + usable * animatedFraction.coerceIn(0f, 1f)
                        val fillWidth = (thumbX + radius).coerceIn(trackH, size.width)

                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF4F46E5).copy(alpha = 0.22f * thumbGlowBoost),
                                    Color(0xFF8B5CF6).copy(alpha = 0.28f * thumbGlowBoost),
                                    Color(0xFF60A5FA).copy(alpha = 0.18f * thumbGlowBoost)
                                ),
                                startX = 0f,
                                endX = fillWidth
                            ),
                            topLeft = Offset(-3.dp.toPx(), trackY - 3.dp.toPx()),
                            size = Size(fillWidth + 6.dp.toPx(), trackH + 6.dp.toPx()),
                            cornerRadius = CornerRadius(radius + 3.dp.toPx(), radius + 3.dp.toPx())
                        )

                        drawRoundRect(
                            color = if (isDark) Color(0xFF10121E) else Color(0xFF1A1C2B).copy(alpha = 0.16f),
                            topLeft = Offset(0f, trackY),
                            size = Size(size.width, trackH),
                            cornerRadius = CornerRadius(radius, radius)
                        )

                        capsuleClipPath.reset()
                        capsuleClipPath.addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = trackY,
                                right = size.width,
                                bottom = trackY + trackH,
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        )

                        clipPath(capsuleClipPath) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xFF312E81),
                                        Color(0xFF5B4BFF),
                                        Color(0xFF8B5CF6),
                                        Color(0xFF60A5FA)
                                    ),
                                    startX = 0f,
                                    endX = size.width
                                ),
                                topLeft = Offset(0f, trackY),
                                size = Size(fillWidth, trackH),
                                cornerRadius = CornerRadius(radius, radius)
                            )

                            for (i in starsX.indices) {
                                val sx = starsX[i] * size.width
                                val sy = trackY + starsY[i] * trackH
                                val inFill = sx <= fillWidth - 4.dp.toPx()
                                val pulse = 0.5f + 0.5f * sin(twinklePhase + starsPhase[i])
                                val baseAlpha = if (inFill) (0.35f + 0.60f * pulse) else (0.08f + 0.10f * pulse)
                                if (i % 5 == 0) {
                                    val sz = (starsSize[i] * 2.2f).dp.toPx()
                                    withTransform({
                                        translate(sx, sy)
                                        scale(sz, sz, Offset.Zero)
                                    }) {
                                        drawPath(starSparklePath, Color.White.copy(alpha = baseAlpha))
                                    }
                                } else {
                                    drawCircle(
                                        color = Color.White.copy(alpha = baseAlpha),
                                        radius = starsSize[i].dp.toPx(),
                                        center = Offset(sx, sy)
                                    )
                                }
                            }

                            drawLine(
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.05f),
                                        Color.White.copy(alpha = 0.22f),
                                        Color.White.copy(alpha = 0.06f)
                                    )
                                ),
                                start = Offset(radius, trackY + 1.dp.toPx()),
                                end = Offset(size.width - radius, trackY + 1.dp.toPx()),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        drawRoundRect(
                            color = Color.White.copy(alpha = if (isDark) 0.11f else 0.18f),
                            topLeft = Offset(0f, trackY),
                            size = Size(size.width, trackH),
                            cornerRadius = CornerRadius(radius, radius),
                            style = Stroke(width = 1.dp.toPx())
                        )

                        for (i in effortLabels.indices) {
                            val tx = pad + usable * (i.toFloat() / effortLabels.lastIndex.toFloat())
                            val isCovered = tx <= thumbX
                            drawCircle(
                                color = if (isCovered) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.24f),
                                radius = 1.8.dp.toPx(),
                                center = Offset(tx, size.height / 2f)
                            )
                        }

                        val cy = size.height / 2f
                        val haloR = 19.dp.toPx() * thumbGlowBoost
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFD8CCFF).copy(alpha = 0.65f),
                                    Color(0xFF8B5CF6).copy(alpha = 0.28f),
                                    Color.Transparent
                                ),
                                center = Offset(thumbX, cy),
                                radius = haloR
                            ),
                            radius = haloR,
                            center = Offset(thumbX, cy)
                        )
                        val orbR = if (isDragging) 9.8.dp.toPx() else 8.4.dp.toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, Color(0xFFE0D7FF), Color(0xFFC4B5FD)),
                                center = Offset(thumbX - orbR * 0.28f, cy - orbR * 0.28f),
                                radius = orbR * 1.4f
                            ),
                            radius = orbR,
                            center = Offset(thumbX, cy)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = orbR,
                            center = Offset(thumbX, cy),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }

                Layout(
                    modifier = Modifier.fillMaxWidth(),
                    content = {
                        effortLabels.forEachIndexed { idx, lbl ->
                            val active = idx == safeIndex
                            Text(
                                text = lbl,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                color = if (active) Color(0xFFE0D7FF)
                                else if (isDark) Color(0xFF787E99) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                ) { measurables, constraints ->
                    val maxW = constraints.maxWidth
                    val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                    val placeables = measurables.map { it.measure(childConstraints) }
                    val layoutH = placeables.maxOfOrNull { it.height } ?: 0
                    val padPx = 13.dp.toPx()
                    val usablePx = (maxW - padPx * 2f).coerceAtLeast(1f)
                    layout(maxW, layoutH) {
                        val lastIdx = effortLabels.lastIndex.coerceAtLeast(1)
                        placeables.forEachIndexed { idx, placeable ->
                            val tx = if (effortLabels.size <= 1) maxW / 2f
                            else padPx + usablePx * (idx.toFloat() / lastIdx.toFloat())
                            val maxX = (maxW - placeable.width).coerceAtLeast(0)
                            val x = (tx - placeable.width / 2f).roundToInt().coerceIn(0, maxX)
                            placeable.placeRelative(x = x, y = 0)
                        }
                    }
                }
            }
        }
    }
}
