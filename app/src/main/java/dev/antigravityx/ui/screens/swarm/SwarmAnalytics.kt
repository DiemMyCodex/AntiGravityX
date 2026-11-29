package dev.antigravityx.ui.screens.swarm

import androidx.compose.runtime.Immutable
import dev.antigravityx.model.SwarmBoardMessage
import dev.antigravityx.model.SwarmMember
import dev.antigravityx.model.SwarmSnapshot
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

@Immutable
enum class SwarmTaskStage {
    WORKING,
    IN_REVIEW,
    DONE,
    RESTING,
    STOPPED,
    KILLED,
}

@Immutable
data class SwarmTaskSummary(
    val member: SwarmMember,
    val title: String,
    val stage: SwarmTaskStage,
    val activity: String,
    val isCoordinator: Boolean,
)

@Immutable
data class SwarmThreadSummary(
    val id: String,
    val title: String,
    val goal: String,
    val statusLabel: String,
    val tasks: ImmutableList<SwarmTaskSummary>,
    val doneCount: Int,
    val totalCount: Int,
)

@Immutable
data class SwarmSummary(
    val runningTasks: ImmutableList<SwarmTaskSummary>,
    val threads: ImmutableList<SwarmThreadSummary>,
    val coordinator: SwarmMember?,
    val workers: ImmutableList<SwarmMember>,
    val doneTaskCount: Int,
    val totalTaskCount: Int,
    val inReviewCount: Int,
    val openThreadCount: Int,
    val durationLabel: String,
)

@Immutable
data class SwarmMentionEdge(
    val from: String,
    val to: String,
    val count: Int,
    val isLatest: Boolean,
    val isWaitingOn: Boolean,
)

@Immutable
data class SwarmGraphFrame(
    val messageIndex: Int,
    val totalMessages: Int,
    val currentMessage: SwarmBoardMessage?,
    val doneTasks: Int,
    val totalTasks: Int,
    val workingMembers: ImmutableList<SwarmMember>,
    val doneMembers: ImmutableList<SwarmMember>,
    val restingMembers: ImmutableList<SwarmMember>,
    val mentionEdges: ImmutableList<SwarmMentionEdge>,
    val latestRecipients: ImmutableList<String>,
    val coordinatorHasMessage: Boolean,
    val activeBucketTarget: String?,
    val sourceBucket: String? = null,
)

private val MENTION_HANDLE_REGEX = Regex("@([A-Za-z0-9_#-]+)")
private val TIME_HMS_REGEX = Regex("(\\d{2}):(\\d{2}):(\\d{2})")
private val CODE_FENCE_MARKER_REGEX = Regex("```[A-Za-z0-9_-]*")
private val LEADING_BLOCK_PREFIX_REGEX = Regex("^(?:#{1,6}\\s+|>+\\s+|[-*]\\s+|\\d+\\.\\s+)")

internal fun isCoordinatorMember(member: SwarmMember): Boolean =
    member.role.equals("coordinator", ignoreCase = true) ||
        member.name.equals("coordinator", ignoreCase = true)

internal fun isUtilityMonitorMember(
    member: SwarmMember,
    swarm: SwarmSnapshot,
): Boolean {
    if (isCoordinatorMember(member)) return false
    val nameLower = member.name.trim().lowercase()
    val isMonitorIdentity = member.role.equals("monitor", ignoreCase = true) ||
        nameLower == "monitor" ||
        nameLower.startsWith("monitor-") ||
        nameLower.endsWith("-monitor")
    if (!isMonitorIdentity) return false
    if (swarm.threads.isEmpty()) return true
    val trackedTasks = swarm.threads
        .flatMap { it.tasks }
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()
    if (trackedTasks.isEmpty()) return true
    return nameLower !in trackedTasks
}

