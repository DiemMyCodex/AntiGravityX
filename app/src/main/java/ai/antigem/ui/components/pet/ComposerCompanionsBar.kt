package ai.antigem.ui.components.pet

import ai.antigem.ui.components.rememberReduceMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private class CompanionActor(
    val kind: PetKind,
    val sim: PetSim,
    val art: PetArt
) {
    var xPx = 0f
    var targetX = 0f
    var stackLevel = 0
    var hopArc = 0f
    var hopProgress = 1f
    var hopDuration = 0.45f
    var hopStartX = 0f
    var hopStartY = 0f
    var hopEndY = 0f
    val xSway = Spring1()
    var facingDir = 1f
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
    val d = density.density * 0.44f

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
                stackLevel = if (idx == 0) 0 else idx
            }
        }
    }

    var tickFrame by remember { mutableLongStateOf(0L) }
    var scatterSeq by remember { mutableLongStateOf(0L) }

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
        var towerXFraction = 0.72f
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
                phaseTimer += dt

                if (scatterSeq != lastScatter) {
                    lastScatter = scatterSeq
                    stacked = false
                    scattered = true
                    phaseTimer = 0f
                }

                val streaming = actors.firstOrNull()?.sim?.agentWorking == true
                if (streaming) {
                    if (stacked) {
                        stacked = false
                        scattered = true
                        phaseTimer = 0f
                    }
                } else if (!stacked && phaseTimer > 6.5f) {
                    stacked = true
                    scattered = false
                    phaseTimer = 0f
                    towerXFraction = 0.62f + Random.nextFloat() * 0.20f
                    actors.forEachIndexed { idx, actor ->
                        actor.stackLevel = idx
                        actor.hopProgress = 0f
                        actor.hopDuration = 0.38f + idx * 0.12f
                        actor.hopStartX = actor.xPx
                        actor.sim.sleeping = false
                    }
                } else if (stacked && phaseTimer > 18f) {
                    stacked = false
                    phaseTimer = 0f
                    actors.forEach { actor ->
                        actor.stackLevel = 0
                        actor.sim.sleeping = false
                        actor.hopProgress = 0f
                        actor.hopDuration = 0.42f
                        actor.hopStartX = actor.xPx
                    }
                }

                val width = actors.firstOrNull()?.sim?.boundsW ?: 0f
                if (width > 0f) {
                    val margin = 24f * d
                    val usable = max(margin * 2f, width - margin * 2f)
                    val towerCenter = margin + usable * towerXFraction
                    val stackSpacingY = 23.5f * d

                    actors.forEachIndexed { idx, actor ->
                        val sim = actor.sim
                        sim.time = elapsed
                        sim.animT += dt

                        if (actor.xPx <= 0f) {
                            actor.xPx = margin + usable * (0.48f + idx * 0.12f)
                            actor.targetX = actor.xPx
                        }

                        if (stacked) {
                            actor.targetX = towerCenter
                            val desiredY = idx * stackSpacingY
                            if (actor.hopProgress < 1f) {
                                actor.hopProgress = (actor.hopProgress + dt / actor.hopDuration).coerceAtMost(1f)
                                val p = actor.hopProgress
                                val ease = p * p * (3f - 2f * p)
                                actor.xPx = actor.hopStartX + (actor.targetX - actor.hopStartX) * ease
                                actor.hopArc = sin(p * PI_F) * 24f * d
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
                        } else {
                            sim.sleeping = false
                            if (actor.hopProgress < 1f) {
                                actor.hopProgress = (actor.hopProgress + dt / actor.hopDuration).coerceAtMost(1f)
                                val p = actor.hopProgress
                                actor.hopArc = sin(p * PI_F) * 20f * d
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
                                    scattered -> (0.14f + idx * 0.23f + (Random.nextFloat() - 0.5f) * 0.08f).coerceIn(0.10f, 0.90f)
                                    else -> (0.35f + idx * 0.16f + (Random.nextFloat() - 0.5f) * 0.14f).coerceIn(0.12f, 0.90f)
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

                        sim.x = actor.xPx
                        sim.y = sim.boundsH - 13f * d
                        sim.squash.step(0f, 240f, 16f, dt)
                        sim.tilt.step(if (sim.trick == Trick.WANDER) actor.facingDir * 4f else 0f, 180f, 14f, dt)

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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .semantics {
                role = Role.Button
                contentDescription = "Antigravity companions"
                onClick(label = "Scatter companions") {
                    scatterSeq++
                    true
                }
                onLongClick(label = "Open pets settings") {
                    onOpenSettings()
                    true
                }
            }
            .pointerInput(actors, settings.haptics) {
                detectTapGestures(
                    onTap = {
                        if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        actors.forEach { a ->
                            a.sim.sleeping = false
                            a.sim.burst(P_HEART, 2)
                            a.sim.squash.vel -= 3.5f
                            a.targetX = (a.sim.boundsW * (0.15f + Random.nextFloat() * 0.72f))
                            a.hopProgress = 0f
                            a.hopDuration = 0.34f
                        }
                        scatterSeq++
                    },
                    onLongPress = {
                        if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenSettings()
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            tickFrame
            val w = size.width
            val h = size.height
            actors.forEach { actor ->
                val sim = actor.sim
                sim.boundsW = w
                sim.boundsH = h
                val baseX = if (actor.xPx > 0f) actor.xPx else w * 0.7f
                val groundY = h - 13f * d
                withTransform({
                    translate(baseX - w / 2f, groundY - h / 2f)
                }) {
                    drawPet(sim, actor.art, particles = false)
                }
                drawParticles(sim, actor.art, 0f, 0f)
            }
        }
    }
}
