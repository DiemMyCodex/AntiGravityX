package dev.antigravityx.runtime

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

object AgxRuntimeClient {
    private val _daemonState = MutableStateFlow<DaemonState>(DaemonState.Stopped)
    val daemonState: StateFlow<DaemonState> = _daemonState.asStateFlow()

    private val _activePort = MutableStateFlow(ProotCommandBuilder.DEFAULT_BRIDGE_PORT)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _wakeLockHeld = MutableStateFlow(false)
    val wakeLockHeld: StateFlow<Boolean> = _wakeLockHeld.asStateFlow()

    private val connectionLock = Any()
    private val lastTurnActive = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var serviceMessenger: Messenger? = null

    @Volatile
    private var isBound: Boolean = false

    @Volatile
    private var expectingStop: Boolean = false

    private val incomingMessenger: Messenger by lazy {
        Messenger(
            Handler(Looper.getMainLooper()) { msg ->
                if (msg.what == RuntimeIpcContract.MSG_STATE_SNAPSHOT) {
                    val snapshot = RuntimeIpcContract.bundleToSnapshot(msg.data)
                    if (snapshot != null) {
                        applySnapshot(snapshot)
                        if (snapshot.daemonState is DaemonState.Stopped || snapshot.daemonState is DaemonState.Error) {
                            unbindQuietly()
                        }
                    }
                    true
                } else {
                    false
                }
            },
        )
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val remote = binder?.let(::Messenger)
            synchronized(connectionLock) {
                serviceMessenger = remote
            }
            if (remote != null) {
                sendRegister(remote)
                if (lastTurnActive.get()) {
                    sendMessage(remote, RuntimeIpcContract.MSG_SET_TURN_ACTIVE, arg1 = 1)
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(connectionLock) {
                serviceMessenger = null
            }
            _daemonState.value = DaemonState.Stopped
        }

        override fun onBindingDied(name: ComponentName?) {
            synchronized(connectionLock) {
                serviceMessenger = null
            }
            unbindQuietly()
            _daemonState.value = DaemonState.Stopped
        }
    }

    fun attach(context: Context) {
        val app = context.applicationContext
        appContext = app
        expectingStop = false
        val persisted = RuntimeStateStore.read(app)
        if (persisted != null) {
            _activePort.value = persisted.activePort
            _wakeLockHeld.value = persisted.holdWakeLockPref
        } else {
            _wakeLockHeld.value = RuntimeStateStore.readHoldWakeLockPref(app)
        }
        bindIfRunning(app)
    }

    fun detach() {
        val remote = synchronized(connectionLock) { serviceMessenger }
        if (remote != null) {
            sendUnregister(remote)
        }
        unbindQuietly()
    }

    fun isWakeLockPreferenceEnabled(context: Context): Boolean =
        RuntimeStateStore.readHoldWakeLockPref(context.applicationContext)

    fun setWakeLockEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        appContext = app
        _wakeLockHeld.value = enabled
        val remote = synchronized(connectionLock) { serviceMessenger }
        if (remote != null && sendMessage(remote, RuntimeIpcContract.MSG_SET_WAKE_LOCK, arg1 = if (enabled) 1 else 0)) {
            return
        }
        val state = _daemonState.value
        if (state is DaemonState.Running || state is DaemonState.Starting) {
            AgxRuntimeService.dispatchWakeLockIntent(app, enabled)
        } else {
            RuntimeStateStore.writeHoldWakeLockPref(app, enabled)
        }
    }

    fun setTurnActive(context: Context, active: Boolean) {
        lastTurnActive.set(active)
        val app = context.applicationContext
        appContext = app
        val remote = synchronized(connectionLock) { serviceMessenger }
        if (remote != null && sendMessage(remote, RuntimeIpcContract.MSG_SET_TURN_ACTIVE, arg1 = if (active) 1 else 0)) {
            return
        }
        val state = _daemonState.value
        if (state is DaemonState.Running || state is DaemonState.Starting) {
            bindIfRunning(app)
        }
    }

    fun startBridge(context: Context) {
        val app = context.applicationContext
        appContext = app
        expectingStop = false
        AgxRuntimeService.startBridge(app)
        bindIfRunning(app)
    }

    fun restartBridge(context: Context) {
        val app = context.applicationContext
        appContext = app
        expectingStop = false
        AgxRuntimeService.restartBridge(app)
        bindIfRunning(app)
    }

    fun stopBridge(context: Context) {
        val app = context.applicationContext
        appContext = app
        expectingStop = true
        val remote = synchronized(connectionLock) { serviceMessenger }
        if (remote != null) {
            sendUnregister(remote)
        }
        unbindQuietly()
        AgxRuntimeService.stopBridge(app)
        _daemonState.value = DaemonState.Stopped
    }

    fun readRecentLogTail(context: Context, maxLines: Int = 60): String =
        AgxRuntimeService.readRecentLogTail(context, maxLines)

    internal fun applySnapshot(snapshot: RuntimeSnapshot) {
        if (expectingStop && snapshot.daemonState !is DaemonState.Stopped) {
            return
        }
        _activePort.value = snapshot.activePort
        _wakeLockHeld.value = snapshot.holdWakeLockPref
        _daemonState.value = snapshot.daemonState
    }

    private fun bindIfRunning(app: Context) {
        synchronized(connectionLock) {
            if (isBound) {
                val remote = serviceMessenger
                if (remote != null) {
                    sendRegister(remote)
                }
                return
            }
            val intent = Intent(app, AgxRuntimeService::class.java)
            val bound = runCatching {
                app.bindService(intent, serviceConnection, Context.BIND_IMPORTANT)
            }.getOrDefault(false)
            isBound = bound
        }
    }

    private fun unbindQuietly() {
        val app = appContext
        synchronized(connectionLock) {
            serviceMessenger = null
            if (!isBound || app == null) {
                isBound = false
                return
            }
            isBound = false
            runCatching { app.unbindService(serviceConnection) }
        }
    }

    private fun sendRegister(remote: Messenger): Boolean = runCatching {
        val message = Message.obtain(null, RuntimeIpcContract.MSG_REGISTER_CLIENT)
        message.replyTo = incomingMessenger
        remote.send(message)
        true
    }.getOrDefault(false)

    private fun sendUnregister(remote: Messenger) {
        runCatching {
            val message = Message.obtain(null, RuntimeIpcContract.MSG_UNREGISTER_CLIENT)
            message.replyTo = incomingMessenger
            remote.send(message)
        }
    }

    private fun sendMessage(remote: Messenger, what: Int, arg1: Int = 0): Boolean = runCatching {
        val message = Message.obtain(null, what, arg1, 0)
        remote.send(message)
        true
    }.getOrDefault(false)
}