internal fun formatBoardPreviewMarkdown(
    raw: String,
    maxChars: Int = 180,
): String {
    val withoutFences = raw.replace(CODE_FENCE_MARKER_REGEX, " ")
    var collapsed = withoutFences
        .replace(Regex("\\s+"), " ")
        .trim()
        .replace(LEADING_BLOCK_PREFIX_REGEX, "")
        .trim()
    if (collapsed.isEmpty()) return ""
    if (collapsed.length > maxChars) {
        var cut = maxChars
        val lastSpace = collapsed.lastIndexOf(' ', startIndex = maxChars)
        if (lastSpace > maxChars / 2) {
            cut = lastSpace
        }
        var prefix = collapsed.substring(0, cut).trimEnd()
        if (prefix.count { it == '`' } % 2 != 0) {
            val closeIdx = collapsed.indexOf('`', startIndex = prefix.length)
            if (closeIdx in prefix.length..(maxChars + 28)) {
                prefix = collapsed.substring(0, closeIdx + 1)
            } else {
                val lastTick = prefix.lastIndexOf('`')
                if (lastTick >= 0) {
                    prefix = prefix.removeRange(lastTick, lastTick + 1)
                }
            }
        }
        collapsed = "$prefix..."
    }
    if (collapsed.count { it == '`' } % 2 != 0) {
        val lastTick = collapsed.lastIndexOf('`')
        if (lastTick >= 0) {
            collapsed = collapsed.removeRange(lastTick, lastTick + 1)
        }
    }
    return collapsed
}

internal fun extractRecipients(msg: SwarmBoardMessage): ImmutableList<String> {
    val selfLower = msg.agent.trim().lowercase()
    val seen = LinkedHashSet<String>()
    val out = ArrayList<String>()
    val source = if (msg.mentions.isNotEmpty()) {
        msg.mentions
    } else {
        MENTION_HANDLE_REGEX.findAll(msg.text).map { it.groupValues[1] }.toList()
    }
    for (raw in source) {
        val cleaned = raw.trim().removePrefix("@")
        val lower = cleaned.lowercase()
        if (cleaned.isEmpty() || lower == selfLower || !seen.add(lower)) continue
        out.add(cleaned)
    }
    return out.toImmutableList()
}

internal fun formatShortBoardTime(rawTime: String): String {
    val trimmed = rawTime.trim()
    if (trimmed.isEmpty()) return ""
    val hms = TIME_HMS_REGEX.find(trimmed) ?: return trimmed.takeLast(8)
    val hour24 = hms.groupValues[1].toIntOrNull() ?: return trimmed.takeLast(8)
    val min = hms.groupValues[2]
    val suffix = if (hour24 >= 12) "PM" else "AM"
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return "$hour12:$min $suffix"
}

internal fun parseTimestampMsFallback(msg: SwarmBoardMessage): Long {
    if (msg.timestampMs > 0L) return msg.timestampMs
    val raw = msg.time.trim()
    if (raw.isEmpty()) return 0L
    val formats = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss")
    for (pattern in formats) {
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.US).parse(raw.take(19))?.time
        }.getOrNull()
        if (parsed != null && parsed > 0L) return parsed
    }
    val hms = TIME_HMS_REGEX.find(raw) ?: return 0L
    val h = hms.groupValues[1].toLongOrNull() ?: 0L
    val m = hms.groupValues[2].toLongOrNull() ?: 0L
    val s = hms.groupValues[3].toLongOrNull() ?: 0L
    return ((h * 3600L) + (m * 60L) + s) * 1000L
}

internal fun formatSwarmDuration(swarm: SwarmSnapshot): String {
    val startMs = if (swarm.startedAtMs > 0L) {
        swarm.startedAtMs
    } else {
        swarm.messages.firstOrNull()?.let(::parseTimestampMsFallback) ?: 0L
    }
    val endMs = if (swarm.updatedAtMs > 0L) {
        swarm.updatedAtMs
    } else {
        swarm.messages.lastOrNull()?.let(::parseTimestampMsFallback) ?: 0L
    }
    if (startMs <= 0L || endMs <= startMs) return ""
    val totalSec = abs(endMs - startMs) / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return when {
        hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, mins)
        mins > 0L -> String.format(Locale.US, "%dm %02ds", mins, secs)
        else -> "${secs}s"
    }
}

