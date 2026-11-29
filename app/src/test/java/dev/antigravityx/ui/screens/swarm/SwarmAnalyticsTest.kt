package dev.antigravityx.ui.screens.swarm

import dev.antigravityx.model.SwarmBoardMessage
import dev.antigravityx.model.SwarmMember
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.SwarmThread
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwarmAnalyticsTest {

    private fun sampleSwarm(): SwarmSnapshot = SwarmSnapshot(
        active = true,
        swarmId = "sw-1",
        title = "LightCraft Upgrade",
        goalTitle = "5-Phase Portrait AI",
        goalLine = "Parallel implementation and verification",
        head = 4,
        totalMessages = 4,
        startedAtMs = 1_000_000L,
        updatedAtMs = 2_749_000L,
        members = persistentListOf(
            SwarmMember(name = "coordinator", role = "coordinator", state = "waiting", lastPostSeq = 1),
            SwarmMember(name = "ai-models", role = "worker", state = "working", task = "Offline AI Models", activity = "Edit anatomy.rs"),
            SwarmMember(name = "ui-studio", role = "worker", state = "waiting", task = "UI Panels", lastPostSeq = 2),
            SwarmMember(name = "verifier", role = "worker", state = "waiting", task = "Verify Build", lastPostSeq = 4),
        ),
        threads = persistentListOf(
            SwarmThread(id = "t1", title = "Tasks", tasks = persistentListOf("ai-models", "ui-studio", "verifier"), status = "moving"),
        ),
        messages = persistentListOf(
            SwarmBoardMessage(seq = 1, agent = "coordinator", text = "@all begin wave 1", time = "2026-11-27 07:30:00", timestampMs = 1_000_000L),
            SwarmBoardMessage(seq = 2, agent = "ui-studio", text = "@verifier [done] UI panels ready", time = "2026-11-27 07:45:00", timestampMs = 1_900_000L),
            SwarmBoardMessage(seq = 3, agent = "ai-models", text = "@coordinator working on shaders", time = "2026-11-27 07:50:00", timestampMs = 2_200_000L),
            SwarmBoardMessage(seq = 4, agent = "verifier", text = "@coordinator [done] Pass all checks", time = "2026-11-27 07:59:09", timestampMs = 2_749_000L),
        ),
    )

    @Test
    fun deriveSwarmSummary_classifiesStagesAndFormatsDuration() {
        val summary = deriveSwarmSummary(sampleSwarm())
        assertEquals("coordinator", summary.coordinator?.name)
        assertEquals(3, summary.workers.size)
        assertEquals(1, summary.doneTaskCount)
        assertEquals(0, summary.inReviewCount)
        assertEquals("29m 09s", summary.durationLabel)
        assertEquals(1, summary.threads.size)
        assertEquals("Moving", summary.threads[0].statusLabel)
    }

    @Test
    fun deriveSwarmSummary_marksInReviewWhenMentioningVerifierPendingReply() {
        val base = sampleSwarm()
        val pendingReview = base.copy(
            messages = persistentListOf(
                base.messages[0],
                base.messages[1],
            ),
        )
        val summary = deriveSwarmSummary(pendingReview)
        assertEquals(1, summary.inReviewCount)
        assertEquals(0, summary.doneTaskCount)
    }

    @Test
    fun computeGraphFrame_tracksHiveBucketsAndMentionEdgesOverReplay() {
        val swarm = sampleSwarm()
        val frame0 = computeGraphFrame(swarm, 0)
        assertEquals(0, frame0.doneTasks)
        assertEquals(3, frame0.workingMembers.size)
        assertTrue(frame0.coordinatorHasMessage)

        val frameLast = computeGraphFrame(swarm, 3)
        assertEquals(2, frameLast.doneTasks)
        assertEquals(1, frameLast.workingMembers.size)
        assertEquals("ai-models", frameLast.workingMembers[0].name)
        assertTrue(frameLast.mentionEdges.any { it.from == "verifier" && it.to == "coordinator" && it.isLatest })
    }

    @Test
    fun extractRecipientsAndTime_stripSelfAndFormat12HourClock() {
        val msg = SwarmBoardMessage(
            seq = 5,
            agent = "ai-models",
            text = "@ai-models @verifier @coordinator check this",
            time = "2026-11-27 15:04:12",
        )
        assertEquals(listOf("verifier", "coordinator"), extractRecipients(msg))
        assertEquals("3:04 PM", formatShortBoardTime(msg.time))
    }
}
