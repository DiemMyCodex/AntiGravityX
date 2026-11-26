package dev.antigravityx.data

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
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
        toolbarColor: Int? = null,
    ): OAuthLaunchResult {
        val trimmed = url.trim()
        if (!isValidOAuthUrl(trimmed)) {
            return OAuthLaunchResult.InvalidUrl("OAuth URL must use https:// with a valid host")
        }

        val androidUri = Uri.parse(trimmed)
        val customTabsBuilder = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)

        if (toolbarColor != null) {
            customTabsBuilder.setDefaultColorSchemeParams(
                CustomTabColorSchemeParams.Builder()
                    .setToolbarColor(toolbarColor)
                    .build(),
            )
        }

        val customTabsIntent = customTabsBuilder.build()
        if (context !is Activity) {
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            customTabsIntent.launchUrl(context, androidUri)
            OAuthLaunchResult.LaunchedCustomTab
        } catch (_: ActivityNotFoundException) {
            launchExternalFallback(context, androidUri)
        } catch (_: SecurityException) {
            launchExternalFallback(context, androidUri)
        }
    }

    private fun launchExternalFallback(context: Context, uri: Uri): OAuthLaunchResult {
        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(fallbackIntent)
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
