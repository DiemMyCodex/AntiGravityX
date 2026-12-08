package ai.antigem.ui.components.pet

import ai.antigem.ui.components.rememberReduceMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

private class CompanionActor(
    val kind: PetKind,
    val sim: PetSim,
    val art: PetArt
) {
    var xPx = 0f
    var targetX = 0f
    var stackLevel = 0
    var stackedOnIndex = -1
    var hopArc = 0f
    var hopProgress = 1f
    var hopDuration = 0.45f
    var hopStartX = 0f
    var hopStartY = 0f
    var hopEndY = 0f
    val xSway = Spring1()
    var facingDir = 1f
    var isHeld = false
    var isAirborne = false
    var vx = 0f
    var vy = 0f
    var shakeFlips = 0f
    var lastDragSign = 0
    var dragBoxLocked = false
    var holdAnchorX = 0f
    var holdAnchorY = 0f
}

@Composable
fun ComposerCompanionsBar(
    settings: PetSettings,
    isStreaming: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val d = density.density * 0.50f
    val perchTopPx = with(density) { 56.dp.toPx() }

    val crewKinds = remember(settings.kind) {
        val base = listOf(settings.kind, PetKind.KITSU, PetKind.MOCHI, PetKind.BEEP, PetKind.LOTL)
        base.distinct().take(4)
    }

    val actors = remember(crewKinds, d, settings.looks) {
        crewKinds.mapIndexed { idx, kind ->
            val look = settings.look(kind)
            val sim = PetSim(d).apply {
                greet = false
                tuning = PetTuning(
                    restAfterS = NEVER_S,
                    sleepAfterS = NEVER_S,
                    trickEvery = 0f,
                    wander = false,
                    speech = false,
                    agentReact = settings.agentReact,
                    haptics = settings.haptics,
                    effects = settings.effects,
                    idleFps = 60,
                    moveFps = 0
                )
                art = createPetArt(kind, look, d)
            }
            val art = sim.art!!
            CompanionActor(kind, sim, art).apply {
                stackLevel = idx
            }
        }
    }

    var tickFrame by remember { mutableLongStateOf(0L) }
    var scatterSeq by remember { mutableLongStateOf(0L) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }

    SideEffect {
        actors.forEach { a ->
            a.sim.setAgentWorking(isStreaming)
        }
    }

    LaunchedEffect(actors, reduceMotion) {
        var lastNanos = 0L
        var lastScatter = scatterSeq
        var elapsed = 0f
        var phaseTimer = 0f
        var stacked = !reduceMotion
        var towerXFraction = 0.78f
        var scattered = false
        var zEmitTimer = 0f

        if (reduceMotion) {
            actors.forEachIndexed { idx, actor ->
                actor.stackLevel = idx
                actor.sim.sleeping = false
                actor.sim.animT = 0f
                actor.hopArc = 0f
            }
            tickFrame++
            return@LaunchedEffect
        }

        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L) {
                    lastNanos = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = now
                elapsed += dt

                val anyHeldOrFlying = actors.any { it.isHeld || it.isAirborne }
                if (!anyHeldOrFlying) {
                    phaseTimer += dt
                }

                if (scatterSeq != lastScatter) {
                    lastScatter = scatterSeq
                    stacked = false
                    scattered = true
                    phaseTimer = 0f
                    actors.forEach { a ->
                        a.stackedOnIndex = -1
                        a.stackLevel = 0
                    }
                }

                val streaming = actors.firstOrNull()?.sim?.agentWorking == true
                if (!anyHeldOrFlying) {
                    if (streaming) {
                        if (stacked) {
                            stacked = false
                            scattered = true
                            phaseTimer = 0f
                            actors.forEach {
                                it.stackedOnIndex = -1
                                it.stackLevel = 0
                            }
                        }
                    } else if (!stacked && phaseTimer > 7.5f) {
                        stacked = true
                        scattered = false
                        phaseTimer = 0f
                        towerXFraction = 0.70f + Random.nextFloat() * 0.16f
                        actors.forEachIndexed { idx, actor ->
                            actor.stackedOnIndex = -1
                            actor.stackLevel = idx
                            actor.hopProgress = 0f
                            actor.hopDuration = 0.38f + idx * 0.12f
                            actor.hopStartX = actor.xPx
                            actor.sim.sleeping = false
                        }
                    } else if (stacked && phaseTimer > 20f) {
                        stacked = false
                        phaseTimer = 0f
                        actors.forEach { actor ->
                            actor.stackedOnIndex = -1
                            actor.stackLevel = 0
                            actor.sim.sleeping = false
                            actor.hopProgress = 0f
                            actor.hopDuration = 0.42f
                            actor.hopStartX = actor.xPx
                        }
                    }
                }

                val width = actors.firstOrNull()?.sim?.boundsW ?: 0f
                if (width > 0f) {
                    val margin = 24f * d
                    val usable = max(margin * 2f, width - margin * 2f)
                    val towerCenter = margin + usable * towerXFraction
                    val stackSpacingY = 20.0f * d

                    actors.forEachIndexed { idx, actor ->
                        val sim = actor.sim
                        sim.time = elapsed
                        sim.animT += dt

                        if (actor.xPx <= 0f) {
                            actor.xPx = margin + usable * (0.64f + idx * 0.08f)
                            actor.targetX = actor.xPx
                        }

                        when {
                            actor.isHeld -> {
                                sim.sleeping = false
                                sim.held = true
                                sim.trick = Trick.NONE
                                sim.tilt.step((actor.vx / (900f * d)).coerceIn(-18f, 18f), 220f, 16f, dt)
                            }
                            actor.isAirborne -> {
                                sim.sleeping = false
                                sim.held = false
                                sim.trick = Trick.NONE
                                actor.vy += 1950f * d * dt
                                actor.xPx += actor.vx * dt
                                sim.hop += actor.vy * dt
                                actor.vx *= (1f - 1.2f * dt).coerceAtLeast(0.5f)
                                sim.tilt.step((actor.vx / (75f * d)).coerceIn(-25f, 25f), 180f, 12f, dt)

                                if (actor.xPx < margin) {
                                    actor.xPx = margin
                                    actor.vx = abs(actor.vx) * 0.62f
                                    sim.squash.vel += 2.6f
                                } else if (actor.xPx > width - margin) {
                                    actor.xPx = width - margin
                                    actor.vx = -abs(actor.vx) * 0.62f
                                    sim.squash.vel += 2.6f
                                }

                                if (actor.vy > 0f) {
                                    val dropTarget = actors.indices.firstOrNull { otherIdx ->
                                        if (otherIdx == idx) return@firstOrNull false
                                        val other = actors[otherIdx]
                                        if (other.isHeld || other.isAirborne) return@firstOrNull false
                                        val headY = other.sim.hop - stackSpacingY
                                        abs(actor.xPx - other.xPx) < 22f * d &&
                                            sim.hop >= headY - 10f * d &&
                                            sim.hop <= headY + 14f * d
                                    }
                                    if (dropTarget != null) {
                                        val base = actors[dropTarget]
                                        actor.isAirborne = false
                                        actor.vx = 0f
                                        actor.vy = 0f
                                        actor.stackedOnIndex = dropTarget
                                        actor.stackLevel = base.stackLevel + 1
                                        actor.xPx = base.xPx
                                        sim.hop = base.sim.hop - stackSpacingY
                                        sim.squash.vel += 3.8f
                                        base.sim.squash.vel += 2.8f
                                        sim.burst(P_HEART, 2)
                                        phaseTimer = 0f
                                    }
                                }

                                if (actor.isAirborne && sim.hop >= 0f) {
                                    sim.hop = 0f
                                    if (actor.vy > 360f * d) {
                                        actor.vy = -actor.vy * 0.34f
                                        actor.vx *= 0.68f
                                        sim.squash.vel += 3.5f
                                    } else {
                                        actor.isAirborne = false
                                        actor.vx = 0f
                                        actor.vy = 0f
                                        actor.targetX = actor.xPx
                                        actor.xSway.v = actor.xPx
                                        sim.squash.vel += 3.2f
                                        sim.burst(P_SPARKLE, 2)
                                    }
                                }
                            }
                            actor.stackedOnIndex >= 0 && actor.stackedOnIndex < actors.size -> {
                                val base = actors[actor.stackedOnIndex]
                                if (base.isHeld || base.isAirborne) {
                                    actor.stackedOnIndex = -1
                                    actor.stackLevel = 0
                                    actor.isAirborne = true
                                    actor.vy = 0f
                                } else {
                                    actor.xSway.step(base.xPx, 160f, 16f, dt)
                                    actor.xPx = actor.xSway.v
                                    sim.hop = base.sim.hop - stackSpacingY
                                    sim.sleeping = base.sim.sleeping
                                    sim.trick = Trick.NONE
                                }
                            }
                            stacked -> {
                                sim.held = false
                                actor.targetX = towerCenter
                                val desiredY = idx * stackSpacingY
                                if (actor.hopProgress < 1f) {
                                    actor.hopProgress = (actor.hopProgress + dt / actor.hopDuration).coerceAtMost(1f)
                                    val p = actor.hopProgress
                                    val ease = p * p * (3f - 2f * p)
                                    actor.xPx = actor.hopStartX + (actor.targetX - actor.hopStartX) * ease
                                    actor.hopArc = kotlin.math.sin(p * PI_F) * 24f * d
                                    actor.hopEndY = desiredY
                                    sim.hop = -(actor.hopStartY + (actor.hopEndY - actor.hopStartY) * ease + actor.hopArc)
                                    sim.trick = Trick.WANDER
                                    if (p >= 1f) {
                                        sim.squash.vel += 3.2f
                                        sim.trick = Trick.NONE
                                        actor.hopStartY = desiredY
                                    }
                                } else {
                                    actor.xSway.step(actor.targetX, 140f - idx * 20f, 16f, dt)
                                    actor.xPx = if (idx == 0) actor.targetX else actor.xSway.v
                                    sim.hop = -desiredY
                                    sim.trick = Trick.NONE
                                }

                                val settledForSleep = !streaming && phaseTimer > 4.2f && actor.hopProgress >= 1f
                                sim.sleeping = settledForSleep
                                if (settledForSleep && idx == actors.lastIndex) {
                                    zEmitTimer += dt
                                    if (zEmitTimer > 1.75f) {
                                        zEmitTimer = 0f
                                        sim.burst(P_Z, 1)
                                    }
                                }
                            }
                            else -> {
                                sim.held = false
                                sim.sleeping = false
                                if (actor.hopProgress < 1f) {
                                    actor.hopProgress = (actor.hopProgress + dt / actor.hopDuration).coerceAtMost(1f)
                                    val p = actor.hopProgress
                                    actor.hopArc = kotlin.math.sin(p * PI_F) * 20f * d
                                    sim.hop = -((1f - p) * actor.hopStartY + actor.hopArc)
                                    if (p >= 1f) {
                                        actor.hopStartY = 0f
                                        sim.hop = 0f
                                        sim.squash.vel += 2.6f
                                    }
                                } else {
                                    sim.hop = 0f
                                }

                                if (abs(actor.targetX - actor.xPx) < 4f * d) {
                                    val slotFrac = when {
                                        scattered -> (0.52f + idx * 0.11f + (Random.nextFloat() - 0.5f) * 0.06f).coerceIn(0.50f, 0.92f)
                                        else -> (0.58f + idx * 0.09f + (Random.nextFloat() - 0.5f) * 0.08f).coerceIn(0.54f, 0.92f)
                                    }
                                    actor.targetX = margin + usable * slotFrac
                                }
                                val speed = (if (streaming) 56f else 32f) * d
                                val dx = actor.targetX - actor.xPx
                                if (abs(dx) > 1.5f) {
                                    val stepX = dx.coerceIn(-speed * dt, speed * dt)
                                    actor.xPx += stepX
                                    actor.facingDir = if (dx >= 0f) 1f else -1f
                                    sim.trick = Trick.WANDER
                                    if (idx == 0) actor.xSway.v = actor.xPx
                                } else {
                                    sim.trick = Trick.NONE
                                }
                                if (streaming && Random.nextFloat() < dt * 0.7f) {
                                    sim.burst(P_SPARKLE, 1)
                                }
                            }
                        }

                        sim.x = actor.xPx
                        sim.y = perchTopPx - actor.art.r * 1.18f
                        sim.squash.step(0f, 240f, 16f, dt)
                        if (!actor.isHeld && !actor.isAirborne) {
                            sim.tilt.step(if (sim.trick == Trick.WANDER) actor.facingDir * 4f else 0f, 180f, 14f, dt)
                        }

                        if (elapsed > 2.5f && Random.nextFloat() < dt * 0.45f) {
                            sim.blink = 1f
                        } else {
                            sim.blink = max(0f, sim.blink - dt * 7f)
                        }

                        for (pi in 0 until MAX_PARTICLES) {
                            if (sim.pLife[pi] > 0f) {
                                sim.pLife[pi] -= dt
                                sim.pX[pi] += (Random.nextFloat() - 0.5f) * 6f * d * dt
                                sim.pY[pi] -= 18f * d * dt
                            }
                        }
                    }
                }
                tickFrame++
            }
        }
    }

    val barHeight = 64.dp
    val barHeightPx = with(density) { barHeight.toPx() }
    val hitSize = 38.dp
    val hitSizePx = with(density) { hitSize.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .onSizeChanged { barWidthPx = it.width.toFloat() }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            tickFrame
            val w = size.width
            val h = size.height
            actors.forEach { actor ->
                val sim = actor.sim
                sim.boundsW = w
                sim.boundsH = h
                val baseX = if (actor.xPx > 0f) actor.xPx else w * 0.78f
                val groundY = perchTopPx - actor.art.r * 1.18f
                withTransform({
                    translate(baseX - w / 2f, groundY - h / 2f)
                }) {
                    drawPet(sim, actor.art, particles = false)
                }
                drawParticles(sim, actor.art, 0f, 0f)
            }
        }

        actors.forEach { actor ->
            Box(
                modifier = Modifier
                    .offset {
                        val ignored = tickFrame
                        val bw = if (barWidthPx > 0f) barWidthPx else actor.sim.boundsW
                        val safeW = if (bw > 0f) bw else 900f
                        val groundY = perchTopPx - actor.art.r * 1.18f
                        val cx = if (actor.dragBoxLocked) actor.holdAnchorX
                        else if (actor.xPx > 0f) actor.xPx else safeW * 0.78f
                        val cy = if (actor.dragBoxLocked) actor.holdAnchorY
                        else (groundY + actor.sim.hop)
                        val maxX = (safeW - hitSizePx).coerceAtLeast(0f).roundToInt()
                        val maxY = (barHeightPx - hitSizePx).coerceAtLeast(0f).roundToInt()
                        IntOffset(
                            x = (cx - hitSizePx / 2f).roundToInt().coerceIn(0, maxX),
                            y = (cy - hitSizePx / 2f).roundToInt().coerceIn(0, maxY)
                        )
                    }
                    .size(hitSize)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Antigravity companion ${actor.kind.name.lowercase()}"
                        onClick(label = "Scatter companions") {
                            scatterSeq++
                            true
                        }
                        onLongClick(label = "Open pets settings") {
                            onOpenSettings()
                            true
                        }
                    }
                    .pointerInput(actor, settings.haptics, d, perchTopPx) {
                        val touchSlop = viewConfiguration.touchSlop
                        val longPressMs = viewConfiguration.longPressTimeoutMillis
                        val tracker = VelocityTracker()

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val bw = if (barWidthPx > 0f) barWidthPx else actor.sim.boundsW
                            val safeW = if (bw > 0f) bw else 900f
                            val groundY = perchTopPx - actor.art.r * 1.18f
                            actor.holdAnchorX = if (actor.xPx > 0f) actor.xPx else safeW * 0.78f
                            actor.holdAnchorY = groundY + actor.sim.hop
                            actor.dragBoxLocked = true

                            val downTime = down.uptimeMillis
                            val downPos = down.position
                            var dragging = false
                            var lastTime = downTime
                            tracker.resetTracking()
                            tracker.addPosition(downTime, downPos)
                            actor.sim.onPress()

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        val heldMs = change.uptimeMillis - downTime
                                        if (dragging) {
                                            dragging = false
                                            val vel = tracker.calculateVelocity()
                                            actor.isHeld = false
                                            actor.sim.held = false
                                            actor.vx = vel.x.coerceIn(-2400f * d, 2400f * d)
                                            actor.vy = vel.y.coerceIn(-2000f * d, 1200f * d)
                                            actor.isAirborne = true
                                            actor.shakeFlips = 0f
                                            actor.lastDragSign = 0
                                            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } else if (heldMs >= longPressMs) {
                                            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onOpenSettings()
                                        } else {
                                            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            actors.forEach { a ->
                                                a.sim.sleeping = false
                                                a.sim.burst(P_HEART, 2)
                                                a.sim.squash.vel -= 3.5f
                                                a.stackedOnIndex = -1
                                                a.stackLevel = 0
                                                a.targetX = (safeW * (0.52f + Random.nextFloat() * 0.38f))
                                                a.hopProgress = 0f
                                                a.hopDuration = 0.34f
                                            }
                                            scatterSeq++
                                        }
                                        break
                                    }

                                    val totalMove = hypot(change.position.x - downPos.x, change.position.y - downPos.y)
                                    if (!dragging && totalMove > touchSlop) {
                                        dragging = true
                                        actor.isHeld = true
                                        actor.isAirborne = false
                                        actor.stackedOnIndex = -1
                                        actor.sim.held = true
                                        actor.sim.sleeping = false
                                        actor.shakeFlips = 0f
                                        actor.lastDragSign = 0
                                        if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    if (dragging) {
                                        val delta = change.positionChange()
                                        change.consume()
                                        val margin = 20f * d
                                        actor.xPx = (actor.xPx + delta.x).coerceIn(margin, max(margin, safeW - margin))
                                        actor.sim.hop = (actor.sim.hop + delta.y).coerceIn(-220f * d, 0f)
                                        val dtEv = ((change.uptimeMillis - lastTime) / 1000f).coerceAtLeast(0.004f)
                                        actor.vx = delta.x / dtEv
                                        lastTime = change.uptimeMillis
                                        tracker.addPosition(change.uptimeMillis, change.position)

                                        val sign = when {
                                            delta.x > 6f -> 1
                                            delta.x < -6f -> -1
                                            else -> 0
                                        }
                                        if (sign != 0 && sign != actor.lastDragSign) {
                                            if (actor.lastDragSign != 0) actor.shakeFlips += 1f
                                            actor.lastDragSign = sign
                                            if (actor.shakeFlips >= 4f) {
                                                actor.shakeFlips = 0f
                                                actor.sim.dizzy()
                                            }
                                        }
                                    }
                                }
                            } finally {
                                actor.dragBoxLocked = false
                                if (dragging) {
                                    actor.isHeld = false
                                    actor.sim.held = false
                                    actor.isAirborne = true
                                }
                            }
                        }
                    }
            )
        }
    }
}
