package dev.antigravityx.viewmodel

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.data.OAuthTabHelper
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.runtime.AgxPaths
import dev.antigravityx.runtime.AgxRuntimeService
import dev.antigravityx.runtime.BackgroundProtectionHelper
import dev.antigravityx.runtime.DaemonState
import dev.antigravityx.runtime.RootfsInstaller
import dev.antigravityx.ui.screens.StatsRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun AgxViewModel.performBootstrapRuntime(context: Context) {
    val currentState = _uiState.value
    val daemonRunning = AgxRuntimeService.daemonState.value is DaemonState.Running
    if (hasBootstrapped && isManualOAuthPending && currentState.connectionState is ConnectionState.AuthRequired) {
        return
    }
    if (hasBootstrapped && daemonRunning && currentState.connectionState is ConnectionState.Ready && currentState.hasBridgeToken) {
        return
    }
    hasBootstrapped = true
    val appContext = context.applicationContext
    externalBridgeOverride = false
    val embeddedPort = AgxRuntimeService.activePort.value
    bridgeClient.updatePort(embeddedPort)
    _uiState.update { it.copy(activeBridgePort = embeddedPort) }
    runtimeBootstrapJob?.cancel()
    runtimeBootstrapJob = viewModelScope.launch {
        val (storageOk, rootfsReady, localBundle) = withContext(Dispatchers.IO) {
            AgxPaths.ensureDirectoriesExist(appContext)
            RootfsInstaller.ensureBridgeAssetsExtracted(appContext)
            RootfsInstaller.refreshState(appContext)
            Triple(
                AgxPaths.hasExternalStoragePermission(),
                RootfsInstaller.isRootfsReady(appContext),
                RootfsInstaller.hasLocalImportBundle(),
            )
        }
        _uiState.update {
            it.copy(
                hasStoragePermission = storageOk,
                hasLocalImportBundle = localBundle,
                isIgnoringBatteryOptimizations = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(appContext),
                holdWakeLock = AgxRuntimeService.isWakeLockPreferenceEnabled(appContext),
            )
        }
        if (!storageOk || !rootfsReady) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.SetupRequired,
                    showSetupWizard = true,
                )
            }
            return@launch
        }
        val token = withContext(Dispatchers.IO) {
            RootfsInstaller.ensureBridgeToken(appContext)
        }
        if (token.isNotBlank()) {
            prefs.edit().putString(KEY_BRIDGE_TOKEN, token).apply()
            bridgeClient.updateToken(token)
        }
        _uiState.update {
            it.copy(
                hasBridgeToken = token.isNotBlank() || it.hasBridgeToken,
                showSetupWizard = false,
            )
        }
        performLaunchAndAwaitEmbeddedBridge(appContext, restart = false)
    }
}

internal fun AgxViewModel.performOnResumeCheck(context: Context) {
    val appContext = context.applicationContext
    viewModelScope.launch {
        val (storageOk, rootfsReady, localBundle) = withContext(Dispatchers.IO) {
            AgxPaths.ensureDirectoriesExist(appContext)
            RootfsInstaller.refreshState(appContext)
            Triple(
                AgxPaths.hasExternalStoragePermission(),
                RootfsInstaller.isRootfsReady(appContext),
                RootfsInstaller.hasLocalImportBundle(),
            )
        }
        _uiState.update {
            it.copy(
                hasStoragePermission = storageOk,
                hasLocalImportBundle = localBundle,
                isIgnoringBatteryOptimizations = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(appContext),
                holdWakeLock = AgxRuntimeService.isWakeLockPreferenceEnabled(appContext),
            )
        }
        val conn = _uiState.value.connectionState
        if (!storageOk || !rootfsReady) {
            if (conn !is ConnectionState.SetupRequired) {
                _uiState.update { it.copy(connectionState = ConnectionState.SetupRequired) }
            }
            return@launch
        }
        when {
            conn is ConnectionState.SetupRequired -> bootstrapRuntime(appContext)
            conn is ConnectionState.Disconnected || (conn is ConnectionState.Error && conn.code != "unauthorized") -> {
                val daemon = AgxRuntimeService.daemonState.value
                if (daemon is DaemonState.Stopped || daemon is DaemonState.Error) {
                    startEmbeddedRuntime(appContext)
                } else {
                    retryConnection()
                }
            }
            conn is ConnectionState.AuthRequired -> {
                if (!isManualOAuthPending) {
                    val health = bridgeClient.fetchHealth().getOrNull()
                    if (health?.authenticated == true) {
                        bootstrapBridge()
                    }
                }
            }
        }
    }
}


