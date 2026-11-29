package dev.antigravityx.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RuntimeIpcContractTest {

    @Test
    fun encodeAndDecodeSnapshot_roundTripsAllDaemonStates() {
        val samples = listOf(
            RuntimeSnapshot(
                daemonState = DaemonState.Stopped,
                activePort = 47292,
                wakeLockHeld = false,
                holdWakeLockPref = false,
                updatedAtMs = 1000L,
            ),
            RuntimeSnapshot(
                daemonState = DaemonState.Starting,
                activePort = 47293,
                wakeLockHeld = true,
                holdWakeLockPref = true,
                updatedAtMs = 2000L,
            ),
            RuntimeSnapshot(
                daemonState = DaemonState.Running(pid = 18373L),
                activePort = 47295,
                wakeLockHeld = true,
                holdWakeLockPref = false,
                updatedAtMs = 3000L,
            ),
            RuntimeSnapshot(
                daemonState = DaemonState.Running(pid = null),
                activePort = 47296,
                wakeLockHeld = false,
                holdWakeLockPref = false,
                updatedAtMs = 4000L,
            ),
            RuntimeSnapshot(
                daemonState = DaemonState.Error("PRoot exited (code 137)"),
                activePort = 47292,
                wakeLockHeld = false,
                holdWakeLockPref = true,
                updatedAtMs = 5000L,
            ),
        )

        for (sample in samples) {
            val encoded = RuntimeIpcContract.encodeSnapshot(sample)
            val decoded = RuntimeIpcContract.decodeSnapshot(encoded)
            assertNotNull(decoded)
            assertEquals(sample, decoded)
        }
    }

    @Test
    fun decodeSnapshot_rejectsInvalidJsonAndClampsBadPort() {
        assertNull(RuntimeIpcContract.decodeSnapshot(""))
        assertNull(RuntimeIpcContract.decodeSnapshot("{invalid"))
        assertNull(RuntimeIpcContract.decodeSnapshot("""{"state":"unknown"}"""))

        val clamped = RuntimeIpcContract.decodeSnapshot(
            """{"state":"running","pid":42,"port":99999,"wakeLockHeld":true,"holdWakeLockPref":true,"updatedAtMs":10}""",
        )
        assertNotNull(clamped)
        assertEquals(ProotCommandBuilder.DEFAULT_BRIDGE_PORT, clamped!!.activePort)
        assertEquals(DaemonState.Running(42L), clamped.daemonState)
        assertTrue(clamped.wakeLockHeld)
        assertTrue(clamped.holdWakeLockPref)
    }

    @Test
    fun runtimeStateStore_writesAndReadsAtomically() {
        val tempDir = Files.createTempDirectory("agx-runtime-store-test").toFile()
        try {
            val file = File(tempDir, "nested/runtime-state.json")
            assertNull(RuntimeStateStore.read(file))

            val first = RuntimeSnapshot(
                daemonState = DaemonState.Running(pid = 777L),
                activePort = 48001,
                wakeLockHeld = true,
                holdWakeLockPref = true,
                updatedAtMs = 123456L,
            )
            RuntimeStateStore.write(file, first)
            assertEquals(first, RuntimeStateStore.read(file))

            val second = RuntimeSnapshot(
                daemonState = DaemonState.Stopped,
                activePort = 48001,
                wakeLockHeld = false,
                holdWakeLockPref = true,
                updatedAtMs = 123999L,
            )
            RuntimeStateStore.write(file, second)
            assertEquals(second, RuntimeStateStore.read(file))
            assertFalse(tempDir.walkTopDown().any { it.name.endsWith(".tmp") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun runtimeClient_applySnapshotUpdatesStateFlows() {
        val snapshot = RuntimeSnapshot(
            daemonState = DaemonState.Running(pid = 9001L),
            activePort = 47310,
            wakeLockHeld = true,
            holdWakeLockPref = true,
            updatedAtMs = 999L,
        )
        AgxRuntimeClient.applySnapshot(snapshot)
        assertEquals(DaemonState.Running(9001L), AgxRuntimeClient.daemonState.value)
        assertEquals(47310, AgxRuntimeClient.activePort.value)
        assertTrue(AgxRuntimeClient.wakeLockHeld.value)

        AgxRuntimeClient.applySnapshot(
            RuntimeSnapshot(
                daemonState = DaemonState.Stopped,
                activePort = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
                wakeLockHeld = false,
                holdWakeLockPref = false,
                updatedAtMs = 1000L,
            ),
        )
        assertEquals(DaemonState.Stopped, AgxRuntimeClient.daemonState.value)
        assertEquals(ProotCommandBuilder.DEFAULT_BRIDGE_PORT, AgxRuntimeClient.activePort.value)
        assertFalse(AgxRuntimeClient.wakeLockHeld.value)
    }
}
