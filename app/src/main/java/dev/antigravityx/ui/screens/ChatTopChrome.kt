package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.model.TurnState
import dev.antigravityx.runtime.ProotCommandBuilder
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.sin

@Composable
internal fun ChatTopBar(
    title: String,
    workspaceCwd: String,
    connectionState: ConnectionState,
    turnState: TurnState,
    swarmSnapshot: SwarmSnapshot?,
    showSwarmReopenPill: Boolean,
    onOpenSwarmBoard: () -> Unit,
    onOpenDrawer: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val shortCwd = remember(workspaceCwd) { formatShortCwd(workspaceCwd) }
    val (dotColor, statusText) = connectionPillSpec(connectionState, colors)
    val isPulseActive = connectionState is ConnectionState.Connecting ||
        connectionState is ConnectionState.StartingRuntime ||
        turnState.isActive
    val menuInteraction = remember { MutableInteractionSource() }
    val menuPressed by menuInteraction.collectIsPressedAsState()
    val menuScale by rememberPressScaleState(
        pressed = menuPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.92f,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(AgxSpacing.minTapTarget)
                .graphicsLayer {
                    scaleX = menuScale
                    scaleY = menuScale
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = menuInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenDrawer()
                    },
                )
                .semantics { contentDescription = "Open sessions drawer" },
            contentAlignment = Alignment.Center,
        ) {
            if (isClaudeDark) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceGlass)
                        .border(1.dp, colors.borderHairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val stroke = 1.9.dp.toPx()
                        val yTop = size.height * 0.34f
                        val yBottom = size.height * 0.66f
                        drawLine(
                            color = colors.textPrimary,
                            start = Offset(size.width * 0.14f, yTop),
                            end = Offset(size.width * 0.86f, yTop),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = colors.textPrimary,
                            start = Offset(size.width * 0.14f, yBottom),
                            end = Offset(size.width * 0.64f, yBottom),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = "Open sessions drawer",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = AgxSpacing.xs),
        ) {
            AnimatedContent(
                targetState = title,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val enterSpec = if (isClaudeDark) AgxMotion.claudeGlideSpec<Float>(false) else AgxMotion.standardSpec(false)
                        val exitSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec<Float>(false) else AgxMotion.snappySpec(false)
                        val slideSpec = if (isClaudeDark) AgxMotion.claudeGlideSpec<androidx.compose.ui.unit.IntOffset>(false) else AgxMotion.standardSpec(false)
                        (fadeIn(enterSpec) + slideInVertically(slideSpec) { it / 4 }) togetherWith
                            (fadeOut(exitSpec) + slideOutVertically(slideSpec) { -it / 4 })
                    }
                },
                label = "agx_topbar_title",
            ) { currentTitle ->
                Text(
                    text = currentTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isClaudeDark) FontWeight.SemiBold else MaterialTheme.typography.titleMedium.fontWeight,
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (shortCwd.isNotEmpty()) {
                Text(
                    text = shortCwd,
                    style = AgxTextStyles.codeInline,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val swarmAccent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        val isSwarmActive = swarmSnapshot?.active == true
        if ((showSwarmReopenPill && isSwarmActive && swarmSnapshot != null) || !isSwarmActive) {
            OpticalPill(
                containerColor = if (isSwarmActive) {
                    swarmAccent.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
                } else {
                    colors.surfaceGlass
                },
                borderColor = if (isSwarmActive) {
                    swarmAccent.copy(alpha = 0.45f)
                } else {
                    colors.borderHairline
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenSwarmBoard()
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isSwarmActive && swarmSnapshot != null && swarmSnapshot.workingCount > 0) {
                        OndaOrbitalPulse(
                            isActive = true,
                            color = colors.success,
                            modifier = Modifier.size(13.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = "Open Swarm Studio (Alt+S)",
                            tint = if (isSwarmActive) swarmAccent else colors.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = if (isSwarmActive && swarmSnapshot != null) {
                            "${swarmSnapshot.members.size}"
                        } else {
                            "Swarm"
                        },
                        style = AgxTextStyles.badge,
                        color = if (isSwarmActive) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        OpticalPill(
            containerColor = colors.surfaceGlass,
            borderColor = colors.borderHairline,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OndaOrbitalPulse(
                    isActive = isPulseActive,
                    color = dotColor,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = statusText,
                    style = AgxTextStyles.badge,
                    color = colors.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(modifier = Modifier.width(AgxSpacing.xs))
    }
}

@Composable
internal fun ConnectionBanner(
    state: ConnectionState,
    onStartRuntime: () -> Unit,
    onOpenSetupWizard: () -> Unit,
    onSignInWithGoogle: (String) -> Unit,
    onRetryConnection: () -> Unit,
    activePort: Int = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
    isSubmittingAuthCode: Boolean = false,
    authErrorMessage: String? = null,
    canCancelAuth: Boolean = false,
    onSubmitAuthCode: (String) -> Unit = {},
    onCancelAuth: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val bridgeEndpoint = "${BridgeProtocol.LOOPBACK_HOST}:$activePort"
    val title: String
    val subtitle: String
    val actionLabel: String?
    val onAction: (() -> Unit)?
    val accent: Color

    when (state) {
        ConnectionState.Disconnected -> {
            title = "Embedded runtime stopped"
            subtitle = "Start the Ubuntu PRoot bridge on $bridgeEndpoint."
            actionLabel = "Start Runtime"
            onAction = onStartRuntime
            accent = colors.warning
        }
        ConnectionState.SetupRequired -> {
            title = "Runtime setup required"
            subtitle = "Grant Documents storage access and import or install the Ubuntu rootfs."
            actionLabel = "Setup Runtime"
            onAction = onOpenSetupWizard
            accent = colors.accentPrimary
        }
        ConnectionState.StartingRuntime -> {
            title = "Starting Ubuntu PRoot runtime..."
            subtitle = "Launching embedded bridge on $bridgeEndpoint..."
            actionLabel = null
            onAction = null
            accent = colors.accentPrismBlue
        }
        ConnectionState.Connecting -> {
            title = "Connecting to bridge"
            subtitle = "Syncing session and live models..."
            actionLabel = null
            onAction = null
            accent = colors.accentPrismBlue
        }
        is ConnectionState.AuthRequired -> {
            title = "Google sign-in required"
            subtitle = "1. Open Google login & copy the code. 2. Paste it below."
            actionLabel = "Sign in with Google"
            onAction = { onSignInWithGoogle(state.url) }
            accent = colors.accentPrimary
        }
        is ConnectionState.Error -> {
            title = "Bridge error (${state.code.ifBlank { "connection" }})"
            subtitle = state.message.ifBlank { "Unable to reach local bridge." }
            actionLabel = "Retry"
            onAction = onRetryConnection
            accent = colors.error
        }
        ConnectionState.Ready -> return
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 20.dp,
        elevation = AgxElevation.card,
        frostedBackdrop = true,
        contentPadding = PaddingValues(AgxSpacing.md),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xxs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actionLabel != null && onAction != null) {
                val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                val actionInteraction = remember { MutableInteractionSource() }
                val pressed by actionInteraction.collectIsPressedAsState()
                val pressScale by rememberPressScaleState(
                    pressed = pressed,
                    reducedMotion = reducedMotion,
                    pressedScale = 0.96f,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(shape)
                        .background(colors.accentPrimary)
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAction()
                            },
                        )
                        .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textOnAccent,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (state is ConnectionState.AuthRequired) {
                var draftAuthCode by rememberSaveable(state.url) { mutableStateOf("") }
                val canSubmit = draftAuthCode.trim().isNotEmpty() && !isSubmittingAuthCode

                OutlinedTextField(
                    value = draftAuthCode,
                    onValueChange = { draftAuthCode = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmittingAuthCode,
                    singleLine = true,
                    shape = RoundedCornerShape(AgxRadius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accentPrimary,
                        unfocusedBorderColor = colors.borderHairline,
                        cursorColor = colors.accentPrimary,
                    ),
                    placeholder = {
                        Text(
                            text = "Paste Google code (4/0A... or URL)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canSubmit) onSubmitAuthCode(draftAuthCode)
                        },
                    ),
                )

                if (!authErrorMessage.isNullOrBlank()) {
                    SelectionContainer {
                        Text(
                            text = authErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    if (canCancelAuth) {
                        OpticalPill(
                            modifier = Modifier.defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.borderHairline,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = {
                                if (!isSubmittingAuthCode) onCancelAuth()
                            },
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    OpticalPill(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        onClick = {
                            if (!isSubmittingAuthCode) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = clipboard?.primaryClip?.getItemAt(0)
                                    ?.coerceToText(context)?.toString()?.trim().orEmpty()
                                if (clipText.isNotEmpty()) {
                                    draftAuthCode = clipText
                                }
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Paste Code",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }

                    val submitShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                            .clip(submitShape)
                            .background(if (canSubmit) colors.accentPrimary else colors.surfaceSubtle)
                            .clickable(
                                enabled = canSubmit,
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSubmitAuthCode(draftAuthCode)
                                },
                            )
                            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isSubmittingAuthCode) "Verifying..." else "Verify Code",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSubmit) colors.textOnAccent else colors.textMuted,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)

internal fun connectionPillSpec(state: ConnectionState, colors: AgxColors): Pair<Color, String> = when (state) {
    ConnectionState.Ready -> colors.success to "Ready"
    ConnectionState.Connecting -> colors.accentPrismBlue to "Connecting"
    ConnectionState.StartingRuntime -> colors.accentPrismBlue to "Starting"
    ConnectionState.SetupRequired -> colors.warning to "Setup"
    is ConnectionState.AuthRequired -> colors.warning to "Sign in"
    ConnectionState.Disconnected -> colors.textMuted to "Stopped"
    is ConnectionState.Error -> colors.error to "Error"
}

internal fun formatShortCwd(cwd: String): String {
    val trimmed = cwd.trim().trimEnd('/')
    if (trimmed.isEmpty()) return ""
    val idx = trimmed.lastIndexOf('/')
    return if (idx >= 0 && idx < trimmed.lastIndex) trimmed.substring(idx + 1) else trimmed
}
