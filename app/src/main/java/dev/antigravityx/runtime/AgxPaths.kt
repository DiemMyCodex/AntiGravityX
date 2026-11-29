package dev.antigravityx.runtime

import android.content.Context
import android.os.Environment
import android.system.Os
import java.io.File

object AgxPaths {
    private const val APP_DIR_NAME = "AntigravityX"
    private const val BUNDLE_FILE_NAME = "agx-rootfs-bundle.tar.gz"

    fun mainExternalDir(): File {
        val docsDir: File? = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return if (docsDir != null) {
            File(docsDir, APP_DIR_NAME)
        } else {
            File("/sdcard/Documents", APP_DIR_NAME)
        }
    }

    fun workspacesDir(): File = File(mainExternalDir(), "workspaces")

    fun importDir(): File = File(mainExternalDir(), "import")

    fun exportsDir(): File = File(mainExternalDir(), "exports")

    fun defaultBundleFile(): File = File(importDir(), BUNDLE_FILE_NAME)

    fun hasExternalStoragePermission(): Boolean =
        runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)

    fun rootfsDir(context: Context): File = File(context.filesDir, "rootfs")

    fun rootfsStagingDir(context: Context): File = File(context.filesDir, "rootfs-staging")

    fun bridgeDir(context: Context): File = File(context.filesDir, "bridge")

    fun prootTmpDir(context: Context): File = File(context.filesDir, "tmp")

    fun logsDir(context: Context): File = File(context.filesDir, "logs")

    fun bridgeLogFile(context: Context): File = File(logsDir(context), "bridge.log")

    fun runtimeStateFile(context: Context): File = File(logsDir(context), "runtime-state.json")

    fun sessionCacheDir(context: Context): File = File(context.filesDir, "session-cache")

    fun geminiDir(context: Context): File = File(context.filesDir, "gemini")

    fun legacyGeminiDir(context: Context): File = File(rootfsDir(context), "root/.gemini")

    fun antigravityCliDir(context: Context): File = File(geminiDir(context), "antigravity-cli")

    fun antigravityxDir(context: Context): File = File(geminiDir(context), "antigravityx")

    fun sessionMetaFile(context: Context): File = File(antigravityxDir(context), "session-meta.json")

    fun bridgeTokenFile(context: Context): File =
        File(antigravityxDir(context), "bridge.token")

    fun bridgePidFile(context: Context): File =
        File(antigravityxDir(context), "bridge.pid")

    fun nodeBinary(context: Context): File = File(rootfsDir(context), "usr/bin/node")

    fun agyBinary(context: Context): File = File(rootfsDir(context), "root/.local/bin/agy")

    fun ensureDirectoriesExist(context: Context) {
        context.filesDir.mkdirs()
        bridgeDir(context).mkdirs()
        prootTmpDir(context).mkdirs()
        logsDir(context).mkdirs()
        ensurePrivateDir(geminiDir(context))
        ensurePrivateDir(antigravityCliDir(context))
        ensurePrivateDir(antigravityxDir(context))

        if (hasExternalStoragePermission()) {
            val externalDirs = listOf(
                mainExternalDir(),
                workspacesDir(),
                importDir(),
                exportsDir()
            )
            externalDirs.forEach { dir ->
                dir.mkdirs()
                ensureNomediaFile(dir)
            }
        }
    }

    private fun ensurePrivateDir(dir: File) {
        if (!dir.exists()) {
            dir.mkdirs()
        }
        runCatching { Os.chmod(dir.absolutePath, 0b111_000_000) }
    }

    private fun ensureNomediaFile(dir: File) {
        runCatching {
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) {
                nomedia.createNewFile()
            }
        }
    }
}
