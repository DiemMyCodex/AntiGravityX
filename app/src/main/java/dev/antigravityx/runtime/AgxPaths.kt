package dev.antigravityx.runtime

import android.content.Context
import android.os.Environment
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

    fun bridgeTokenFile(context: Context): File =
        File(rootfsDir(context), "root/.gemini/antigravityx/bridge.token")

    fun bridgePidFile(context: Context): File =
        File(rootfsDir(context), "root/.gemini/antigravityx/bridge.pid")

    fun nodeBinary(context: Context): File = File(rootfsDir(context), "usr/bin/node")

    fun agyBinary(context: Context): File = File(rootfsDir(context), "root/.local/bin/agy")

    fun ensureDirectoriesExist(context: Context) {
        context.filesDir.mkdirs()
        bridgeDir(context).mkdirs()
        prootTmpDir(context).mkdirs()
        logsDir(context).mkdirs()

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

    private fun ensureNomediaFile(dir: File) {
        runCatching {
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) {
                nomedia.createNewFile()
            }
        }
    }
}