internal fun resolveMemberStage(
    member: SwarmMember,
    messages: List<SwarmBoardMessage>,
): SwarmTaskStage {
    if (member.killed || member.state.equals("killed", ignoreCase = true)) return SwarmTaskStage.KILLED
    if (member.state.equals("stopped", ignoreCase = true)) return SwarmTaskStage.STOPPED
    if (member.state.equals("working", ignoreCase = true)) return SwarmTaskStage.WORKING

    val statusLower = member.status.trim().lowercase()
    if ("review" in statusLower) return SwarmTaskStage.IN_REVIEW
    if ("done" in statusLower || "complete" in statusLower) return SwarmTaskStage.DONE

    val memberKey = member.name.lowercase()
    val lastOwnIdx = messages.indexOfLast { it.agent.equals(member.name, ignoreCase = true) }
    if (lastOwnIdx >= 0) {
        val lastOwn = messages[lastOwnIdx]
        val laterBriefIdx = messages.indexOfLast { msg ->
            msg.seq > lastOwn.seq &&
                !msg.agent.equals(member.name, ignoreCase = true) &&
                (extractRecipients(msg).any { it.equals(memberKey, ignoreCase = true) || it.equals("all", ignoreCase = true) })
        }
        val markedDone = lastOwn.text.contains("[done]", ignoreCase = true) ||
            lastOwn.kind.equals("done", ignoreCase = true)
        if (markedDone && laterBriefIdx < 0) {
            val recipients = extractRecipients(lastOwn)
            val mentionsVerifier = recipients.any { it.contains("verifier", ignoreCase = true) }
            val verifierRepliedLater = mentionsVerifier && messages.any { msg ->
                msg.seq > lastOwn.seq && msg.agent.contains("verifier", ignoreCase = true)
            }
            return if (mentionsVerifier && !verifierRepliedLater) {
                SwarmTaskStage.IN_REVIEW
            } else {
                SwarmTaskStage.DONE
            }
        }
        if (lastOwn.text.contains("review", ignoreCase = true) && laterBriefIdx < 0) {
            return SwarmTaskStage.IN_REVIEW
        }
    }
    return SwarmTaskStage.RESTING
}

internal fun deriveSwarmSummary(swarm: SwarmSnapshot): SwarmSummary {
    val coordinator = swarm.members.firstOrNull(::isCoordinatorMember)
    val workers = swarm.members.filterNot(::isCoordinatorMember).toImmutableList()
    val taskWorkers = workers.filterNot { isUtilityMonitorMember(it, swarm) }

    val stageByName = LinkedHashMap<String, SwarmTaskStage>()
    val memberByLower = LinkedHashMap<String, SwarmMember>()
    for (member in swarm.members) {
        memberByLower[member.name.lowercase()] = member
        stageByName[member.name.lowercase()] = resolveMemberStage(member, swarm.messages)
    }

    fun toTaskSummary(member: SwarmMember): SwarmTaskSummary {
        val stage = stageByName[member.name.lowercase()] ?: SwarmTaskStage.RESTING
        val title = member.task.ifBlank { "@${member.name}" }
        val activity = member.activity.ifBlank { member.lastPostPreview }
        return SwarmTaskSummary(
            member = member,
            title = title,
            stage = stage,
            activity = activity,
            isCoordinator = isCoordinatorMember(member),
        )
    }

    val workerTasks = taskWorkers.map(::toTaskSummary)
    val runningList = workerTasks.filter {
        it.stage == SwarmTaskStage.WORKING || it.stage == SwarmTaskStage.IN_REVIEW
    }.ifEmpty {
        workerTasks.filter { it.stage != SwarmTaskStage.KILLED }
    }.toImmutableList()

    val threads = if (swarm.threads.isNotEmpty()) {
        swarm.threads.map { thread ->
            val matchedTasks = thread.tasks.mapNotNull { name ->
                memberByLower[name.lowercase()]?.let(::toTaskSummary)
            }.toImmutableList()
            val done = matchedTasks.count { it.stage == SwarmTaskStage.DONE }
            val total = if (matchedTasks.isNotEmpty()) matchedTasks.size else thread.tasks.size
            val statusLabel = when {
                thread.status.isNotBlank() -> thread.status.replaceFirstChar { it.uppercase() }
                total > 0 && done >= total -> "Done"
                matchedTasks.any { it.stage == SwarmTaskStage.WORKING } -> "Moving"
                else -> "Open"
            }
            SwarmThreadSummary(
                id = thread.id.ifBlank { thread.title },
                title = thread.title.ifBlank { "Tasks" },
                goal = thread.goal,
                statusLabel = statusLabel,
                tasks = matchedTasks,
                doneCount = done,
                totalCount = total,
            )
        }.toImmutableList()
    } else if (workerTasks.isNotEmpty()) {
        val done = workerTasks.count { it.stage == SwarmTaskStage.DONE }
        val statusLabel = when {
            done >= workerTasks.size -> "Done"
            workerTasks.any { it.stage == SwarmTaskStage.WORKING } -> "Moving"
            else -> "Open"
        }
        persistentListOf(
            SwarmThreadSummary(
                id = "default_tasks",
                title = "Tasks",
                goal = swarm.goalLine,
                statusLabel = statusLabel,
                tasks = workerTasks.toImmutableList(),
                doneCount = done,
                totalCount = workerTasks.size,
            ),
        )
    } else {
        persistentListOf()
    }

    val doneCount = workerTasks.count { it.stage == SwarmTaskStage.DONE }
    val inReviewCount = workerTasks.count { it.stage == SwarmTaskStage.IN_REVIEW }
    val openThreads = threads.count { !it.statusLabel.equals("Done", ignoreCase = true) }

    return SwarmSummary(
        runningTasks = runningList,
        threads = threads,
        coordinator = coordinator,
        workers = workers,
        doneTaskCount = doneCount,
        totalTaskCount = workerTasks.size,
        inReviewCount = inReviewCount,
        openThreadCount = openThreads,
        durationLabel = formatSwarmDuration(swarm),
    )
}