internal fun AgxViewModel.performSetHoldWakeLock(context: Context, enabled: Boolean) {
    val appContext = context.applicationContext
    AgxRuntimeService.setWakeLockEnabled(appContext, enabled)
    _uiState.update {
        it.copy(
            holdWakeLock = enabled,
            statusNotice = if (enabled) {
                "Wake lock held (Termux mode) for uninterrupted background runs."
            } else {
                "Smart wake lock enabled (holds only during active AI turns)."
            },
        )
    }
}

internal fun AgxViewModel.performRequestBatteryUnrestricted(context: Context) {
    if (!BackgroundProtectionHelper.requestIgnoreBatteryOptimizations(context)) {
        _uiState.update {
            it.copy(statusNotice = "Open App Info > Battery > Unrestricted to keep runtime alive.")
        }
    }
}

internal fun AgxViewModel.performOpenAutostartSettings(context: Context) {
    if (!BackgroundProtectionHelper.openHyperOsAutostartSettings(context)) {
        _uiState.update {
            it.copy(statusNotice = "Could not open OEM autostart settings; open App Info manually.")
        }
    }
}

internal fun AgxViewModel.performOpenBatteryProtectionSettings(context: Context) {
    if (!BackgroundProtectionHelper.openAppBatterySettings(context)) {
        _uiState.update {
            it.copy(statusNotice = "Could not open OEM battery settings; open App Info manually.")
        }
    }
}

internal fun AgxViewModel.performInstallFromLocalBundle(context: Context) {
    val appContext = context.applicationContext
    viewModelScope.launch {
        val result = RootfsInstaller.installFromLocalBundle(appContext)
        result.fold(
            onSuccess = {
                _uiState.update { it.copy(statusNotice = "Local runtime bundle installed. Starting bridge...") }
                bootstrapRuntime(appContext)
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(statusNotice = err.message ?: "Failed to import local bundle.")
                }
            },
        )
    }
}

internal fun AgxViewModel.performInstallFromUri(context: Context, uri: Uri) {
    val appContext = context.applicationContext
    viewModelScope.launch {
        val result = RootfsInstaller.installFromUri(appContext, uri)
        result.fold(
            onSuccess = {
                _uiState.update { it.copy(statusNotice = "Runtime bundle imported. Starting bridge...") }
                bootstrapRuntime(appContext)
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(statusNotice = err.message ?: "Failed to import selected archive.")
                }
            },
        )
    }
}

internal fun AgxViewModel.performDownloadCleanRootfs(context: Context) {
    val appContext = context.applicationContext
    viewModelScope.launch {
        val result = RootfsInstaller.downloadAndInstallCleanUbuntu(appContext)
        result.fold(
            onSuccess = {
                _uiState.update { it.copy(statusNotice = "Clean Ubuntu rootfs ready. Starting bridge...") }
                bootstrapRuntime(appContext)
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(statusNotice = err.message ?: "Failed to download Ubuntu rootfs.")
                }
            },
        )
    }
}

internal fun AgxViewModel.performStartEmbeddedRuntime(context: Context) {
    val appContext = context.applicationContext
    externalBridgeOverride = false
    val embeddedPort = AgxRuntimeService.activePort.value
    bridgeClient.updatePort(embeddedPort)
    _uiState.update { it.copy(activeBridgePort = embeddedPort) }
    runtimeBootstrapJob?.cancel()
    runtimeBootstrapJob = viewModelScope.launch {
        val (storageOk, rootfsReady) = withContext(Dispatchers.IO) {
            AgxPaths.ensureDirectoriesExist(appContext)
            RootfsInstaller.ensureBridgeAssetsExtracted(appContext)
            RootfsInstaller.refreshState(appContext)
            AgxPaths.hasExternalStoragePermission() to RootfsInstaller.isRootfsReady(appContext)
        }
        if (!storageOk || !rootfsReady) {
            _uiState.update {
                it.copy(
                    hasStoragePermission = storageOk,
                    connectionState = ConnectionState.SetupRequired,
                    showSetupWizard = true,
                )
            }
            return@launch
        }
        val token = withContext(Dispatchers.IO) { RootfsInstaller.ensureBridgeToken(appContext) }
        if (token.isNotBlank()) {
            prefs.edit().putString(KEY_BRIDGE_TOKEN, token).apply()
            bridgeClient.updateToken(token)
            _uiState.update { it.copy(hasBridgeToken = true) }
        }
        performLaunchAndAwaitEmbeddedBridge(appContext, restart = false)
    }
}

