package dev.antigravityx.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable

object TermuxLauncher {
    const val TERMUX_PACKAGE: String = "com.termux"
    const val RUN_COMMAND_SERVICE_CLASS: String = "com.termux.app.RunCommandService"
    const val ACTION_RUN_COMMAND: String = "com.termux.RUN_COMMAND"
    const val EXTRA_COMMAND_PATH: String = "com.termux.RUN_COMMAND_PATH"
    const val EXTRA_ARGUMENTS: String = "com.termux.RUN_COMMAND_ARGUMENTS"
    const val EXTRA_WORKDIR: String = "com.termux.RUN_COMMAND_WORKDIR"
    const val EXTRA_BACKGROUND: String = "com.termux.RUN_COMMAND_BACKGROUND"
    const val EXTRA_SESSION_ACTION: String = "com.termux.RUN_COMMAND_SESSION_ACTION"

    const val TERMUX_HOME: String = "/data/data/com.termux/files/home"
    const val TERMUX_BASH: String = "/data/data/com.termux/files/usr/bin/bash"
    const val DEFAULT_BRIDGE_SCRIPT: String = "$TERMUX_HOME/.antigravityx/termux-start-bridge.sh"
    const val DEFAULT_SETUP_COMMAND: String =
        "bash /root/workspaces/AntiGravityX/scripts/termux-setup.sh 2>/dev/null || " +
            "proot-distro login ubuntu --shared-tmp -- bash /root/workspaces/AntiGravityX/scripts/termux-setup.sh"

    fun openTermuxApp(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    @Immutable
    sealed interface LaunchResult {
        data object Launched : LaunchResult
        data object TermuxNotInstalled : LaunchResult

        @Immutable
        data class PermissionDenied(val reason: String) : LaunchResult

        @Immutable
        data class Failed(val reason: String) : LaunchResult
    }

    fun buildRunCommandIntent(
        scriptPath: String = DEFAULT_BRIDGE_SCRIPT,
        arguments: List<String> = emptyList(),
        workdir: String = TERMUX_HOME,
        background: Boolean = true,
    ): Intent = Intent(ACTION_RUN_COMMAND).apply {
        component = ComponentName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE_CLASS)
        putExtra(EXTRA_COMMAND_PATH, scriptPath)
        if (arguments.isNotEmpty()) {
            putExtra(EXTRA_ARGUMENTS, arguments.toTypedArray())
        }
        putExtra(EXTRA_WORKDIR, workdir)
        putExtra(EXTRA_BACKGROUND, background)
        putExtra(EXTRA_SESSION_ACTION, "0")
    }

    fun wakeBridge(
        context: Context,
        scriptPath: String = DEFAULT_BRIDGE_SCRIPT,
        arguments: List<String> = emptyList(),
    ): LaunchResult {
        val intent = buildRunCommandIntent(
            scriptPath = scriptPath,
            arguments = arguments,
            workdir = TERMUX_HOME,
            background = true,
        )
        return try {
            val component = context.startForegroundService(intent)
            if (component != null) {
                LaunchResult.Launched
            } else {
                LaunchResult.TermuxNotInstalled
            }
        } catch (_: ActivityNotFoundException) {
            LaunchResult.TermuxNotInstalled
        } catch (se: SecurityException) {
            LaunchResult.PermissionDenied(
                reason = se.message?.takeIf { it.isNotBlank() }
                    ?: "Grant com.termux.permission.RUN_COMMAND and enable allow-external-apps=true in Termux",
            )
        } catch (ise: IllegalStateException) {
            LaunchResult.Failed(
                reason = ise.message?.takeIf { it.isNotBlank() }
                    ?: "System blocked background launch of Termux service",
            )
        } catch (e: Exception) {
            LaunchResult.Failed(
                reason = e.message?.takeIf { it.isNotBlank() }
                    ?: "Unexpected error launching Termux bridge",
            )
        }
    }
}
