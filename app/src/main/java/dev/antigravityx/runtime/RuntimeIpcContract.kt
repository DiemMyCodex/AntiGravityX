package dev.antigravityx.runtime

import android.os.Bundle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class RuntimeSnapshot(
    val daemonState: DaemonState = DaemonState.Stopped,
    val activePort: Int = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
    val wakeLockHeld: Boolean = false,
    val holdWakeLockPref: Boolean = false,
    val updatedAtMs: Long = 0L,
)

object RuntimeIpcContract {
    const val MSG_REGISTER_CLIENT: Int = 1
    const val MSG_UNREGISTER_CLIENT: Int = 2
    const val MSG_STATE_SNAPSHOT: Int = 3
    const val MSG_SET_WAKE_LOCK: Int = 4
    const val MSG_SET_TURN_ACTIVE: Int = 5

    const val EXTRA_SNAPSHOT_JSON: String = "snapshot_json"

    private const val STATE_STOPPED: String = "stopped"
    private const val STATE_STARTING: String = "starting"
    private const val STATE_RUNNING: String = "running"
    private const val STATE_ERROR: String = "error"

    fun encodeSnapshot(snapshot: RuntimeSnapshot): String {
        val stateType = when (snapshot.daemonState) {
            DaemonState.Stopped -> STATE_STOPPED
            DaemonState.Starting -> STATE_STARTING
            is DaemonState.Running -> STATE_RUNNING
            is DaemonState.Error -> STATE_ERROR
        }
        val pid = (snapshot.daemonState as? DaemonState.Running)?.pid
        val error = (snapshot.daemonState as? DaemonState.Error)?.message
        val obj = buildJsonObject {
            put("state", stateType)
            if (pid != null) {
                put("pid", pid)
            }
            if (error != null) {
                put("error", error)
            }
            put("port", snapshot.activePort)
            put("wakeLockHeld", snapshot.wakeLockHeld)
            put("holdWakeLockPref", snapshot.holdWakeLockPref)
            put("updatedAtMs", snapshot.updatedAtMs)
        }
        return obj.toString()
    }

    fun decodeSnapshot(raw: String): RuntimeSnapshot? = runCatching {
        if (raw.isBlank()) return@runCatching null
        val obj = Json.parseToJsonElement(raw).jsonObject
        val stateName = obj["state"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.contentOrNull
            ?: return@runCatching null
        val pid = obj["pid"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.longOrNull
        val error = obj["error"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.contentOrNull.orEmpty()
        val daemonState = when (stateName) {
            STATE_STOPPED -> DaemonState.Stopped
            STATE_STARTING -> DaemonState.Starting
            STATE_RUNNING -> DaemonState.Running(pid)
            STATE_ERROR -> DaemonState.Error(error)
            else -> return@runCatching null
        }
        val rawPort = obj["port"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.intOrNull
            ?: ProotCommandBuilder.DEFAULT_BRIDGE_PORT
        val port = if (rawPort in 1..65535) rawPort else ProotCommandBuilder.DEFAULT_BRIDGE_PORT
        val wakeLockHeld = obj["wakeLockHeld"]
            ?.let { it as? kotlinx.serialization.json.JsonPrimitive }
            ?.booleanOrNull
            ?: false
        val holdWakeLockPref = obj["holdWakeLockPref"]
            ?.let { it as? kotlinx.serialization.json.JsonPrimitive }
            ?.booleanOrNull
            ?: wakeLockHeld
        val updatedAtMs = obj["updatedAtMs"]
            ?.let { it as? kotlinx.serialization.json.JsonPrimitive }
            ?.longOrNull
            ?: 0L
        RuntimeSnapshot(
            daemonState = daemonState,
            activePort = port,
            wakeLockHeld = wakeLockHeld,
            holdWakeLockPref = holdWakeLockPref,
            updatedAtMs = updatedAtMs,
        )
    }.getOrNull()

    fun snapshotToBundle(snapshot: RuntimeSnapshot): Bundle = Bundle().apply {
        putString(EXTRA_SNAPSHOT_JSON, encodeSnapshot(snapshot))
    }

    fun bundleToSnapshot(bundle: Bundle?): RuntimeSnapshot? {
        val raw = bundle?.getString(EXTRA_SNAPSHOT_JSON) ?: return null
        return decodeSnapshot(raw)
    }
}