internal fun AgxViewModel.performRestartEmbeddedRuntime(context: Context) {
    val appContext = context.applicationContext
    externalBridgeOverride = false
    val embeddedPort = AgxRuntimeService.activePort.value
    bridgeClient.updatePort(embeddedPort)
    _uiState.update { it.copy(activeBridgePort = embeddedPort) }
    runtimeBootstrapJob?.cancel()
    runtimeBootstrapJob = viewModelScope.launch {
        val (storageOk, rootfsReady) = withContext(Dispatchers.IO) {
            AgxPaths.ensureDirectoriesExist(appContext)
            RootfsInstaller.ensureBridgeAssetsExtracted(appContext)
            AgxPaths.hasExternalStoragePermission() to RootfsInstaller.isRootfsReady(appContext)
        }
        if (!storageOk || !rootfsReady) {
            _uiState.update {
                it.copy(
                    hasStoragePermission = storageOk,
                    connectionState = ConnectionState.SetupRequired,
                    showSetupWizard = true,
                )
            }
            return@launch
        }
        val token = withContext(Dispatchers.IO) { RootfsInstaller.ensureBridgeToken(appContext) }
        if (token.isNotBlank()) {
            prefs.edit().putString(KEY_BRIDGE_TOKEN, token).apply()
            bridgeClient.updateToken(token)
            _uiState.update { it.copy(hasBridgeToken = true) }
        }
        performLaunchAndAwaitEmbeddedBridge(appContext, restart = true)
    }
}

internal fun AgxViewModel.performStopEmbeddedRuntime(context: Context) {
    val appContext = context.applicationContext
    runtimeBootstrapJob?.cancel()
    isManualOAuthPending = false
    wasAuthenticatedBeforeOAuth = false
    bridgeClient.disconnect()
    AgxRuntimeService.stopBridge(appContext)
    _uiState.update {
        it.copy(
            connectionState = ConnectionState.Disconnected,
            canCancelAuth = false,
            authErrorMessage = null,
            statusNotice = "Embedded runtime stopped.",
        )
    }
}

internal fun AgxViewModel.performSyncAccountAndQuota() {
    viewModelScope.launch {
        val refreshRes = bridgeClient.refreshAuthAndQuota()
        val buckets = refreshQuotaInternal(forceRefresh = true)
        val health = bridgeClient.fetchHealth().getOrNull()
        _uiState.update { state ->
            val nextConn = when {
                health != null && health.authenticated && state.connectionState is ConnectionState.AuthRequired ->
                    ConnectionState.Ready
                health != null && !health.authenticated ->
                    ConnectionState.AuthRequired("")
                else -> state.connectionState
            }
            val notice = when {
                refreshRes.isFailure -> refreshRes.exceptionOrNull()?.message ?: "Auth sync failed."
                buckets == null -> state.quotaError ?: "Account refreshed; quota unavailable."
                else -> "Account and quota synced."
            }
            state.copy(
                healthStatus = health ?: state.healthStatus,
                connectionState = nextConn,
                statusNotice = notice,
            )
        }
    }
}

