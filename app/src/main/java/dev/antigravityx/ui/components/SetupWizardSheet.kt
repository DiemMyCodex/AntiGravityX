package dev.antigravityx.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.runtime.RuntimeInstallState
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.roundToInt

/**
 * Obsidian-Prism frosted bottom sheet guiding standalone PRoot runtime onboarding:
 * 1) Shared storage permission for Documents/AntigravityX/
 * 2) Local bundle import, SAF .tar.gz picker, or clean Ubuntu 24.04 + Node.js download
 */
@Composable
fun SetupWizardSheet(
    installState: RuntimeInstallState,
    hasStoragePermission: Boolean,
    hasLocalImportBundle: Boolean,
    onImportLocalBundle: () -> Unit,
    onImportUri: (Uri) -> Unit,
    onDownloadCleanRootfs: () -> Unit,
    onRetryCheck: () -> Unit,
    onStartRuntime: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isInstalling = installState is RuntimeInstallState.Installing

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onImportUri(uri)
        }
    }

    AgxFrostedBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AgxSpacing.lg)
                .padding(bottom = AgxSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        colors.accentPrismBlue.copy(alpha = 0.24f),
                                        colors.accentPrimary.copy(alpha = 0.24f),
                                    ),
                                ),
                                shape = RoundedCornerShape(AgxRadius.sm),
                            )
                            .border(
                                width = 1.dp,
                                color = colors.accentPrimary.copy(alpha = 0.42f),
                                shape = RoundedCornerShape(AgxRadius.sm),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Standalone Runtime Setup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Embedded Ubuntu PRoot & bridge runtime",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = AgxSpacing.minTapTarget, minHeight = AgxSpacing.minTapTarget)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dismiss()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.80f))
                            .border(1.dp, colors.borderHairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close setup wizard",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Step 1: Shared Storage Card
            WizardCardContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AgxSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = colors.accentPrismBlue,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "1. Shared Workspace Storage",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (hasStoragePermission) {
                            OpticalPill(
                                containerColor = colors.successSurface,
                                borderColor = colors.success.copy(alpha = 0.45f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.success,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Granted",
                                        style = AgxTextStyles.badge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.success,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else {
                            OpticalPill(
                                containerColor = colors.warningSurface,
                                borderColor = colors.warning.copy(alpha = 0.45f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "Required",
                                    style = AgxTextStyles.badge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.warning,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        text = "Allow All-Files access for Documents/AntigravityX/ so workspaces, imported rootfs bundles, and exports survive app updates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )

                    if (!hasStoragePermission) {
                        WizardActionButton(
                            label = "Grant Storage Access",
                            icon = Icons.Rounded.FolderOpen,
                            isPrimary = true,
                            enabled = !isInstalling,
                            onClick = {
                                val appIntent = Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                val launched = runCatching {
                                    context.startActivity(appIntent)
                                    true
                                }.getOrDefault(false)
                                if (!launched) {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                    }
                                }
                            },
                        )
                    }
                }
            }

            // Step 2: Runtime Bundle Card
            WizardCardContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AgxSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "2. Runtime Bundle",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (installState is RuntimeInstallState.Ready) {
                            OpticalPill(
                                containerColor = colors.successSurface,
                                borderColor = colors.success.copy(alpha = 0.45f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "Ready",
                                    style = AgxTextStyles.badge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.success,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        text = "Place agx-rootfs-bundle.tar.gz inside Documents/AntigravityX/import/, pick any .tar.gz bundle, or download a clean Ubuntu 24.04 ARM64 rootfs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )

                    // Live installation progress
                    AnimatedVisibility(visible = installState is RuntimeInstallState.Installing) {
                        val installing = installState as? RuntimeInstallState.Installing
                        if (installing != null) {
                            val clamped = installing.progress.coerceIn(0f, 1f)
                            val pct = (clamped * 100f).roundToInt()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(AgxRadius.sm))
                                    .background(colors.surfaceGlass)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.sm))
                                    .padding(AgxSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = installing.step.ifBlank { "Installing runtime..." },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(AgxSpacing.xs))
                                    Text(
                                        text = "$pct%",
                                        style = AgxTextStyles.badge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                                        maxLines = 1,
                                    )
                                }
                                if (clamped > 0f) {
                                    LinearProgressIndicator(
                                        progress = { clamped },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(AgxRadius.pill)),
                                        color = colors.accentPrimary,
                                        trackColor = colors.surfaceSubtle,
                                        strokeCap = StrokeCap.Round,
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(AgxRadius.pill)),
                                        color = colors.accentPrimary,
                                        trackColor = colors.surfaceSubtle,
                                        strokeCap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }

                    // Error display + Retry
                    AnimatedVisibility(visible = installState is RuntimeInstallState.Error) {
                        val err = installState as? RuntimeInstallState.Error
                        if (err != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(AgxRadius.sm))
                                    .background(colors.errorSurface)
                                    .border(1.dp, colors.error.copy(alpha = 0.40f), RoundedCornerShape(AgxRadius.sm))
                                    .padding(AgxSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = colors.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Installation failed",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.error,
                                    )
                                }
                                Text(
                                    text = err.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textPrimary,
                                )
                                WizardActionButton(
                                    label = "Retry",
                                    icon = Icons.Rounded.Refresh,
                                    isPrimary = false,
                                    enabled = true,
                                    onClick = onRetryCheck,
                                )
                            }
                        }
                    }

                    if (installState is RuntimeInstallState.Ready && hasStoragePermission) {
                        WizardActionButton(
                            label = "Start Embedded Runtime",
                            icon = Icons.Rounded.PlayArrow,
                            isPrimary = true,
                            enabled = true,
                            onClick = {
                                onStartRuntime()
                                dismiss()
                            },
                        )
                    }

                    if (hasLocalImportBundle) {
                        WizardActionButton(
                            label = "Import Local Bundle (agx-rootfs-bundle.tar.gz)",
                            icon = Icons.Rounded.Archive,
                            isPrimary = true,
                            enabled = !isInstalling,
                            onClick = onImportLocalBundle,
                        )
                    }

                    WizardActionButton(
                        label = "Pick .tar.gz File",
                        icon = Icons.Rounded.FolderOpen,
                        isPrimary = false,
                        enabled = !isInstalling,
                        onClick = {
                            documentPickerLauncher.launch(
                                arrayOf(
                                    "application/gzip",
                                    "application/x-gzip",
                                    "application/x-compressed-tar",
                                    "application/octet-stream",
                                    "*/*",
                                ),
                            )
                        },
                    )

                    WizardActionButton(
                        label = "Download Clean Ubuntu Rootfs",
                        icon = Icons.Rounded.CloudDownload,
                        isPrimary = !hasLocalImportBundle && installState !is RuntimeInstallState.Ready,
                        enabled = !isInstalling,
                        onClick = onDownloadCleanRootfs,
                    )
                }
            }
        }
    }
}

@Composable
private fun WizardCardContainer(
    content: @Composable () -> Unit,
) {
    val colors = AgxTheme.colors
    val cardShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.62f else 0.72f))
            .border(width = 1.dp, color = colors.borderHairline, shape = cardShape),
    ) {
        content()
    }
}

@Composable
private fun WizardActionButton(
    label: String,
    icon: ImageVector,
    isPrimary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed && enabled,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )

    val bgColor: Color
    val borderColor: Color
    val fgColor: Color
    if (isPrimary) {
        bgColor = if (enabled) colors.accentPrimary else colors.accentPrimary.copy(alpha = 0.45f)
        borderColor = bgColor
        fgColor = colors.textOnAccent
    } else {
        bgColor = colors.surfaceGlass
        borderColor = colors.borderHairline
        fgColor = if (enabled) colors.textPrimary else colors.textMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.6f
            }
            .clip(shape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(AgxSpacing.xs))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
