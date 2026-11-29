package dev.antigravityx.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

class ProotCommandBuilderTest {

    @Test
    fun buildBridgeSpec_setsExpectedHostEnvAndProotCommand() {
        val nativeLibDir = "/data/app/~~abc/dev.antigravityx/lib/arm64"
        val rootfsDir = File("/data/user/0/dev.antigravityx/files/rootfs")
        val workspacesDir = File("/storage/emulated/0/Documents/AntigravityX/workspaces")
        val bridgeDir = File("/data/user/0/dev.antigravityx/files/bridge")
        val prootTmpDir = File("/data/user/0/dev.antigravityx/files/tmp")
        val geminiDir = File("/data/user/0/dev.antigravityx/files/gemini")

        assertEquals(47292, ProotCommandBuilder.DEFAULT_BRIDGE_PORT)

        val spec = ProotCommandBuilder.buildBridgeSpec(
            nativeLibDir = nativeLibDir,
            rootfsDir = rootfsDir,
            workspacesDir = workspacesDir,
            bridgeDir = bridgeDir,
            prootTmpDir = prootTmpDir,
            geminiDir = geminiDir,
        )

        assertEquals(nativeLibDir, spec.environment["LD_LIBRARY_PATH"])
        assertEquals("$nativeLibDir/libproot_loader.so", spec.environment["PROOT_LOADER"])
        assertEquals(prootTmpDir.absolutePath, spec.environment["PROOT_TMP_DIR"])
        assertEquals("1", spec.environment["PROOT_NO_SECCOMP"])
        assertEquals(prootTmpDir, spec.workingDirectory)

        val expectedCommand = listOf(
            "$nativeLibDir/libproot.so",
            "-0",
            "-l",
            "-L",
            "--kill-on-exit",
            "--sysvipc",
            "--ashmem-memfd",
            "-r",
            rootfsDir.absolutePath,
            "-w",
            "/root/workspaces",
            "-b",
            "/dev",
            "-b",
            "/dev/urandom:/dev/random",
            "-b",
            "/proc",
            "-b",
            "/sys",
            "-b",
            "${workspacesDir.absolutePath}:/root/workspaces",
            "-b",
            "${bridgeDir.absolutePath}:/opt/agx-bridge",
            "-b",
            "${geminiDir.absolutePath}:/root/.gemini",
            "/usr/bin/env",
            "-i",
            "HOME=/root",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "PATH=/root/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "MALLOC_ARENA_MAX=2",
            "UV_THREADPOOL_SIZE=2",
            "NODE_OPTIONS=--max-old-space-size=512",
            "AGX_BRIDGE_PORT=47292",
            "AGX_CWD=/root/workspaces",
            "AGX_TOKEN_PATH=/root/.gemini/antigravityx/bridge.token",
            "AGX_PID_PATH=/root/.gemini/antigravityx/bridge.pid",
            "AGX_META_PATH=/root/.gemini/antigravityx/session-meta.json",
            "AGX_AGY_HOME_DIR=/root/.gemini/antigravity-cli",
            "AGX_BRAIN_DIR=/root/.gemini/antigravity-cli/brain",
            "/usr/bin/node",
            "--max-old-space-size=192",
            "/opt/agx-bridge/bin/agx-bridge.mjs",
        )

        assertEquals(expectedCommand, spec.command)
    }

    @Test
    fun buildBridgeSpec_defaultsGeminiDirBesideRootfsAndSupportsCustomGeminiBindMount() {
        val rootfsDir = File("/data/files/rootfs")
        val spec = ProotCommandBuilder.buildBridgeSpec(
            nativeLibDir = "/data/app/lib/arm64",
            rootfsDir = rootfsDir,
            workspacesDir = File("/sdcard/Documents/AntigravityX/workspaces"),
            bridgeDir = File("/data/files/bridge"),
            prootTmpDir = File("/data/files/tmp"),
        )
        assertTrue(spec.command.contains("/data/files/gemini:/root/.gemini"))
        assertTrue(spec.command.contains("AGX_BRAIN_DIR=/root/.gemini/antigravity-cli/brain"))

        val customGemini = File("/data/custom/gemini-persist")
        val customSpec = ProotCommandBuilder.buildBridgeSpec(
            nativeLibDir = "/data/app/lib/arm64",
            rootfsDir = rootfsDir,
            workspacesDir = File("/sdcard/Documents/AntigravityX/workspaces"),
            bridgeDir = File("/data/files/bridge"),
            prootTmpDir = File("/data/files/tmp"),
            geminiDir = customGemini,
        )
        assertTrue(customSpec.command.contains("${customGemini.absolutePath}:/root/.gemini"))
    }