internal fun computeGraphFrame(
    swarm: SwarmSnapshot,
    messageIndex: Int,
): SwarmGraphFrame {
    val workers = swarm.members.filterNot {
        isCoordinatorMember(it) || isUtilityMonitorMember(it, swarm)
    }
    val totalTasks = workers.size
    val msgs = swarm.messages

    if (msgs.isEmpty()) {
        val working = ArrayList<SwarmMember>()
        val done = ArrayList<SwarmMember>()
        val resting = ArrayList<SwarmMember>()
        for (w in workers) {
            when (resolveMemberStage(w, emptyList())) {
                SwarmTaskStage.WORKING -> working.add(w)
                SwarmTaskStage.DONE -> done.add(w)
                SwarmTaskStage.KILLED -> Unit
                else -> resting.add(w)
            }
        }
        return SwarmGraphFrame(
            messageIndex = 0,
            totalMessages = 0,
            currentMessage = null,
            doneTasks = done.size,
            totalTasks = totalTasks,
            workingMembers = working.toImmutableList(),
            doneMembers = done.toImmutableList(),
            restingMembers = resting.toImmutableList(),
            mentionEdges = persistentListOf(),
            latestRecipients = persistentListOf(),
            coordinatorHasMessage = false,
            activeBucketTarget = null,
            sourceBucket = null,
        )
    }

    val clampedIdx = messageIndex.coerceIn(0, msgs.lastIndex)
    val slice = msgs.subList(0, clampedIdx + 1)
    val workerBuckets = LinkedHashMap<String, String>()
    for (w in workers) {
        if (!w.killed) workerBuckets[w.name.lowercase()] = "resting"
    }

    val mentionCounts = LinkedHashMap<Pair<String, String>, Int>()
    val pendingReply = LinkedHashSet<Pair<String, String>>()
    val memberLowerNames = swarm.members.map { it.name.lowercase() }.toSet()
    val coordinatorNames = swarm.members
        .filter(::isCoordinatorMember)
        .map { it.name.trim().lowercase() }
        .toSet() + "coordinator"

    for (msg in slice) {
        val sender = msg.agent.trim().lowercase()
        val recipients = extractRecipients(msg).map { it.lowercase() }
        if (sender in workerBuckets) {
            if (msg.text.contains("[done]", ignoreCase = true) || msg.kind.equals("done", ignoreCase = true)) {
                workerBuckets[sender] = "done"
            } else {
                workerBuckets[sender] = "working"
            }
        }
        for (target in recipients) {
            pendingReply.remove(target to sender)
            if (target == "all") {
                for (wKey in workerBuckets.keys) {
                    if (wKey != sender && workerBuckets[wKey] != "done") {
                        workerBuckets[wKey] = "working"
                    }
                    val edgeKey = sender to wKey
                    mentionCounts[edgeKey] = (mentionCounts[edgeKey] ?: 0) + 1
                    pendingReply.add(edgeKey)
                }
            } else if (target in memberLowerNames) {
                if (target in workerBuckets && sender in coordinatorNames) {
                    workerBuckets[target] = "working"
                }
                val edgeKey = sender to target
                mentionCounts[edgeKey] = (mentionCounts[edgeKey] ?: 0) + 1
                pendingReply.add(edgeKey)
            }
        }
    }

    val isLiveTip = clampedIdx == msgs.lastIndex
    if (isLiveTip) {
        for (w in workers) {
            if (w.killed) continue
            val key = w.name.lowercase()
            when (resolveMemberStage(w, slice)) {
                SwarmTaskStage.WORKING -> workerBuckets[key] = "working"
                SwarmTaskStage.DONE -> workerBuckets[key] = "done"
                SwarmTaskStage.IN_REVIEW, SwarmTaskStage.RESTING, SwarmTaskStage.STOPPED -> workerBuckets[key] = "resting"
                SwarmTaskStage.KILLED -> workerBuckets.remove(key)
            }
        }
    }

    val workingList = ArrayList<SwarmMember>()
    val doneList = ArrayList<SwarmMember>()
    val restingList = ArrayList<SwarmMember>()
    for (w in workers) {
        when (workerBuckets[w.name.lowercase()]) {
            "working" -> workingList.add(w)
            "done" -> doneList.add(w)
            "resting" -> restingList.add(w)
        }
    }

    val currentMsg = msgs[clampedIdx]
    val latestSender = currentMsg.agent.trim().lowercase()
    val latestRecips = extractRecipients(currentMsg)
    val latestRecipLowers = latestRecips.map { it.lowercase() }.toSet()

    val edges = mentionCounts.entries.map { (pair, count) ->
        val (from, to) = pair
        val isLatest = from == latestSender && (to in latestRecipLowers || "all" in latestRecipLowers)
        SwarmMentionEdge(
            from = from,
            to = to,
            count = count,
            isLatest = isLatest,
            isWaitingOn = pair in pendingReply,
        )
    }.toImmutableList()

    fun bucketFor(agentLower: String): String? = when {
        agentLower in coordinatorNames -> "coordinator"
        agentLower in workerBuckets -> workerBuckets[agentLower]
        else -> null
    }

    val sourceBucket = bucketFor(latestSender)
    val activeBucket = when {
        "all" in latestRecipLowers -> when {
            sourceBucket != "coordinator" -> "coordinator"
            workingList.isNotEmpty() -> "working"
            restingList.isNotEmpty() -> "resting"
            doneList.isNotEmpty() -> "done"
            else -> "working"
        }
        else -> latestRecipLowers.firstNotNullOfOrNull(::bucketFor)
    }

    return SwarmGraphFrame(
        messageIndex = clampedIdx,
        totalMessages = msgs.size,
        currentMessage = currentMsg,
        doneTasks = doneList.size,
        totalTasks = totalTasks,
        workingMembers = workingList.toImmutableList(),
        doneMembers = doneList.toImmutableList(),
        restingMembers = restingList.toImmutableList(),
        mentionEdges = edges,
        latestRecipients = latestRecips,
        coordinatorHasMessage = sourceBucket == "coordinator" || activeBucket == "coordinator",
        activeBucketTarget = activeBucket,
        sourceBucket = sourceBucket,
    )
}
