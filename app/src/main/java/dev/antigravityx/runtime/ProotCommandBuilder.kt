package dev.antigravityx.runtime

import android.content.Context
import java.io.File

data class ProotLaunchSpec(
    val command: List<String>,
    val environment: Map<String, String>,
    val workingDirectory: File,
)

object ProotCommandBuilder {
    const val DEFAULT_BRIDGE_PORT: Int = 47292
    const val BRIDGE_MAX_OLD_SPACE_MB: Int = 128
    const val CHILD_NODE_MAX_OLD_SPACE_MB: Int = 320
    const val GUEST_WORKSPACES_DIR: String = "/root/workspaces"
    const val GUEST_BRIDGE_DIR: String = "/opt/agx-bridge"
    const val GUEST_GEMINI_DIR: String = "/root/.gemini"
    const val GUEST_NODE_BINARY: String = "/usr/bin/node"
    const val GUEST_BRIDGE_ENTRY: String = "/opt/agx-bridge/bin/agx-bridge.mjs"
    const val GUEST_TOKEN_PATH: String = "/root/.gemini/antigravityx/bridge.token"
    const val GUEST_PID_PATH: String = "/root/.gemini/antigravityx/bridge.pid"
    const val GUEST_META_PATH: String = "/root/.gemini/antigravityx/session-meta.json"
    const val GUEST_AGY_HOME_DIR: String = "/root/.gemini/antigravity-cli"
    const val GUEST_BRAIN_DIR: String = "/root/.gemini/antigravity-cli/brain"
    const val GUEST_PATH: String =
        "/root/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

    /**
     * Host `/dev` is bind-mounted into PRoot via `-b /dev`, exposing `/dev/urandom` and `/dev/null`
     * to Node.js and `agy` inside the guest rootfs.
     */
    fun hasHostDevNodes(): Boolean =
        File("/dev/null").exists() && File("/dev/urandom").exists()

    fun buildBridgeSpec(
        nativeLibDir: String,
        rootfsDir: File,
        workspacesDir: File,
        bridgeDir: File,
        prootTmpDir: File,
        port: Int = DEFAULT_BRIDGE_PORT,
        geminiDir: File = File(rootfsDir.parentFile ?: rootfsDir, "gemini"),
    ): ProotLaunchSpec {
        require(nativeLibDir.isNotBlank()) { "nativeLibDir must not be blank" }
        require(port in 1..65535) { "port must be in 1..65535" }

        val cleanLibDir = nativeLibDir.trimEnd('/')
        val prootBinary = "$cleanLibDir/libproot.so"
        val prootLoader = "$cleanLibDir/libproot_loader.so"

        val hostEnv = linkedMapOf(
            "LD_LIBRARY_PATH" to cleanLibDir,
            "PROOT_LOADER" to prootLoader,
            "PROOT_TMP_DIR" to prootTmpDir.absolutePath,
            "PROOT_NO_SECCOMP" to "1",
        )

        // `-0` emulates root UID/GID; `-l` (--link2symlink) is required on Android for hardlinks.
        // `-L`, `--kill-on-exit`, `--sysvipc`, `--ashmem-memfd`, and `/dev/urandom:/dev/random`
        // stabilize PRoot on Android kernels and prevent orphan processes or entropy stalls.
        val command = listOf(
            prootBinary,
            "-0",
            "-l",
            "-L",
            "--kill-on-exit",
            "--sysvipc",
            "--ashmem-memfd",
            "-r",
            rootfsDir.absolutePath,
            "-w",
            GUEST_WORKSPACES_DIR,
            "-b",
            "/dev",
            "-b",
            "/dev/urandom:/dev/random",
            "-b",
            "/proc",
            "-b",
            "/sys",
            "-b",
            "${workspacesDir.absolutePath}:$GUEST_WORKSPACES_DIR",
            "-b",
            "${bridgeDir.absolutePath}:$GUEST_BRIDGE_DIR",
            "-b",
            "${geminiDir.absolutePath}:$GUEST_GEMINI_DIR",
            "/usr/bin/env",
            "-i",
            "HOME=/root",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "PATH=$GUEST_PATH",
            "MALLOC_ARENA_MAX=2",
            "UV_THREADPOOL_SIZE=2",
            "NODE_OPTIONS=--max-old-space-size=$CHILD_NODE_MAX_OLD_SPACE_MB",
            "AGX_BRIDGE_PORT=$port",
            "AGX_CWD=$GUEST_WORKSPACES_DIR",
            "AGX_TOKEN_PATH=$GUEST_TOKEN_PATH",
            "AGX_PID_PATH=$GUEST_PID_PATH",
            "AGX_META_PATH=$GUEST_META_PATH",
            "AGX_AGY_HOME_DIR=$GUEST_AGY_HOME_DIR",
            "AGX_BRAIN_DIR=$GUEST_BRAIN_DIR",
            GUEST_NODE_BINARY,
            "--max-old-space-size=$BRIDGE_MAX_OLD_SPACE_MB",
            GUEST_BRIDGE_ENTRY,
        )

        return ProotLaunchSpec(
            command = command,
            environment = hostEnv,
            workingDirectory = prootTmpDir,
        )
    }

    fun buildBridgeProcessBuilder(
        context: Context,
        port: Int = DEFAULT_BRIDGE_PORT,
    ): ProcessBuilder {
        val spec = buildBridgeSpec(
            nativeLibDir = context.applicationInfo.nativeLibraryDir,
            rootfsDir = AgxPaths.rootfsDir(context),
            workspacesDir = AgxPaths.workspacesDir(),
            bridgeDir = AgxPaths.bridgeDir(context),
            prootTmpDir = AgxPaths.prootTmpDir(context),
            port = port,
            geminiDir = AgxPaths.geminiDir(context),
        )
        return ProcessBuilder(spec.command).apply {
            directory(spec.workingDirectory)
            environment().putAll(spec.environment)
            redirectErrorStream(true)
        }
    }
}
