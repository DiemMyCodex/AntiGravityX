package dev.antigravityx.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    turnState: TurnState,
    contextUsage: ContextUsage,
    selectedModel: ModelInfo?,
    selectedEffort: EffortLevel,
    agentMode: AgentMode,
    onOpenModelPicker: () -> Unit,
    onCycleAgentMode: () -> Unit,
    modifier: Modifier = Modifier,
    availableCommands: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
    isSendEnabled: Boolean = true,
    onContextVialClick: (() -> Unit)? = null,
    onQuickCompact: (() -> Unit)? = null,
    isModelPickerOpen: Boolean = false,
    isContextOpen: Boolean = false,
    tps: Float? = null,
    ttftSeconds: Float? = null,
    activeSubagents: Int = 0,
    pendingAttachments: ImmutableList<ImageAttachment> = persistentListOf(),
    onAttachImages: ((List<Uri>) -> Unit)? = null,
    onPasteImage: (() -> Unit)? = null,
    onRemoveAttachment: ((String) -> Unit)? = null,
    quotaBuckets: ImmutableList<QuotaBucket> = persistentListOf(),
    isQuotaLoading: Boolean = false,
    onRefreshQuota: (() -> Unit)? = null,
    onDockHeightChanged: ((Int) -> Unit)? = null,
    isSwarmActive: Boolean = false,
    orchestratorConfig: OrchestratorConfig = OrchestratorConfig(),
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    var isFocused by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var dismissedSlashText by remember { mutableStateOf<String?>(null) }

    val textFieldState = rememberTextFieldState(initialText = text)
    val latestText by rememberUpdatedState(text)
    val latestOnTextChange by rememberUpdatedState(onTextChange)
    val latestOnAttachImages by rememberUpdatedState(onAttachImages)
    val latestOnSend by rememberUpdatedState(onSend)

    val isTyping = isFocused && text.isNotBlank()
    val canSend = isSendEnabled && (text.isNotBlank() || pendingAttachments.isNotEmpty())
    val latestCanSend by rememberUpdatedState(canSend)

    val isTypingSlash = text.startsWith("/") && !text.contains(' ') && !text.contains('\n')
    val slashPopupVisible = availableCommands.isNotEmpty() && isTypingSlash && dismissedSlashText != text
    val slashQuery = if (isTypingSlash) text.removePrefix("/") else ""

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { updated ->
                if (updated != latestText) {
                    if (updated != dismissedSlashText) {
                        dismissedSlashText = null
                    }
                    latestOnTextChange(updated)
                }
            }
    }

    LaunchedEffect(text) {
        if (textFieldState.text.toString() != text) {
            textFieldState.setTextAndPlaceCursorAtEnd(text)
        }
    }

    val receiveContentListener = remember {
        ReceiveContentListener { transferableContent ->
            if (!transferableContent.hasMediaType(MediaType.Image)) {
                transferableContent
            } else {
                val uris = mutableListOf<Uri>()
                val remaining = transferableContent.consume { item ->
                    val itemUri = item.uri
                    if (itemUri != null) {
                        uris.add(itemUri)
                        true
                    } else {
                        false
                    }
                }
                if (uris.isNotEmpty()) {
                    latestOnAttachImages?.invoke(uris)
                }
                remaining
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_ATTACHMENTS),
    ) { uris ->
        if (uris.isNotEmpty()) {
            latestOnAttachImages?.invoke(uris)
        }
    }

    val cleanModelName = remember(selectedModel?.label, selectedModel?.id, orchestratorConfig) {
        formatComposerModelLabel(selectedModel, orchestratorConfig)
    }

    val targetComposerBorderColor = if (isClaudeDark) {
        when {
            turnState.isActive -> colors.accentSecondary.copy(alpha = 0.52f)
            isFocused -> Color(0xFF42423D)
            else -> colors.borderHairline
        }
    } else {
        when {
            turnState.isStreaming -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.72f else 0.56f)
            turnState.isActive -> colors.accentSecondary.copy(alpha = if (colors.isDark) 0.62f else 0.48f)
            isFocused -> colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.54f else 0.44f)
            else -> Color.Unspecified
        }
    }
    val composerBorderColor = if (isClaudeDark) {
        animateColorAsState(
            targetValue = targetComposerBorderColor,
            animationSpec = AgxMotion.claudeCrispSpec(reducedMotion = reducedMotion),
            label = "agx_claude_composer_border",
        ).value
    } else {
        targetComposerBorderColor
    }

    val cardCorner = if (isClaudeDark) 26.dp else 22.dp

    val popupEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            expandVertically(
                animationSpec = AgxMotion.OndaBouncyIntSize,
            ) + fadeIn(
                animationSpec = AgxMotion.ondaSpring(),
            ) + slideInVertically(
                animationSpec = AgxMotion.ondaSpring(),
                initialOffsetY = { it / 4 },
            ) + scaleIn(
                animationSpec = AgxMotion.ondaSpring(),
                initialScale = 0.96f,
            )
        }
    }
    val popupExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            shrinkVertically(
                animationSpec = AgxMotion.SnappyIntSize,
            ) + fadeOut(
                animationSpec = AgxMotion.snappySpring(),
            ) + slideOutVertically(
                animationSpec = AgxMotion.snappySpring(),
                targetOffsetY = { it / 5 },
            ) + scaleOut(
                animationSpec = AgxMotion.snappySpring(),
                targetScale = 0.97f,
            )
        }
    }

    val stripEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            expandVertically(animationSpec = AgxMotion.standardSpring()) +
                fadeIn(animationSpec = AgxMotion.standardSpring())
        }
    }
    val stripExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            shrinkVertically(animationSpec = AgxMotion.snappySpring()) +
                fadeOut(animationSpec = AgxMotion.snappySpring())
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { clip = false }
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
    ) {
        AnimatedVisibility(
            visible = slashPopupVisible,
            enter = popupEnter,
            exit = popupExit,
        ) {
            SlashCommandPopup(
                commands = availableCommands,
                query = slashQuery,
                onSelectCommand = { cmd ->
                    dismissedSlashText = null
                    onTextChange("/${cmd.name} ")
                },
                onDismiss = {
                    if (isTypingSlash) {
                        dismissedSlashText = text
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AgxSpacing.xs),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { clip = false }
                .onSizeChanged { onDockHeightChanged?.invoke(it.height) },
        ) {
            if (!isClaudeDark) {
                PixelMascotBar(
                    turnState = turnState,
                    isTyping = isTyping,
                    modifier = Modifier
                        .padding(start = AgxSpacing.lg)
                        .graphicsLayer { clip = false },
                )
            }

            val activeGlint = remember { mutableFloatStateOf(0f) }
            val animateComposerRim = !isClaudeDark && turnState.isActive && !reducedMotion
            LaunchedEffect(animateComposerRim) {
                if (!animateComposerRim) {
                    activeGlint.floatValue = 0f
                    return@LaunchedEffect
                }
                var lastNanos = 0L
                while (this@LaunchedEffect.isActive) {
                    withFrameNanos { frameNanos ->
                        if (lastNanos != 0L) {
                            val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                            activeGlint.floatValue = (activeGlint.floatValue + dt * 0.45f) % 1f
                        }
                        lastNanos = frameNanos
                    }
                }
            }

            OpticalSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (animateComposerRim && size.width > 0f) {
                            val prog = activeGlint.floatValue
                            val bandW = size.width * 0.30f
                            val startX = -bandW + (size.width + bandW * 2f) * prog
                            val radiusPx = cardCorner.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        colors.accentPrimary.copy(alpha = if (colors.isDark) 0.10f else 0.07f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(startX, 0f),
                                    end = Offset(startX + bandW, size.height),
                                ),
                                cornerRadius = CornerRadius(radiusPx, radiusPx),
                            )
                        }
                    },
                cornerRadius = cardCorner,
                blurRadius = 22.dp,
                elevation = AgxElevation.floating,
                borderWidth = if (isClaudeDark) 1.dp else if (composerBorderColor != Color.Unspecified) 1.25.dp else 0.75.dp,
                borderColor = composerBorderColor,
                containerColor = if (isClaudeDark) colors.surfaceGlass else Color.Unspecified,
                elevated = !isClaudeDark,
                frostedBackdrop = !isClaudeDark,
                contentPadding = if (isClaudeDark) {
                    PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = 8.dp,
                        bottom = 6.dp,
                    )
                } else {
                    PaddingValues(
                        start = 4.dp,
                        end = 4.dp,
                        top = 6.dp,
                        bottom = 4.dp,
                    )
                },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = attachMenuOpen,
                        enter = stripEnter,
                        exit = stripExit,
                    ) {
                        InlineAttachBar(
                            attachmentCount = pendingAttachments.size,
                            onPickPhotos = {
                                attachMenuOpen = false
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onPasteImage = {
                                attachMenuOpen = false
                                onPasteImage?.invoke()
                            },
                        )
                    }

                    AnimatedVisibility(
                        visible = pendingAttachments.isNotEmpty(),
                        enter = stripEnter,
                        exit = stripExit,
                    ) {
                        PendingAttachmentStrip(
                            attachments = pendingAttachments,
                            onRemoveAttachment = { id -> onRemoveAttachment?.invoke(id) },
                        )
                    }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 36.dp)
                        .animateContentSize(
                            animationSpec = if (isClaudeDark) {
                                AgxMotion.claudeGlideIntSizeSpec(reducedMotion = reducedMotion)
                            } else {
                                AgxMotion.standardSpec(reducedMotion = reducedMotion)
                            },
                        )
                        .padding(horizontal = AgxSpacing.sm, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (textFieldState.text.isEmpty()) {
                        val placeholderText = when {
                            turnState.isActive && isSwarmActive -> "Message coordinator..."
                            turnState.isActive -> if (isClaudeDark) "Đang gửi..." else "Type to queue next message..."
                            else -> if (isClaudeDark) "Hỏi bất cứ điều gì" else "Ask Antigravity..."
                        }
                        AnimatedContent(
                            targetState = placeholderText,
                            transitionSpec = {
                                if (reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    fadeIn(AgxMotion.claudeCrispSpec(false)) togetherWith
                                        fadeOut(AgxMotion.claudeCrispSpec(false))
                                }
                            },
                            label = "agx_composer_placeholder",
                        ) { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    BasicTextField(
                        state = textFieldState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { state -> isFocused = state.isFocused }
                            .contentReceiver(receiveContentListener),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = colors.textPrimary,
                        ),
                        cursorBrush = SolidColor(colors.accentPrimary),
                        lineLimits = TextFieldLineLimits.MultiLine(
                            minHeightInLines = 1,
                            maxHeightInLines = 5,
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send,
                        ),
                        onKeyboardAction = KeyboardActionHandler { performDefaultAction ->
                            if (latestCanSend) {
                                latestOnSend()
                            } else {
                                performDefaultAction()
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xxs))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AttachTriggerPill(
                        isMenuOpen = attachMenuOpen,
                        attachmentCount = pendingAttachments.size,
                        onToggleMenu = {
                            attachMenuOpen = !attachMenuOpen
                        },
                    )

                    ModelChip(
                        model = selectedModel,
                        baseName = cleanModelName,
                        isPickerOpen = isModelPickerOpen,
                        onClick = {
                            attachMenuOpen = false
                            onOpenModelPicker()
                        },
                        modifier = Modifier.weight(1f),
                    )

                    ContextVial(
                        usage = contextUsage,
                        isActive = turnState.isActive,
                        onClick = onContextVialClick,
                        onQuickCompact = onQuickCompact ?: { onTextChange("/compact") },
                        modelLabel = cleanModelName,
                        tps = tps,
                        ttftSeconds = ttftSeconds,
                        activeSubagents = activeSubagents,
                        compactInline = true,
                        quotaBuckets = quotaBuckets,
                        isQuotaLoading = isQuotaLoading,
                        onRefreshQuota = onRefreshQuota,
                        isPopoverOpen = isContextOpen,
                    )

                    if (turnState.isActive && canSend) {
                        QueueSendButton(
                            onClick = {
                                attachMenuOpen = false
                                onSend()
                            },
                        )
                    }

                    SendStopButton(
                        isActive = turnState.isActive,
                        canSend = canSend,
                        onSend = {
                            attachMenuOpen = false
                            onSend()
                        },
                        onCancel = onCancel,
                    )
                }
            }
        }
    }
    }
}
