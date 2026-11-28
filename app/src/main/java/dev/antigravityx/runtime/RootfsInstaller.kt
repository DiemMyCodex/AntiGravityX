package dev.antigravityx.runtime

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.Immutable
import dev.antigravityx.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

@Immutable
sealed interface RuntimeInstallState {
    data object Checking : RuntimeInstallState
    data object NeedsSetup : RuntimeInstallState

    @Immutable
    data class Installing(val progress: Float, val step: String) : RuntimeInstallState

    data object Ready : RuntimeInstallState

    @Immutable
    data class Error(val message: String) : RuntimeInstallState
}

object RootfsInstaller {
    private const val BRIDGE_ASSET_ROOT = "bridge"
    private const val BRIDGE_VERSION_FILE = ".bridge_version"
    private const val GEMINI_MIGRATION_MARKER = ".agx_gemini_migrated_v1"
    private const val UBUNTU_BASE_URL =
        "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.4-base-arm64.tar.gz"
    private const val NODE_ARM64_URL =
        "https://nodejs.org/dist/v22.14.0/node-v22.14.0-linux-arm64.tar.gz"

    private val installMutex = Mutex()
    private val bridgeExtractMutex = Mutex()
    private val geminiMigrationLock = Any()
    private val secureRandom = SecureRandom()

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val _installState = MutableStateFlow<RuntimeInstallState>(RuntimeInstallState.Checking)
    val installState: StateFlow<RuntimeInstallState> = _installState.asStateFlow()

    fun refreshState(context: Context) {
        if (_installState.value is RuntimeInstallState.Installing) return
        _installState.value = if (isRootfsReady(context)) {
            RuntimeInstallState.Ready
        } else {
            RuntimeInstallState.NeedsSetup
        }
    }

    fun isRootfsReady(context: Context): Boolean {
        val rootfs = AgxPaths.rootfsDir(context)
        if (!rootfs.exists() || !rootfs.isDirectory) return false

        val nodeBin = AgxPaths.nodeBinary(context)
        val hasNode = existsOrSymlink(nodeBin) && (nodeBin.canExecute() || isSymlink(nodeBin))

        val hasShell = existsOrSymlink(File(rootfs, "bin/sh")) ||
            existsOrSymlink(File(rootfs, "usr/bin/bash"))

        val hasDynamicLinker = existsOrSymlink(File(rootfs, "lib/ld-linux-aarch64.so.1")) ||
            existsOrSymlink(File(rootfs, "usr/lib/aarch64-linux-gnu/ld-linux-aarch64.so.1"))

        return hasNode && hasShell && hasDynamicLinker
    }

    fun hasLocalImportBundle(): Boolean {
        val bundle = AgxPaths.defaultBundleFile()
        return bundle.exists() && bundle.isFile && bundle.length() > 0L
    }

    suspend fun ensureBridgeAssetsExtracted(context: Context): Boolean = withContext(Dispatchers.IO) {
        bridgeExtractMutex.withLock {
            withContext(NonCancellable) {
                runCatching {
                    val bridgeDir = AgxPaths.bridgeDir(context)
                    val markerFile = File(bridgeDir, BRIDGE_VERSION_FILE)
                    val entryFile = File(bridgeDir, "bin/agx-bridge.mjs")
                    val targetVersion = BuildConfig.VERSION_CODE.toString()

                    if (markerFile.exists() &&
                        entryFile.exists() &&
                        runCatching { markerFile.readText().trim() == targetVersion }.getOrDefault(false)
                    ) {
                        return@runCatching true
                    }

                    val stagingDir = File(context.filesDir, "bridge-staging")
                    if (stagingDir.exists()) {
                        stagingDir.deleteRecursively()
                    }
                    if (!stagingDir.mkdirs()) {
                        throw IOException("Failed to create bridge staging directory")
                    }

                    copyAssetTree(context, BRIDGE_ASSET_ROOT, stagingDir)
                    if (!File(stagingDir, "bin/agx-bridge.mjs").exists()) {
                        throw IOException("Bridge entrypoint missing from APK assets/$BRIDGE_ASSET_ROOT")
                    }
                    File(stagingDir, BRIDGE_VERSION_FILE).writeText(targetVersion)

                    val backupDir = File(context.filesDir, "bridge-old")
                    if (backupDir.exists()) {
                        backupDir.deleteRecursively()
                    }
                    if (bridgeDir.exists() && !bridgeDir.renameTo(backupDir)) {
                        bridgeDir.deleteRecursively()
                    }
                    if (!stagingDir.renameTo(bridgeDir)) {
                        if (backupDir.exists()) {
                            backupDir.renameTo(bridgeDir)
                        }
                        throw IOException("Failed to swap bridge staging directory into ${bridgeDir.absolutePath}")
                    }
                    if (backupDir.exists()) {
                        backupDir.deleteRecursively()
                    }
                    true
                }.getOrDefault(false)
            }
        }
    }

