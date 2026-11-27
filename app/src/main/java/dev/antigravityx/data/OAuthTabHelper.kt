package dev.antigravityx.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import java.net.URI

object OAuthTabHelper {

    @Immutable
    sealed interface OAuthLaunchResult {
        data object LaunchedCustomTab : OAuthLaunchResult
        data object LaunchedExternalBrowser : OAuthLaunchResult

        @Immutable
        data class InvalidUrl(val reason: String) : OAuthLaunchResult

        @Immutable
        data class Failed(val reason: String) : OAuthLaunchResult
    }

    fun isValidOAuthUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme ?: return false
        val host = parsed.host
        return scheme.equals("https", ignoreCase = true) && !host.isNullOrBlank()
    }

    fun launchOAuthUrl(
        context: Context,
        url: String,
        @Suppress("UNUSED_PARAMETER") toolbarColor: Int? = null,
    ): OAuthLaunchResult {
        val trimmed = url.trim()
        if (!isValidOAuthUrl(trimmed)) {
            return OAuthLaunchResult.InvalidUrl("OAuth URL must use https:// with a valid host")
        }

        val androidUri = Uri.parse(trimmed)
        return launchExternalBrowser(context, androidUri)
    }

    private fun launchExternalBrowser(context: Context, uri: Uri): OAuthLaunchResult {
        val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(browserIntent)
            OAuthLaunchResult.LaunchedExternalBrowser
        } catch (_: ActivityNotFoundException) {
            OAuthLaunchResult.Failed("No browser application available to complete OAuth sign-in")
        } catch (se: SecurityException) {
            OAuthLaunchResult.Failed(
                se.message?.takeIf { it.isNotBlank() } ?: "Unable to launch browser for OAuth sign-in",
            )
        }
    }
}