    @Test
    fun rootfsInstaller_mergeDirectoryMovePreservingExisting_migratesMissingWithoutClobbering() {
        val tempRoot = java.nio.file.Files.createTempDirectory("agx-gemini-mig-test").toFile()
        try {
            val legacyDir = File(tempRoot, "rootfs/root/.gemini")
            val legacyTranscriptDir = File(legacyDir, "antigravity-cli/brain/sess-1/.system_generated/logs")
            legacyTranscriptDir.mkdirs()
            val legacyTranscript = File(legacyTranscriptDir, "transcript.jsonl")
            legacyTranscript.writeText("{\"type\":\"USER_INPUT\"}\n")
            val legacyAgxDir = File(legacyDir, "antigravityx").apply { mkdirs() }
            File(legacyAgxDir, "bridge.token").writeText("old-token-value\n")
            val legacySettings = File(legacyDir, "antigravity-cli/settings.json")
            legacySettings.writeText("{\"old\":true}\n")

            val persistentDir = File(tempRoot, "gemini")
            File(persistentDir, "antigravity-cli").mkdirs()
            val persistentSettings = File(persistentDir, "antigravity-cli/settings.json")
            persistentSettings.writeText("{\"keep\":true}\n")

            val moved = RootfsInstaller.mergeDirectoryMovePreservingExisting(legacyDir, persistentDir)
            assertTrue(moved)
            assertEquals("{\"keep\":true}\n", persistentSettings.readText())
            assertEquals(
                "{\"type\":\"USER_INPUT\"}\n",
                File(persistentDir, "antigravity-cli/brain/sess-1/.system_generated/logs/transcript.jsonl").readText(),
            )
            assertEquals(
                "old-token-value\n",
                File(persistentDir, "antigravityx/bridge.token").readText(),
            )
            assertFalse(legacyTranscript.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun buildBridgeSpec_supportsCustomPortAndPreservesTrailingSlashNormalization() {
        val spec = ProotCommandBuilder.buildBridgeSpec(
            nativeLibDir = "/data/app/lib/arm64/",
            rootfsDir = File("/data/files/rootfs"),
            workspacesDir = File("/sdcard/Documents/AntigravityX/workspaces"),
            bridgeDir = File("/data/files/bridge"),
            prootTmpDir = File("/data/files/tmp"),
            port = 48123,
        )

        assertEquals("/data/app/lib/arm64", spec.environment["LD_LIBRARY_PATH"])
        assertEquals("/data/app/lib/arm64/libproot_loader.so", spec.environment["PROOT_LOADER"])
        assertEquals("/data/app/lib/arm64/libproot.so", spec.command.first())
        assertTrue(spec.command.contains("AGX_BRIDGE_PORT=48123"))
        assertTrue(spec.command.contains("-l"))
        assertTrue(spec.command.contains("-0"))
        assertTrue(spec.command.contains("-L"))
        assertTrue(spec.command.contains("--kill-on-exit"))
        assertTrue(spec.command.contains("--sysvipc"))
        assertTrue(spec.command.contains("--ashmem-memfd"))
        assertTrue(spec.command.contains("/dev/urandom:/dev/random"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildBridgeSpec_rejectsInvalidPort() {
        ProotCommandBuilder.buildBridgeSpec(
            nativeLibDir = "/data/app/lib/arm64",
            rootfsDir = File("/data/files/rootfs"),
            workspacesDir = File("/sdcard/Documents/AntigravityX/workspaces"),
            bridgeDir = File("/data/files/bridge"),
            prootTmpDir = File("/data/files/tmp"),
            port = 0,
        )
    }

    @Test
    fun tarGzExtractor_sanitizesPathsAndRejectsTraversal() {
        assertEquals("usr/bin/node", TarGzExtractor.sanitizeRelativePath("./usr/bin/node"))
        assertEquals("bin/sh", TarGzExtractor.sanitizeRelativePath("/bin/sh"))
        assertNull(TarGzExtractor.sanitizeRelativePath("./"))
        assertEquals("bin/node", TarGzExtractor.sanitizeRelativePath("node-v22.14.0-linux-arm64/bin/node", stripComponents = 1))
        assertNull(TarGzExtractor.sanitizeRelativePath("node-v22.14.0-linux-arm64/", stripComponents = 1))

        val traversalRejected = runCatching {
            TarGzExtractor.sanitizeRelativePath("usr/../../etc/passwd")
        }.isFailure
        assertTrue(traversalRejected)
    }

    @Test
    fun tarGzExtractor_parsesPaxExtendedRecords() {
        val paxPayload = "31 path=usr/lib/very/long/file\n22 linkpath=../target\n"
        val parsed = TarGzExtractor.parsePaxRecords(paxPayload)
        assertEquals("usr/lib/very/long/file", parsed["path"])
        assertEquals("../target", parsed["linkpath"])
    }

    @Test
    fun runtimeService_backoffComputesBoundedExponentialDelays() {
        assertEquals(1_000L, AgxRuntimeService.computeBackoffMs(0))
        assertEquals(2_000L, AgxRuntimeService.computeBackoffMs(1))
        assertEquals(4_000L, AgxRuntimeService.computeBackoffMs(2))
        assertEquals(8_000L, AgxRuntimeService.computeBackoffMs(3))
        assertEquals(16_000L, AgxRuntimeService.computeBackoffMs(4))
        assertEquals(30_000L, AgxRuntimeService.computeBackoffMs(10))
        assertFalse(AgxRuntimeService.computeBackoffMs(0) <= 0L)
    }

    @Test
    fun runtimeService_findAvailableLoopbackPortSkipsOccupiedPort() {
        assertEquals(ProotCommandBuilder.DEFAULT_BRIDGE_PORT, AgxRuntimeService.activePort.value)

        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 1, loopback).use { occupied ->
            val busyPort = occupied.localPort
            val chosen = AgxRuntimeService.findAvailableLoopbackPort(
                preferredStart = busyPort,
                maxCandidates = 20,
            )
            assertNotEquals(busyPort, chosen)
            assertTrue(chosen in 1..65535)
        }
    }

    @Test
    fun tarGzExtractor_computesRelativeSymlinkTargetForHardlinkFallback() {
        val coreutilsEnvParent = File("/data/user/0/dev.antigravityx/files/rootfs-staging/usr/lib/cargo/bin/coreutils")
        val coreutilsBin = File("/data/user/0/dev.antigravityx/files/rootfs-staging/usr/bin/coreutils")
        assertEquals(
            "../../../../bin/coreutils",
            TarGzExtractor.computeRelativeSymlinkTarget(coreutilsEnvParent, coreutilsBin),
        )

        val certDir = File("/data/rootfs/etc/ssl/certs")
        val certFile = File("/data/rootfs/etc/ssl/certs/ca.pem")
        assertEquals(
            "ca.pem",
            TarGzExtractor.computeRelativeSymlinkTarget(certDir, certFile),
        )
    }

    @Test
    fun runtimeService_sanitizeLogLineRedactsSecrets() {
        val raw = "GET /events?token=secret123 x-agx-token: abcdef Authorization: Bearer xyz789"
        val sanitized = AgxRuntimeService.sanitizeLogLine(raw)
        assertFalse(sanitized.contains("secret123"))
        assertFalse(sanitized.contains("abcdef"))
        assertFalse(sanitized.contains("xyz789"))
        assertTrue(sanitized.contains("[REDACTED]"))
    }

    @Test
    fun bridgeProtocol_parsesAuthSubmitResponse() {
        val okResp = dev.antigravityx.data.BridgeProtocol.parseAuthSubmit(
            """{"ok":true,"status":"completed","authenticated":true,"error":""}""",
        )
        assertTrue(okResp.ok)
        assertEquals("completed", okResp.status)
        assertTrue(okResp.authenticated)

        val errResp = dev.antigravityx.data.BridgeProtocol.parseAuthSubmit(
            """{"ok":false,"status":"error","error":"Invalid code"}""",
        )
        assertFalse(errResp.ok)
        assertEquals("Invalid code", errResp.error)
    }

    @Test
    fun responseNotificationHelper_stripsMarkdownAndBoundsPreview() {
        val raw = "## Summary\n**Done** checking [ChatScreen.kt](file:///a) with `code`.\n```kotlin\nval x = 1\n```"
        val preview = ResponseNotificationHelper.formatPreviewText(raw, maxChars = 80)
        assertEquals("Summary Done checking ChatScreen.kt with code. val x = 1", preview)

        val longText = "word ".repeat(80)
        val truncated = ResponseNotificationHelper.formatPreviewText(longText, maxChars = 40)
        assertTrue(truncated.endsWith("..."))
        assertTrue(truncated.length <= 43)
    }
}