internal suspend fun AgxViewModel.performLaunchAndAwaitEmbeddedBridge(appContext: Context, restart: Boolean) {
    if (restart) {
        bridgeClient.disconnect()
    }
    val initialPort = AgxRuntimeService.activePort.value
    val alreadyRunning = !restart && AgxRuntimeService.daemonState.value is DaemonState.Running
    bridgeClient.updatePort(initialPort)
    _uiState.update {
        it.copy(
            activeBridgePort = initialPort,
            connectionState = if (alreadyRunning) ConnectionState.Connecting else ConnectionState.StartingRuntime,
        )
    }
    if (restart) {
        AgxRuntimeService.restartBridge(appContext)
    } else if (!alreadyRunning) {
        AgxRuntimeService.startBridge(appContext)
    }
    bridgeClient.updatePort(AgxRuntimeService.activePort.value)

    if (alreadyRunning) {
        val quickHealth = bridgeClient.fetchHealth().getOrNull()
        if (quickHealth != null) {
            bootstrapBridge(prefetchedHealth = quickHealth)
            return
        }
    }

    repeat(45) { attempt ->
        val daemon = AgxRuntimeService.daemonState.value
        if (daemon is DaemonState.Error) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.Error(
                        code = "runtime_error",
                        message = daemon.message,
                    ),
                )
            }
            return
        }
        val livePort = AgxRuntimeService.activePort.value
        bridgeClient.updatePort(livePort)
        if (_uiState.value.activeBridgePort != livePort) {
            _uiState.update { it.copy(activeBridgePort = livePort) }
        }
        if (daemon is DaemonState.Running || attempt >= 5) {
            val health = bridgeClient.fetchHealth().getOrNull()
            if (health != null) {
                bootstrapBridge(prefetchedHealth = health)
                return
            }
        }
        delay(if (attempt < 15) 100L else 180L)
    }
    val finalDaemon = AgxRuntimeService.daemonState.value
    if (finalDaemon is DaemonState.Error) {
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.Error(
                    code = "runtime_error",
                    message = finalDaemon.message,
                ),
            )
        }
        return
    }
    val finalPort = AgxRuntimeService.activePort.value
    bridgeClient.updatePort(finalPort)
    if (_uiState.value.activeBridgePort != finalPort) {
        _uiState.update { it.copy(activeBridgePort = finalPort) }
    }
    bootstrapBridge()
}

internal fun AgxViewModel.performSignInWithGoogle(context: Context, urlOverride: String? = null) {
    viewModelScope.launch {
        isManualOAuthPending = true
        val wasAuthed = wasAuthenticatedBeforeOAuth ||
            (_uiState.value.healthStatus?.authenticated == true && _uiState.value.connectionState is ConnectionState.Ready)
        wasAuthenticatedBeforeOAuth = wasAuthed
        _uiState.update { it.copy(authErrorMessage = null) }
        val forceFreshLogin = urlOverride.isNullOrBlank()
        val targetUrl = if (!forceFreshLogin) {
            urlOverride?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }
        } else {
            val response = bridgeClient.startOAuthLogin(force = true).getOrNull()
            response?.url?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }
        } ?: urlOverride?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }

        if (targetUrl == null) {
            isManualOAuthPending = false
            wasAuthenticatedBeforeOAuth = false
            _uiState.update {
                it.copy(
                    canCancelAuth = false,
                    statusNotice = "Could not obtain Google OAuth URL from local bridge. Confirm agy is installed and bridge token is set.",
                )
            }
            return@launch
        }

        when (val result = OAuthTabHelper.launchOAuthUrl(context, targetUrl)) {
            OAuthTabHelper.OAuthLaunchResult.LaunchedCustomTab,
            OAuthTabHelper.OAuthLaunchResult.LaunchedExternalBrowser,
            -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.AuthRequired(targetUrl),
                        canCancelAuth = wasAuthed,
                        statusNotice = "Copy the code from browser, return here, and paste it below.",
                    )
                }
            }
            is OAuthTabHelper.OAuthLaunchResult.InvalidUrl -> {
                isManualOAuthPending = false
                wasAuthenticatedBeforeOAuth = false
                _uiState.update { it.copy(canCancelAuth = false, statusNotice = result.reason) }
            }
            is OAuthTabHelper.OAuthLaunchResult.Failed -> {
                isManualOAuthPending = false
                wasAuthenticatedBeforeOAuth = false
                _uiState.update { it.copy(canCancelAuth = false, statusNotice = result.reason) }
            }
        }
    }
}

internal fun AgxViewModel.performCancelManualOAuth() {
    val wasAuthed = wasAuthenticatedBeforeOAuth
    isManualOAuthPending = false
    wasAuthenticatedBeforeOAuth = false
    viewModelScope.launch {
        bridgeClient.cancelOAuthLogin()
    }
    _uiState.update { state ->
        state.copy(
            canCancelAuth = false,
            authErrorMessage = null,
            isSubmittingAuthCode = false,
            connectionState = if (wasAuthed || state.healthStatus?.authenticated == true) {
                ConnectionState.Ready
            } else {
                state.connectionState
            },
            statusNotice = "Re-authentication cancelled.",
        )
    }
}

