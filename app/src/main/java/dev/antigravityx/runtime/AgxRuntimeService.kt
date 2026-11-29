package dev.antigravityx.runtime

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.Process as AndroidProcess
import android.os.RemoteException
import androidx.compose.runtime.Immutable
import dev.antigravityx.MainActivity
import dev.antigravityx.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@Immutable
sealed interface DaemonState {
    data object Stopped : DaemonState
    data object Starting : DaemonState

    @Immutable
    data class Running(val pid: Long?) : DaemonState

    @Immutable
    data class Error(val message: String) : DaemonState
}

class AgxRuntimeService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeProcess = AtomicReference<Process?>(null)
    private val wantsToStop = AtomicBoolean(false)
    private val ipcClients = CopyOnWriteArraySet<Messenger>()

    private var supervisorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile
    private var manualWakeLockHeld: Boolean = false
    @Volatile
    private var turnActive: Boolean = false

    private val incomingMessenger: Messenger by lazy {
        Messenger(
            Handler(Looper.getMainLooper()) { msg ->
                when (msg.what) {
                    RuntimeIpcContract.MSG_REGISTER_CLIENT -> {
                        val replyTo = msg.replyTo
                        if (replyTo != null) {
                            ipcClients.add(replyTo)
                            sendSnapshotToClient(replyTo, buildCurrentSnapshot())
                        }
                        true
                    }
                    RuntimeIpcContract.MSG_UNREGISTER_CLIENT -> {
                        msg.replyTo?.let { ipcClients.remove(it) }
                        true
                    }
                    RuntimeIpcContract.MSG_SET_WAKE_LOCK -> {
                        setManualWakeLock(msg.arg1 != 0)
                        true
                    }
                    RuntimeIpcContract.MSG_SET_TURN_ACTIVE -> {
                        setTurnActiveInternal(msg.arg1 != 0)
                        true
                    }
                    else -> false
                }
            },
        )
    }

    override fun onCreate() {
        super.onCreate()
        manualWakeLockHeld = RuntimeStateStore.readHoldWakeLockPref(this)
        _wakeLockHeld.value = manualWakeLockHeld
        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        publishRuntimeState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        when (intent?.action) {
            ACTION_STOP_BRIDGE -> stopSelfCleanly()
            ACTION_RESTART_BRIDGE -> launchSupervisor(forceRestart = true)
            ACTION_ACQUIRE_WAKELOCK -> setManualWakeLock(true)
            ACTION_RELEASE_WAKELOCK -> setManualWakeLock(false)
            ACTION_SET_TURN_ACTIVE -> setTurnActiveInternal(
                intent.getBooleanExtra(EXTRA_TURN_ACTIVE, false),
            )
            ACTION_START_BRIDGE, null -> launchSupervisor(forceRestart = false)
            else -> launchSupervisor(forceRestart = false)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!wantsToStop.get() && (supervisorJob?.isActive == true || activeProcess.get()?.isAlive == true)) {
            appendLog("Task removed from Recents; keeping foreground bridge alive")
            updateForegroundNotification(_activePort.value)
            runCatching { startBridge(applicationContext) }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            appendLog("System memory trim in :runtime (level=$level, manualWake=$manualWakeLockHeld, turnActive=$turnActive)")
        }
    }

    override fun onBind(intent: Intent?): IBinder = incomingMessenger.binder

    override fun onDestroy() {
        wantsToStop.set(true)
        turnActive = false
        supervisorJob?.cancel()
        destroyActiveProcess()
        releaseLocks()
        _daemonState.value = DaemonState.Stopped
        publishRuntimeState()
        ipcClients.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun launchSupervisor(forceRestart: Boolean) {
        if (!forceRestart && supervisorJob?.isActive == true && activeProcess.get()?.isAlive == true) {
            syncLocksForCurrentState()
            updateForegroundNotification(_activePort.value)
            publishRuntimeState()
            return
        }
        wantsToStop.set(false)
        supervisorJob?.cancel()
        destroyActiveProcess()

        manualWakeLockHeld = RuntimeStateStore.readHoldWakeLockPref(this)
        _wakeLockHeld.value = manualWakeLockHeld
        syncLocksForCurrentState()
        updateForegroundNotification(_activePort.value)
        _daemonState.value = DaemonState.Starting
        publishRuntimeState()

        supervisorJob = serviceScope.launch {
            var consecutiveFailures = 0
            var preflightVerified = false
            while (isActive && !wantsToStop.get()) {
                _daemonState.value = DaemonState.Starting
                publishRuntimeState()

                val setupError = prepareRuntimePreflight(skipSetupChecks = preflightVerified)
                if (setupError != null) {
                    appendLog("Preflight failed: $setupError")
                    _daemonState.value = DaemonState.Error(setupError)
                    publishRuntimeState()
                    releaseLocks()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@launch
                }
                preflightVerified = true

                val chosenPort = findAvailableLoopbackPort()
                _activePort.value = chosenPort
                updateForegroundNotification(chosenPort)
                publishRuntimeState()
                appendLog("Starting PRoot bridge on 127.0.0.1:$chosenPort")

                val startTimeMs = System.currentTimeMillis()
                val process = runCatching {
                    ProotCommandBuilder.buildBridgeProcessBuilder(
                        this@AgxRuntimeService,
                        port = chosenPort,
                    ).start()
                }.getOrElse { err ->
                    appendLog("Failed to spawn PRoot bridge: ${err.message}")
                    null
                }

                if (process == null) {
                    consecutiveFailures++
                    if (consecutiveFailures >= MAX_RAPID_FAILURES) {
                        val lastLine = readLastNonEmptyLogLine(this@AgxRuntimeService)
                        val detail = if (lastLine.isNotEmpty()) ": $lastLine" else ""
                        _daemonState.value = DaemonState.Error("Failed to start PRoot runtime$detail")
                        publishRuntimeState()
                        releaseLocks()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@launch
                    }
                    delay(computeBackoffMs(consecutiveFailures - 1))
                    continue
                }

                activeProcess.set(process)
                val lastProcessLine = AtomicReference<String?>(null)
                val logPumpJob = launch { pumpProcessOutput(process, lastProcessLine) }

                val pid = awaitBridgeReadiness(process, chosenPort)
                if (!wantsToStop.get() && process.isAlive) {
                    _daemonState.value = DaemonState.Running(pid)
                    publishRuntimeState()
                    appendLog("Bridge running on 127.0.0.1:$chosenPort (pid=${pid ?: "unknown"})")
                }

                val exitCode = runCatching { process.waitFor() }.getOrDefault(-1)
                activeProcess.compareAndSet(process, null)
                withTimeoutOrNull(500L) { logPumpJob.join() }
                logPumpJob.cancel()

                if (wantsToStop.get() || !isActive) {
                    break
                }

                val uptimeMs = System.currentTimeMillis() - startTimeMs
                if (uptimeMs >= STABLE_UPTIME_THRESHOLD_MS) {
                    consecutiveFailures = 0
                } else {
                    consecutiveFailures++
                }

                val lastLine = lastProcessLine.get()?.takeIf { it.isNotBlank() }
                    ?: readLastNonEmptyLogLine(this@AgxRuntimeService)

                appendLog("Bridge exited unexpectedly (code=$exitCode, uptimeMs=$uptimeMs, failures=$consecutiveFailures)")

                if (consecutiveFailures >= MAX_RAPID_FAILURES) {
                    val errorMessage = if (lastLine.isNotBlank()) {
                        "Bridge exited repeatedly (code $exitCode): $lastLine"
                    } else {
                        "Bridge exited repeatedly (code $exitCode)"
                    }
                    _daemonState.value = DaemonState.Error(errorMessage)
                    publishRuntimeState()
                    releaseLocks()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@launch
                }

                val backoff = computeBackoffMs((consecutiveFailures - 1).coerceAtLeast(0))
                delay(backoff)
            }
        }
    }

    private suspend fun prepareRuntimePreflight(skipSetupChecks: Boolean = false): String? {
        if (!skipSetupChecks) {
            AgxPaths.ensureDirectoriesExist(this)

            if (!RootfsInstaller.ensureBridgeAssetsExtracted(this)) {
                return "Failed to extract bridge assets from APK"
            }
            if (!RootfsInstaller.isRootfsReady(this)) {
                return "Ubuntu rootfs is not installed"
            }
            val repaired = RootfsInstaller.ensureExecutablePermissions(this)
            if (repaired > 0) {
                appendLog("Repaired execute permissions on $repaired rootfs binaries")
            }
        } else if (!RootfsInstaller.isRootfsReady(this)) {
            return "Ubuntu rootfs is not installed"
        }
        RootfsInstaller.ensureBridgeToken(this)

        val libDir = File(applicationInfo.nativeLibraryDir)
        val prootBin = File(libDir, "libproot.so")
        val loaderBin = File(libDir, "libproot_loader.so")
        if (!prootBin.exists() || !loaderBin.exists()) {
            return "Missing libproot.so or libproot_loader.so in ${libDir.absolutePath}"
        }
        if (!ProotCommandBuilder.hasHostDevNodes()) {
            appendLog("Warning: /dev/null or /dev/urandom missing on host")
        }
        return null
    }

    private suspend fun awaitBridgeReadiness(process: Process, port: Int): Long? {
        val deadline = System.currentTimeMillis() + STARTUP_POLL_TIMEOUT_MS
        var attempt = 0
        while (System.currentTimeMillis() < deadline && process.isAlive && !wantsToStop.get()) {
            if (isLoopbackPortOpen(port)) {
                return resolveBridgePid(process)
            }
            attempt++
            delay(if (attempt < 20) 25L else 80L)
        }
        return resolveBridgePid(process)
    }

    private fun isLoopbackPortOpen(port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 100)
            true
        }
    }.getOrDefault(false)

    private fun resolveBridgePid(process: Process): Long? {
        val pidFromFile = runCatching {
            val pidFile = AgxPaths.bridgePidFile(this)
            if (pidFile.exists()) pidFile.readText().trim().toLongOrNull() else null
        }.getOrNull()
        if (pidFromFile != null) return pidFromFile

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val method = Process::class.java.getMethod("pid")
                (method.invoke(process) as? Long)?.let { return it }
            }
        }
        return runCatching {
            val field = process.javaClass.getDeclaredField("pid")
            field.isAccessible = true
            (field.get(process) as? Number)?.toLong()
        }.getOrNull()
    }

    private fun pumpProcessOutput(
        process: Process,
        lastOutputLine: AtomicReference<String?>,
    ) {
        val previousPriority = runCatching {
            AndroidProcess.getThreadPriority(AndroidProcess.myTid())
        }.getOrNull()
        runCatching {
            AndroidProcess.setThreadPriority(AndroidProcess.THREAD_PRIORITY_BACKGROUND)
            BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val sanitized = sanitizeLogLine(line)
                    val trimmed = sanitized.trim()
                    if (trimmed.isNotEmpty()) {
                        lastOutputLine.set(trimmed.take(MAX_ERROR_TAIL_CHARS))
                    }
                    appendLog(sanitized)
                }
            }
        }
        if (previousPriority != null) {
            runCatching { AndroidProcess.setThreadPriority(previousPriority) }
        }
    }

    private fun setManualWakeLock(enabled: Boolean) {
        manualWakeLockHeld = enabled
        _wakeLockHeld.value = enabled
        syncLocksForCurrentState()
        updateForegroundNotification(_activePort.value)
        publishRuntimeState()
    }

    private fun setTurnActiveInternal(active: Boolean) {
        if (turnActive == active) return
        turnActive = active
        syncLocksForCurrentState()
        updateForegroundNotification(_activePort.value)
    }

    private fun syncLocksForCurrentState() {
        if (manualWakeLockHeld || turnActive) {
            acquireLocks()
        } else {
            releaseLocks()
        }
    }

    private fun buildCurrentSnapshot(): RuntimeSnapshot = RuntimeSnapshot(
        daemonState = _daemonState.value,
        activePort = _activePort.value,
        wakeLockHeld = manualWakeLockHeld || turnActive,
        holdWakeLockPref = manualWakeLockHeld,
        updatedAtMs = System.currentTimeMillis(),
    )

    private fun publishRuntimeState() {
        val snapshot = buildCurrentSnapshot()
        RuntimeStateStore.write(this, snapshot)
        for (client in ipcClients) {
            if (!sendSnapshotToClient(client, snapshot)) {
                ipcClients.remove(client)
            }
        }
    }

    private fun sendSnapshotToClient(client: Messenger, snapshot: RuntimeSnapshot): Boolean = try {
        val msg = Message.obtain(null, RuntimeIpcContract.MSG_STATE_SNAPSHOT)
        msg.data = RuntimeIpcContract.snapshotToBundle(snapshot)
        client.send(msg)
        true
    } catch (_: RemoteException) {
        false
    } catch (_: Throwable) {
        false
    }

    private fun stopSelfCleanly() {
        wantsToStop.set(true)
        supervisorJob?.cancel()
        destroyActiveProcess()
        releaseLocks()
        _daemonState.value = DaemonState.Stopped
        publishRuntimeState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun destroyActiveProcess() {
        val process = activeProcess.getAndSet(null) ?: return
        runCatching {
            process.destroy()
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                setReferenceCounted(false)
            }
        }
        runCatching {
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire()
            }
        }

        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, WIFI_LOCK_TAG)?.apply {
                setReferenceCounted(false)
            }
        }
        runCatching {
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null

        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            NOTIFICATION_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps the embedded Ubuntu PRoot bridge active in the background"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateForegroundNotification(port: Int) {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.notify(NOTIFICATION_ID, buildNotification(port))
        }
    }

    private fun buildNotification(port: Int = _activePort.value): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, AgxRuntimeService::class.java).apply {
            action = ACTION_STOP_BRIDGE
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val lockHeld = manualWakeLockHeld || turnActive
        val wakeIntent = Intent(this, AgxRuntimeService::class.java).apply {
            action = if (manualWakeLockHeld) ACTION_RELEASE_WAKELOCK else ACTION_ACQUIRE_WAKELOCK
        }
        val wakePendingIntent = PendingIntent.getService(
            this,
            2,
            wakeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val statusText = if (lockHeld) {
            "Loopback bridge active on 127.0.0.1:$port (wake lock held)"
        } else {
            "Loopback bridge active on 127.0.0.1:$port"
        }
        val wakeActionLabel = if (manualWakeLockHeld) "Release wake lock" else "Acquire wake lock"

        return Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(NOTIFICATION_TITLE)
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
            .setContentIntent(contentPendingIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    null,
                    wakeActionLabel,
                    wakePendingIntent,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    null,
                    "Stop",
                    stopPendingIntent,
                ).build(),
            )
            .build()
    }

    private fun appendLog(line: String) {
        synchronized(logLock) {
            runCatching {
                val logFile = AgxPaths.bridgeLogFile(this)
                logFile.parentFile?.mkdirs()
                if (logFile.exists() && logFile.length() >= MAX_LOG_SIZE_BYTES) {
                    val rotated = File(logFile.parentFile, "${logFile.name}.1")
                    if (rotated.exists()) rotated.delete()
                    logFile.renameTo(rotated)
                }
                val timestamp = logTimeFormat.format(Date())
                val sanitizedLine = sanitizeLogLine(line)
                FileOutputStream(logFile, true).use { out ->
                    out.write("[$timestamp] $sanitizedLine\n".toByteArray(StandardCharsets.UTF_8))
                }
            }
        }
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "agx_runtime_channel"
        private const val NOTIFICATION_CHANNEL_NAME = "AntiGravityX Runtime"
        private const val NOTIFICATION_ID = 47291
        private const val NOTIFICATION_TITLE = "AntiGravityX Runtime"

        private const val ACTION_START_BRIDGE = "dev.antigravityx.runtime.START_BRIDGE"
        private const val ACTION_RESTART_BRIDGE = "dev.antigravityx.runtime.RESTART_BRIDGE"
        private const val ACTION_STOP_BRIDGE = "dev.antigravityx.runtime.STOP_BRIDGE"
        private const val ACTION_ACQUIRE_WAKELOCK = "dev.antigravityx.runtime.ACQUIRE_WAKELOCK"
        private const val ACTION_RELEASE_WAKELOCK = "dev.antigravityx.runtime.RELEASE_WAKELOCK"
        private const val ACTION_SET_TURN_ACTIVE = "dev.antigravityx.runtime.SET_TURN_ACTIVE"
        private const val EXTRA_TURN_ACTIVE = "turn_active"

        private const val WAKE_LOCK_TAG = "antigravityx:runtime-wakelock"
        private const val WIFI_LOCK_TAG = "antigravityx:runtime-wifilock"
        private const val MAX_LOG_SIZE_BYTES = 2L * 1024L * 1024L
        private const val MAX_ERROR_TAIL_CHARS = 240
        private const val STARTUP_POLL_TIMEOUT_MS = 8_000L
        private const val STABLE_UPTIME_THRESHOLD_MS = 30_000L
        private const val MAX_RAPID_FAILURES = 5

        private val SECRET_REDACTION_REGEX =
            Regex("(?i)(token|x-agx-token|authorization|bearer)([=:\\s]+)(?:(?:bearer|basic)\\s+)?([^\\s&\"']+)")
        private val logLock = Any()
        private val logTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

        private val _daemonState = MutableStateFlow<DaemonState>(DaemonState.Stopped)
        val daemonState: StateFlow<DaemonState> = _daemonState.asStateFlow()

        private val _activePort = MutableStateFlow(ProotCommandBuilder.DEFAULT_BRIDGE_PORT)
        val activePort: StateFlow<Int> = _activePort.asStateFlow()

        private val _wakeLockHeld = MutableStateFlow(false)
        val wakeLockHeld: StateFlow<Boolean> = _wakeLockHeld.asStateFlow()

        fun isWakeLockPreferenceEnabled(context: Context): Boolean =
            RuntimeStateStore.readHoldWakeLockPref(context)

        fun dispatchWakeLockIntent(context: Context, enabled: Boolean) {
            val intent = Intent(context, AgxRuntimeService::class.java).apply {
                action = if (enabled) ACTION_ACQUIRE_WAKELOCK else ACTION_RELEASE_WAKELOCK
            }
            runCatching { context.startService(intent) }
        }

        fun setWakeLockEnabled(context: Context, enabled: Boolean) {
            AgxRuntimeClient.setWakeLockEnabled(context, enabled)
        }

        fun setTurnActive(context: Context, active: Boolean) {
            AgxRuntimeClient.setTurnActive(context, active)
        }

        fun startBridge(context: Context) {
            val intent = Intent(context, AgxRuntimeService::class.java).apply {
                action = ACTION_START_BRIDGE
            }
            context.startForegroundService(intent)
        }

        fun restartBridge(context: Context) {
            val intent = Intent(context, AgxRuntimeService::class.java).apply {
                action = ACTION_RESTART_BRIDGE
            }
            context.startForegroundService(intent)
        }

        fun stopBridge(context: Context) {
            context.stopService(Intent(context, AgxRuntimeService::class.java))
        }

        fun findAvailableLoopbackPort(
            preferredStart: Int = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
            maxCandidates: Int = 20,
        ): Int {
            val loopback = InetAddress.getByName("127.0.0.1")
            val attempts = maxCandidates.coerceAtLeast(1)
            for (offset in 0 until attempts) {
                val candidate = preferredStart + offset
                if (candidate !in 1..65535) break
                val available = runCatching {
                    ServerSocket().use { socket ->
                        socket.reuseAddress = true
                        socket.bind(InetSocketAddress(loopback, candidate), 1)
                        true
                    }
                }.getOrDefault(false)
                if (available) {
                    return candidate
                }
            }
            return runCatching {
                ServerSocket(0, 1, loopback).use { it.localPort }
            }.getOrDefault(preferredStart)
        }

        fun readRecentLogTail(context: Context, maxLines: Int = 60): String {
            val limit = maxLines.coerceAtLeast(1)
            return synchronized(logLock) {
                runCatching {
                    val logFile = AgxPaths.bridgeLogFile(context)
                    if (!logFile.exists() || !logFile.isFile) {
                        return@runCatching ""
                    }
                    val tail = ArrayDeque<String>(limit)
                    logFile.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                        lines.forEach { rawLine ->
                            if (tail.size == limit) {
                                tail.removeFirst()
                            }
                            tail.addLast(sanitizeLogLine(rawLine))
                        }
                    }
                    tail.joinToString("\n")
                }.getOrDefault("")
            }
        }

        private fun readLastNonEmptyLogLine(context: Context): String {
            val tail = readRecentLogTail(context, maxLines = 20)
            if (tail.isBlank()) return ""
            return tail.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .lastOrNull()
                ?.take(MAX_ERROR_TAIL_CHARS)
                .orEmpty()
        }

        internal fun sanitizeLogLine(line: String): String =
            SECRET_REDACTION_REGEX.replace(line) { match ->
                "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
            }

        internal fun computeBackoffMs(attempt: Int): Long {
            val shift = attempt.coerceIn(0, 5)
            return (1_000L shl shift).coerceAtMost(30_000L)
        }
    }
}
