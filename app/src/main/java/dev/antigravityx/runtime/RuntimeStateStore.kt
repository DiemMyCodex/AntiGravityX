package dev.antigravityx.runtime

import android.content.Context
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

object RuntimeStateStore {
    private const val LEGACY_PREFS_NAME: String = "agx_prefs"
    private const val LEGACY_KEY_HOLD_WAKE_LOCK: String = "hold_wake_lock"
    private val ioLock = Any()

    fun read(file: File): RuntimeSnapshot? = synchronized(ioLock) {
        runCatching {
            if (!file.exists() || !file.isFile) return@runCatching null
            val raw = file.readText(StandardCharsets.UTF_8)
            RuntimeIpcContract.decodeSnapshot(raw)
        }.getOrNull()
    }

    fun read(context: Context): RuntimeSnapshot? = read(AgxPaths.runtimeStateFile(context))

    fun write(file: File, snapshot: RuntimeSnapshot) {
        synchronized(ioLock) {
            runCatching {
                file.parentFile?.mkdirs()
                val encoded = RuntimeIpcContract.encodeSnapshot(snapshot)
                val tmp = File(file.parentFile, "${file.name}.${UUID.randomUUID()}.tmp")
                tmp.writeText(encoded, StandardCharsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(encoded, StandardCharsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    fun write(context: Context, snapshot: RuntimeSnapshot) {
        write(AgxPaths.runtimeStateFile(context), snapshot)
    }

    fun readHoldWakeLockPref(context: Context): Boolean {
        val stored = read(context)
        if (stored != null) {
            return stored.holdWakeLockPref
        }
        return runCatching {
            context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(LEGACY_KEY_HOLD_WAKE_LOCK, false)
        }.getOrDefault(false)
    }

    fun writeHoldWakeLockPref(context: Context, enabled: Boolean) {
        val existing = read(context)
        val next = (existing ?: RuntimeSnapshot()).copy(
            wakeLockHeld = enabled,
            holdWakeLockPref = enabled,
            updatedAtMs = System.currentTimeMillis(),
        )
        write(context, next)
    }
}