internal fun AgxViewModel.performSubmitOAuthCode(rawCode: String) {
    val cleaned = rawCode.trim()
    if (cleaned.isEmpty()) {
        _uiState.update {
            it.copy(authErrorMessage = "Paste the Google authorization code first.")
        }
        return
    }
    if (_uiState.value.isSubmittingAuthCode) return
    viewModelScope.launch {
        _uiState.update {
            it.copy(
                isSubmittingAuthCode = true,
                authErrorMessage = null,
            )
        }
        val result = bridgeClient.submitOAuthCode(cleaned)
        val response = result.getOrNull()
        if (response != null && response.ok) {
            isManualOAuthPending = false
            wasAuthenticatedBeforeOAuth = false
            _uiState.update { state ->
                state.copy(
                    isSubmittingAuthCode = false,
                    authErrorMessage = null,
                    canCancelAuth = false,
                    healthStatus = (state.healthStatus ?: HealthStatus()).copy(
                        ok = true,
                        authenticated = true,
                    ),
                    connectionState = ConnectionState.Ready,
                    statusNotice = "Google sign-in completed.",
                )
            }
            bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
            refreshModelsInternal()
            refreshStatsInternal(_uiState.value.selectedStatsRange)
            refreshQuotaInternal()
        } else {
            val errMsg = BridgeProtocol.redactSecrets(
                response?.error?.takeIf { it.isNotBlank() }
                    ?: result.exceptionOrNull()?.message
                    ?: "Failed to verify authorization code.",
            )
            _uiState.update {
                it.copy(
                    isSubmittingAuthCode = false,
                    authErrorMessage = errMsg,
                )
            }
        }
    }
}


internal fun AgxViewModel.performSetBridgeToken(rawToken: String) {
    val extracted = BridgeProtocol.extractPairingToken(rawToken)
    val cleaned = extracted ?: rawToken.trim()
    prefs.edit().putString(KEY_BRIDGE_TOKEN, cleaned).apply()
    bridgeClient.updateToken(cleaned)
    if (cleaned.isNotEmpty()) {
        externalBridgeOverride = true
        bridgeClient.updatePort(BridgeProtocol.DEFAULT_PORT)
    } else {
        externalBridgeOverride = false
        bridgeClient.updatePort(AgxRuntimeService.activePort.value)
    }
    val activePort = if (externalBridgeOverride) {
        BridgeProtocol.DEFAULT_PORT
    } else {
        AgxRuntimeService.activePort.value
    }
    _uiState.update {
        it.copy(
            activeBridgePort = activePort,
            hasBridgeToken = cleaned.isNotEmpty(),
            statusNotice = if (cleaned.isNotEmpty()) {
                "Local bridge token saved. Reconnecting..."
            } else {
                "Local bridge token cleared."
            },
        )
    }
    bridgeClient.disconnect()
    bootstrapBridge()
}

internal fun AgxViewModel.performPairFromUri(uri: Uri?): Boolean {
    val token = BridgeProtocol.extractPairingToken(uri?.toString()) ?: return false
    setBridgeToken(token)
    _uiState.update { it.copy(statusNotice = "Paired external bridge token. Connecting...") }
    return true
}

internal fun AgxViewModel.performPasteBridgeTokenFromClipboard(context: Context): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = clipboard?.primaryClip
    if (clip == null || clip.itemCount <= 0) {
        _uiState.update { it.copy(statusNotice = "Clipboard is empty.") }
        return false
    }
    for (i in 0 until clip.itemCount) {
        val text = clip.getItemAt(i).coerceToText(context)?.toString()?.trim().orEmpty()
        val token = BridgeProtocol.extractPairingToken(text)
        if (token != null) {
            setBridgeToken(token)
            return true
        }
    }
    _uiState.update { it.copy(statusNotice = "No bridge token or pairing link found in clipboard.") }
    return false
}

internal fun AgxViewModel.performCheckCliUpdate() {
    viewModelScope.launch {
        val health = bridgeClient.fetchHealth().getOrNull()
        if (health != null) {
            _uiState.update {
                it.copy(
                    healthStatus = health,
                    statusNotice = "Running agy ${health.agyVersion.ifBlank { "unknown" }} (ACP v${health.protocolVersion}) in embedded PRoot.",
                )
            }
        } else {
            _uiState.update {
                it.copy(statusNotice = "Bridge unreachable on ${BridgeProtocol.LOOPBACK_HOST}:${it.activeBridgePort}. Start embedded runtime first.")
            }
        }
    }
}