    suspend fun installFromLocalBundle(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            runCatching {
                val bundleFile = AgxPaths.defaultBundleFile()
                if (!bundleFile.exists() || !bundleFile.isFile || bundleFile.length() <= 0L) {
                    throw IOException("Local bundle not found at ${bundleFile.absolutePath}")
                }
                AgxPaths.ensureDirectoriesExist(context)
                val stagingDir = prepareCleanStagingDir(context)

                _installState.value = RuntimeInstallState.Installing(0.02f, "Extracting local runtime bundle...")
                TarGzExtractor.extract(bundleFile, stagingDir) { bytesRead, totalBytes, entryName ->
                    val fraction = if (totalBytes > 0L) {
                        (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0.02f, 0.94f)
                    } else {
                        0.5f
                    }
                    val label = if (entryName.isNotBlank()) "Extracting $entryName" else "Finalizing rootfs..."
                    _installState.value = RuntimeInstallState.Installing(fraction, label)
                }

                finalizeRootfsFromStaging(context, stagingDir)
            }.onFailure { err ->
                _installState.value = RuntimeInstallState.Error(err.message ?: "Failed to install local bundle")
            }
        }
    }

    suspend fun installFromUri(context: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            runCatching {
                AgxPaths.ensureDirectoriesExist(context)
                val stagingDir = prepareCleanStagingDir(context)
                val totalBytes = queryUriSize(context, uri)

                _installState.value = RuntimeInstallState.Installing(0.02f, "Opening selected .tar.gz archive...")
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open selected archive URI")
                stream.use { input ->
                    TarGzExtractor.extract(input, stagingDir, totalBytes = totalBytes) { bytesRead, total, entryName ->
                        val fraction = if (total > 0L) {
                            (bytesRead.toFloat() / total.toFloat()).coerceIn(0.02f, 0.94f)
                        } else {
                            0.5f
                        }
                        val label = if (entryName.isNotBlank()) "Extracting $entryName" else "Finalizing rootfs..."
                        _installState.value = RuntimeInstallState.Installing(fraction, label)
                    }
                }

                finalizeRootfsFromStaging(context, stagingDir)
            }.onFailure { err ->
                _installState.value = RuntimeInstallState.Error(err.message ?: "Failed to extract selected archive")
            }
        }
    }

    suspend fun downloadAndInstallCleanUbuntu(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            val ubuntuArchive = File(context.cacheDir, "agx-ubuntu-24.04.4-base-arm64.tar.gz")
            val nodeArchive = File(context.cacheDir, "agx-node-v22.14.0-linux-arm64.tar.gz")
            runCatching {
                AgxPaths.ensureDirectoriesExist(context)
                val stagingDir = prepareCleanStagingDir(context)

                downloadToFile(
                    url = UBUNTU_BASE_URL,
                    destFile = ubuntuArchive,
                    baseProgress = 0.02f,
                    progressSpan = 0.36f,
                    stepPrefix = "Downloading Ubuntu 24.04.4 base",
                )

                _installState.value = RuntimeInstallState.Installing(0.38f, "Extracting Ubuntu 24.04.4 rootfs...")
                TarGzExtractor.extract(ubuntuArchive, stagingDir) { bytesRead, total, _ ->
                    val frac = if (total > 0L) (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                    _installState.value = RuntimeInstallState.Installing(
                        progress = 0.38f + frac * 0.27f,
                        step = "Extracting Ubuntu rootfs...",
                    )
                }

                downloadToFile(
                    url = NODE_ARM64_URL,
                    destFile = nodeArchive,
                    baseProgress = 0.65f,
                    progressSpan = 0.20f,
                    stepPrefix = "Downloading Node.js ARM64",
                )

                _installState.value = RuntimeInstallState.Installing(0.85f, "Installing Node.js into /usr...")
                val usrDir = File(stagingDir, "usr")
                TarGzExtractor.extract(nodeArchive, usrDir, stripComponents = 1) { bytesRead, total, _ ->
                    val frac = if (total > 0L) (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                    _installState.value = RuntimeInstallState.Installing(
                        progress = 0.85f + frac * 0.10f,
                        step = "Extracting Node.js runtime...",
                    )
                }

                finalizeRootfsFromStaging(context, stagingDir)
            }.onFailure { err ->
                _installState.value = RuntimeInstallState.Error(err.message ?: "Failed to download Ubuntu rootfs")
            }.also {
                ubuntuArchive.delete()
                nodeArchive.delete()
            }
        }
    }

    fun migrateLegacyGeminiStateIfNeeded(context: Context): Boolean {
        val geminiDir = AgxPaths.geminiDir(context)
        val marker = File(geminiDir, GEMINI_MIGRATION_MARKER)
        if (marker.exists()) return false

        return synchronized(geminiMigrationLock) {
            if (marker.exists()) return@synchronized false
            AgxPaths.ensureDirectoriesExist(context)
            val legacyDir = AgxPaths.legacyGeminiDir(context)
            var migrated = false
            if (legacyDir.exists() && legacyDir.isDirectory) {
                migrated = mergeDirectoryMovePreservingExisting(legacyDir, geminiDir)
                legacyDir.mkdirs()
            }
            enforceGeminiPermissions(context)
            runCatching { marker.writeText("1\n") }
            migrated
        }
    }

    fun ensureBridgeToken(context: Context): String {
        migrateLegacyGeminiStateIfNeeded(context)
        val tokenFile = AgxPaths.bridgeTokenFile(context)
        val existing = readBridgeToken(context)
        if (existing.length >= 32) {
            runCatching { Os.chmod(tokenFile.absolutePath, 0b110_000_000) }
            return existing
        }

        val tokenDir = tokenFile.parentFile
        if (tokenDir != null && !tokenDir.exists()) {
            tokenDir.mkdirs()
            runCatching { Os.chmod(tokenDir.absolutePath, 0b111_000_000) }
        }

        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        val hexToken = bytes.joinToString(separator = "") { "%02x".format(it) }
        tokenFile.writeText("$hexToken\n")
        runCatching { Os.chmod(tokenFile.absolutePath, 0b110_000_000) }
        return hexToken
    }

    fun readBridgeToken(context: Context): String {
        val tokenFile = AgxPaths.bridgeTokenFile(context)
        if (!tokenFile.exists() || !tokenFile.isFile) return ""
        return runCatching { tokenFile.readText().trim() }.getOrDefault("")
    }

    private fun prepareCleanStagingDir(context: Context): File {
        val stagingDir = AgxPaths.rootfsStagingDir(context)
        if (stagingDir.exists()) {
            stagingDir.deleteRecursively()
        }
        if (!stagingDir.mkdirs()) {
            throw IOException("Failed to create staging directory: ${stagingDir.absolutePath}")
        }
        return stagingDir
    }

    private fun finalizeRootfsFromStaging(context: Context, stagingDir: File) {
        _installState.value = RuntimeInstallState.Installing(0.96f, "Configuring rootfs environment...")
        configureGuestEnvironment(stagingDir)

        val targetDir = AgxPaths.rootfsDir(context)
        preserveAndMergeGeminiStateForRootfsSwap(
            context = context,
            existingRootfs = targetDir,
            stagingDir = stagingDir,
        )

        val backupDir = File(context.filesDir, "rootfs-old")
        if (backupDir.exists()) {
            backupDir.deleteRecursively()
        }
        if (targetDir.exists() && !targetDir.renameTo(backupDir)) {
            targetDir.deleteRecursively()
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (backupDir.exists()) {
                backupDir.renameTo(targetDir)
            }
            throw IOException("Failed to atomically move rootfs staging to ${targetDir.absolutePath}")
        }
        if (backupDir.exists()) {
            backupDir.deleteRecursively()
        }

        ensureBridgeToken(context)

        if (!isRootfsReady(context)) {
            throw IOException("Extracted rootfs is incomplete (missing node, sh/bash, or ld-linux-aarch64.so.1)")
        }
        _installState.value = RuntimeInstallState.Ready
    }

    private fun preserveAndMergeGeminiStateForRootfsSwap(
        context: Context,
        existingRootfs: File,
        stagingDir: File,
    ) {
        synchronized(geminiMigrationLock) {
            AgxPaths.ensureDirectoriesExist(context)
            val geminiDir = AgxPaths.geminiDir(context)
            if (existingRootfs.exists() && existingRootfs.isDirectory) {
                val existingLegacy = File(existingRootfs, "root/.gemini")
                if (existingLegacy.exists() && existingLegacy.isDirectory) {
                    mergeDirectoryMovePreservingExisting(existingLegacy, geminiDir)
                }
            }
            val stagedLegacy = File(stagingDir, "root/.gemini")
            if (stagedLegacy.exists() && stagedLegacy.isDirectory) {
                mergeDirectoryMovePreservingExisting(stagedLegacy, geminiDir)
            }
            File(stagingDir, "root/.gemini").mkdirs()
            enforceGeminiPermissions(context)
            runCatching { File(geminiDir, GEMINI_MIGRATION_MARKER).writeText("1\n") }
        }
    }

    private fun enforceGeminiPermissions(context: Context) {
        val geminiDir = AgxPaths.geminiDir(context)
        val cliDir = AgxPaths.antigravityCliDir(context)
        val agxDir = AgxPaths.antigravityxDir(context)
        listOf(geminiDir, cliDir, agxDir).forEach { dir ->
            if (dir.exists()) {
                runCatching { Os.chmod(dir.absolutePath, 0b111_000_000) }
            }
        }
        val privateFiles = listOf(
            AgxPaths.bridgeTokenFile(context),
            AgxPaths.sessionMetaFile(context),
            File(cliDir, "antigravity-oauth-token"),
        )
        privateFiles.forEach { file ->
            if (!isSymlink(file) && file.exists() && file.isFile) {
                runCatching { Os.chmod(file.absolutePath, 0b110_000_000) }
            }
        }
    }

    internal fun mergeDirectoryMovePreservingExisting(srcDir: File, dstDir: File): Boolean {
        if (!srcDir.exists() || !srcDir.isDirectory) return false
        if (!dstDir.exists() && !isSymlink(dstDir)) {
            dstDir.mkdirs()
        }
        val children = srcDir.listFiles() ?: return false
        var movedAny = false
        for (child in children) {
            val dstChild = File(dstDir, child.name)
            val childIsLink = isSymlink(child)
            if (!existsOrSymlink(dstChild)) {
                if (child.renameTo(dstChild)) {
                    movedAny = true
                } else if (childIsLink) {
                    val copied = runCatching {
                        val target = Os.readlink(child.absolutePath)
                        Os.symlink(target, dstChild.absolutePath)
                        child.delete()
                        true
                    }.getOrDefault(false)
                    if (copied) movedAny = true
                } else if (child.isDirectory) {
                    dstChild.mkdirs()
                    if (mergeDirectoryMovePreservingExisting(child, dstChild)) {
                        movedAny = true
                    }
                    runCatching { child.delete() }
                } else if (child.isFile) {
                    val mode = runCatching { Os.lstat(child.absolutePath).st_mode and 0xFFF }.getOrDefault(0b110_000_000)
                    val copied = runCatching {
                        FileInputStream(child).use { input ->
                            FileOutputStream(dstChild).use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (mode > 0) {
                            runCatching { Os.chmod(dstChild.absolutePath, mode) }
                        }
                        child.delete()
                        true
                    }.getOrDefault(false)
                    if (copied) movedAny = true
                }
            } else if (!childIsLink && child.isDirectory && !isSymlink(dstChild) && dstChild.isDirectory) {
                if (mergeDirectoryMovePreservingExisting(child, dstChild)) {
                    movedAny = true
                }
                runCatching { child.delete() }
            }
        }
        return movedAny
    }

    private fun configureGuestEnvironment(rootfs: File) {
        val etcDir = File(rootfs, "etc").apply { mkdirs() }
        val resolvFile = File(etcDir, "resolv.conf")
        if (!resolvFile.exists() || isSymlink(resolvFile)) {
            if (isSymlink(resolvFile)) resolvFile.delete()
            resolvFile.writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
        }
        val hostsFile = File(etcDir, "hosts")
        if (!hostsFile.exists()) {
            hostsFile.writeText("127.0.0.1 localhost\n::1 localhost\n")
        }

        File(rootfs, "root/workspaces").mkdirs()
        File(rootfs, "root/.local/bin").mkdirs()
        val agxDir = File(rootfs, "root/.gemini/antigravityx").apply { mkdirs() }
        runCatching { Os.chmod(agxDir.absolutePath, 0b111_000_000) }
        File(rootfs, "root/.gemini/antigravity-cli").mkdirs()

        val tmpDir = File(rootfs, "tmp").apply { mkdirs() }
        runCatching { Os.chmod(tmpDir.absolutePath, 0b001_111_111_111) }

        repairExecutablePermissions(rootfs)
        runCatching { File(rootfs, PERM_REPAIR_MARKER).writeText("2\n") }
    }

    private const val PERM_REPAIR_MARKER = ".agx_perm_v2"

    fun ensureExecutablePermissions(context: Context): Int {
        val rootfs = AgxPaths.rootfsDir(context)
        if (!rootfs.exists()) return 0
        val marker = File(rootfs, PERM_REPAIR_MARKER)
        if (marker.exists()) return 0
        val fixed = repairExecutablePermissions(rootfs)
        runCatching { marker.writeText("2\n") }
        return fixed
    }

    internal fun repairExecutablePermissions(rootfs: File): Int {
        var fixed = 0
        val execMode = 0b111_101_101 // 0755
        val execDirs = listOf(
            "usr/bin",
            "usr/sbin",
            "usr/lib/cargo/bin/coreutils",
            "usr/lib/git-core",
            "usr/libexec/git-core",
            "root/.local/bin",
        )
        for (relDir in execDirs) {
            val dir = File(rootfs, relDir)
            if (!dir.exists() || !dir.isDirectory) continue
            dir.walkTopDown().maxDepth(4).forEach { file ->
                if (!file.isFile || isSymlink(file)) return@forEach
                val mode = runCatching { Os.lstat(file.absolutePath).st_mode }.getOrNull() ?: return@forEach
                if ((mode and 0b001_000_000) == 0) {
                    if (runCatching { Os.chmod(file.absolutePath, execMode) }.isSuccess) {
                        fixed++
                    }
                }
            }
        }

        val rootfsCanonical = runCatching { rootfs.canonicalPath }.getOrDefault(rootfs.absolutePath)
        val criticalExecutables = listOf(
            "usr/bin/coreutils",
            "usr/bin/env",
            "usr/bin/node",
            "usr/bin/sh",
            "usr/bin/bash",
            "usr/lib/aarch64-linux-gnu/ld-linux-aarch64.so.1",
        )
        for (relPath in criticalExecutables) {
            val target = File(rootfs, relPath)
            if (!target.exists()) continue
            val stMode = runCatching { Os.stat(target.absolutePath).st_mode }.getOrNull() ?: continue
            if ((stMode and 0b001_000_000) == 0) {
                val resolved = runCatching { target.canonicalFile }.getOrDefault(target)
                val resolvedPath = runCatching { resolved.canonicalPath }.getOrDefault(resolved.absolutePath)
                if (!resolvedPath.startsWith("$rootfsCanonical${File.separator}")) continue
                if (runCatching { Os.chmod(resolved.absolutePath, execMode) }.isSuccess) {
                    fixed++
                }
            }
        }
        return fixed
    }

    private fun downloadToFile(
        url: String,
        destFile: File,
        baseProgress: Float,
        progressSpan: Float,
        stepPrefix: String,
    ) {
        _installState.value = RuntimeInstallState.Installing(baseProgress, "$stepPrefix...")
        val request = Request.Builder().url(url).get().build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} downloading $url")
            }
            val body = response.body ?: throw IOException("Empty response body for $url")
            val total = body.contentLength()
            destFile.parentFile?.mkdirs()

            body.byteStream().use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastReported = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        downloaded += n
                        if (downloaded - lastReported >= 256 * 1024 || downloaded == total) {
                            lastReported = downloaded
                            val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                            val mb = downloaded / (1024.0 * 1024.0)
                            val detail = if (total > 0L) {
                                val totalMb = total / (1024.0 * 1024.0)
                                "$stepPrefix (%.1f / %.1f MB)".format(mb, totalMb)
                            } else {
                                "$stepPrefix (%.1f MB)".format(mb)
                            }
                            _installState.value = RuntimeInstallState.Installing(
                                progress = baseProgress + frac * progressSpan,
                                step = detail,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun copyAssetTree(context: Context, assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath)
        if (children.isNullOrEmpty()) {
            try {
                context.assets.open(assetPath).use { input ->
                    destDir.parentFile?.mkdirs()
                    FileOutputStream(destDir).use { output ->
                        input.copyTo(output)
                    }
                }
            } catch (_: FileNotFoundException) {
                destDir.mkdirs()
            }
            return
        }
        destDir.mkdirs()
        for (child in children) {
            copyAssetTree(context, "$assetPath/$child", File(destDir, child))
        }
    }

    private fun queryUriSize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                } else {
                    -1L
                }
            } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun existsOrSymlink(file: File): Boolean = file.exists() || isSymlink(file)

    private fun isSymlink(file: File): Boolean = runCatching {
        OsConstants.S_ISLNK(Os.lstat(file.absolutePath).st_mode)
    }.getOrDefault(false)
}
