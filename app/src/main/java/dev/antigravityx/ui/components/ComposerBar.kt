package dev.antigravityx.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.distinctUntilChanged

private val EFFORT_SUFFIX_REGEX = Regex(
    "\\s*\\((low|medium|high|xhigh|ultra|max)\\)\\s*$",
    RegexOption.IGNORE_CASE,
)

private const val MAX_ATTACHMENTS = 5

/**
 * Floating optical glass chat composer integrating SlashCommandPopup, PixelMascotBar perched on
 * the top rim, multi-image attachment strip + IME contentReceiver paste, compact 1-line expanding
 * prompt input, attach (+) & slash (/) pills, single-line Model chip with animated chevron,
 * inline ContextVial pill, animated AgentMode pill, and morphing Send/Stop button.
 */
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
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var isFocused by remember { mutableStateOf(false) }
    var manualSlashOpen by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var dismissedSlashText by remember { mutableStateOf<String?>(null) }

    val textFieldState = rememberTextFieldState(initialText = text)
    val latestText by rememberUpdatedState(text)
    val latestOnTextChange by rememberUpdatedState(onTextChange)
    val latestOnAttachImages by rememberUpdatedState(onAttachImages)
    val latestOnSend by rememberUpdatedState(onSend)

    val isTyping = isFocused && text.isNotBlank()
    val canSend = isSendEnabled &&
        (text.isNotBlank() || pendingAttachments.isNotEmpty()) &&
        !turnState.isActive
    val latestCanSend by rememberUpdatedState(canSend)

    val isTypingSlash = text.startsWith("/") && !text.contains(' ') && !text.contains('\n')
    val slashPopupVisible = availableCommands.isNotEmpty() &&
        (manualSlashOpen || (isTypingSlash && dismissedSlashText != text))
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

    val cleanModelName = remember(selectedModel?.label, selectedModel?.id) {
        stripEffortSuffix(selectedModel?.label?.ifBlank { selectedModel.id } ?: "Models")
    }

    val composerBorderColor = when {
        turnState.isStreaming -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.72f else 0.56f)
        turnState.isActive -> colors.accentSecondary.copy(alpha = if (colors.isDark) 0.62f else 0.48f)
        isFocused -> colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.54f else 0.44f)
        else -> Color.Unspecified
    }

    val cardCorner = 22.dp

    val popupEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(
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
            fadeOut(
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
                    manualSlashOpen = false
                    dismissedSlashText = null
                    onTextChange("/${cmd.name} ")
                },
                onDismiss = {
                    manualSlashOpen = false
                    if (isTypingSlash) {
                        dismissedSlashText = text
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AgxSpacing.xs),
            )
        }

        // Pixel mascots perched flush on the top edge without extra dead vertical height or clipping.
        PixelMascotBar(
            turnState = turnState,
            isTyping = isTyping,
            modifier = Modifier
                .padding(start = AgxSpacing.lg)
                .graphicsLayer { clip = false },
        )

        OpticalSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = cardCorner,
            elevation = AgxElevation.floating,
            borderWidth = if (composerBorderColor != Color.Unspecified) 1.25.dp else 1.dp,
            borderColor = composerBorderColor,
            elevated = true,
            contentPadding = PaddingValues(
                start = 4.dp,
                end = 4.dp,
                top = 6.dp,
                bottom = 4.dp,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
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

                // Sleek 1-line initial input growing smoothly on multiline text + IME image paste
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 36.dp)
                        .animateContentSize(
                            animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                        )
                        .padding(horizontal = AgxSpacing.sm, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (textFieldState.text.isEmpty()) {
                        Text(
                            text = "Ask Antigravity...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                                manualSlashOpen = false
                                latestOnSend()
                            } else {
                                performDefaultAction()
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xxs))

                // Single slim bottom action row calibrated for 360dp-390dp width
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    AttachTriggerPill(
                        isMenuOpen = attachMenuOpen,
                        attachmentCount = pendingAttachments.size,
                        onToggleMenu = {
                            manualSlashOpen = false
                            attachMenuOpen = !attachMenuOpen
                        },
                        onDismissMenu = { attachMenuOpen = false },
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

                    SlashTriggerPill(
                        isOpen = slashPopupVisible,
                        onClick = {
                            attachMenuOpen = false
                            if (slashPopupVisible) {
                                manualSlashOpen = false
                                if (isTypingSlash) {
                                    dismissedSlashText = text
                                }
                            } else {
                                dismissedSlashText = null
                                manualSlashOpen = true
                            }
                        },
                    )

                    ModelChip(
                        model = selectedModel,
                        baseName = cleanModelName,
                        effort = selectedEffort,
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
                    )

                    AgentModePill(
                        mode = agentMode,
                        onClick = onCycleAgentMode,
                    )

                    SendStopButton(
                        isActive = turnState.isActive,
                        canSend = canSend,
                        onSend = {
                            attachMenuOpen = false
                            manualSlashOpen = false
                            onSend()
                        },
                        onCancel = onCancel,
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentStrip(
    attachments: ImmutableList<ImageAttachment>,
    onRemoveAttachment: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    val badgeShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.xs, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            items(
                items = attachments,
                key = { it.id },
            ) { attachment ->
                AttachmentThumbnailItem(
                    attachment = attachment,
                    onRemove = { onRemoveAttachment(attachment.id) },
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(badgeShape)
                .background(colors.surfaceSubtle)
                .border(width = 1.dp, color = colors.borderHairline, shape = badgeShape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${attachments.size}/$MAX_ATTACHMENTS",
                style = AgxTextStyles.badge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (attachments.size >= MAX_ATTACHMENTS) {
                    colors.warning
                } else {
                    colors.textSecondary
                },
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun AttachmentThumbnailItem(
    attachment: ImageAttachment,
    onRemove: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val removeInteraction = remember { MutableInteractionSource() }
    val removePressed by removeInteraction.collectIsPressedAsState()
    val removeScale = rememberPressScaleState(
        pressed = removePressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.86f,
    )
    val decodedBitmap = remember(attachment.id, attachment.base64Data) {
        decodeAttachmentBitmap(attachment.base64Data)
    }
    val thumbShape = remember { RoundedCornerShape(12.dp) }

    Box(
        modifier = Modifier.size(56.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .size(52.dp)
                .clip(thumbShape)
                .background(colors.surfaceSubtle)
                .border(width = 1.dp, color = colors.borderHairline, shape = thumbShape),
            contentAlignment = Alignment.Center,
        ) {
            if (decodedBitmap != null) {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = attachment.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = attachment.displayName,
                    tint = colors.textMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(26.dp)
                .graphicsLayer {
                    scaleX = removeScale.value
                    scaleY = removeScale.value
                }
                .clickable(
                    interactionSource = removeInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRemove()
                    },
                )
                .semantics {
                    contentDescription = "Remove ${attachment.displayName}"
                },
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceGlassElevated)
                    .border(width = 1.dp, color = colors.borderHairline, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

@Composable
private fun AttachTriggerPill(
    isMenuOpen: Boolean,
    attachmentCount: Int,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onPickPhotos: () -> Unit,
    onPasteImage: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.90f,
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (isMenuOpen) 45f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_attach_plus_rotation",
    )
    val menuTransitionState = remember { MutableTransitionState(false) }

    LaunchedEffect(isMenuOpen) {
        menuTransitionState.targetState = isMenuOpen
    }

    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val hasAttachments = attachmentCount > 0

    val bgColor by animateColorAsState(
        targetValue = when {
            isMenuOpen || hasAttachments -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
            else -> colors.surfaceSubtle
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_attach_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isMenuOpen || hasAttachments -> colors.accentPrimary.copy(alpha = 0.55f)
            else -> colors.borderHairline
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_attach_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isMenuOpen || hasAttachments) {
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        } else {
            colors.textSecondary
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_attach_tint",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMenu()
                },
            )
            .semantics {
                contentDescription = if (isMenuOpen) "Close attachment menu" else "Attach or paste image"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(shape)
                .background(bgColor)
                .border(width = 1.dp, color = borderColor, shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        rotationZ = iconRotation
                    },
            )
        }

        if (menuTransitionState.currentState || menuTransitionState.targetState) {
            val yOffsetPx = with(density) { (-52).dp.roundToPx() }
            val enterSpec = remember(reducedMotion) {
                if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = AgxMotion.ondaSpring()) +
                        scaleIn(
                            animationSpec = AgxMotion.ondaSpring(),
                            initialScale = 0.92f,
                        ) +
                        slideInVertically(
                            animationSpec = AgxMotion.ondaSpring(),
                            initialOffsetY = { it / 5 },
                        )
                }
            }
            val exitSpec = remember(reducedMotion) {
                if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = AgxMotion.snappySpring()) +
                        scaleOut(
                            animationSpec = AgxMotion.snappySpring(),
                            targetScale = 0.94f,
                        ) +
                        slideOutVertically(
                            animationSpec = AgxMotion.snappySpring(),
                            targetOffsetY = { it / 5 },
                        )
                }
            }

            Popup(
                alignment = Alignment.BottomStart,
                offset = IntOffset(0, yOffsetPx),
                onDismissRequest = onDismissMenu,
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = menuTransitionState,
                    enter = enterSpec,
                    exit = exitSpec,
                ) {
                    OpticalSurface(
                        modifier = Modifier.widthIn(min = 188.dp, max = 232.dp),
                        cornerRadius = AgxRadius.md,
                        elevation = AgxElevation.floating,
                        elevated = true,
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AttachMenuRow(
                                icon = Icons.Rounded.PhotoLibrary,
                                title = "Pick Photos",
                                subtitle = "$attachmentCount/$MAX_ATTACHMENTS attached",
                                onClick = onPickPhotos,
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = AgxSpacing.sm),
                                color = colors.borderSubtle,
                                thickness = 1.dp,
                            )
                            AttachMenuRow(
                                icon = Icons.Rounded.ContentPaste,
                                title = "Paste Image",
                                subtitle = "From clipboard",
                                onClick = onPasteImage,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )
    val rowBg by animateColorAsState(
        targetValue = if (pressed) colors.surfaceHover else Color.Transparent,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_attach_menu_row_bg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .background(rowBg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = AgxTextStyles.badge,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SlashTriggerPill(
    isOpen: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.90f,
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    val bgColor by animateColorAsState(
        targetValue = if (isOpen) {
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
        } else {
            colors.surfaceSubtle
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_slash_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isOpen) colors.accentPrimary.copy(alpha = 0.55f) else colors.borderHairline,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_slash_border",
    )
    val labelColor by animateColorAsState(
        targetValue = if (isOpen) {
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        } else {
            colors.textSecondary
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_slash_text",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics {
                contentDescription = if (isOpen) "Close slash commands" else "Open slash commands"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 32.dp, height = 32.dp)
                .clip(shape)
                .background(bgColor)
                .border(width = 1.dp, color = borderColor, shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "/",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = labelColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ModelChip(
    model: ModelInfo?,
    baseName: String,
    effort: EffortLevel,
    isPickerOpen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.96f,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isPickerOpen) 180f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_model_chevron_rotation",
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val effortColor = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics {
                contentDescription = "Model $baseName, effort ${effort.label}"
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(shape)
                .background(colors.surfaceSubtle)
                .border(width = 1.dp, color = colors.borderHairline, shape = shape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModelFamilyGlyph(
                family = model?.family.orEmpty(),
                modelId = model?.id.orEmpty(),
                isSelected = true,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = baseName,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                ),
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = effort.label,
                style = AgxTextStyles.badge.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                ),
                fontWeight = FontWeight.SemiBold,
                color = effortColor,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(modifier = Modifier.width(1.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Choose model",
                tint = colors.textMuted,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        rotationZ = chevronRotation
                    },
            )
        }
    }
}

@Composable
private fun AgentModePill(
    mode: AgentMode,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val highlight = mode != AgentMode.DEFAULT

    val bgColor by animateColorAsState(
        targetValue = if (highlight) {
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.12f)
        } else {
            colors.surfaceSubtle
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_mode_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (highlight) colors.accentPrimary.copy(alpha = 0.50f) else colors.borderHairline,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_mode_border",
    )
    val textColor by animateColorAsState(
        targetValue = if (highlight) {
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        } else {
            colors.textSecondary
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_mode_text",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics { contentDescription = "Agent mode: ${mode.label}" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(32.dp)
                .clip(shape)
                .background(bgColor)
                .border(width = 1.dp, color = borderColor, shape = shape)
                .padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(
                            animationSpec = AgxMotion.snappySpring(),
                        ) + slideInVertically(
                            animationSpec = AgxMotion.snappySpring(),
                            initialOffsetY = { it / 2 },
                        )) togetherWith (fadeOut(
                            animationSpec = AgxMotion.snappySpring(),
                        ) + slideOutVertically(
                            animationSpec = AgxMotion.snappySpring(),
                            targetOffsetY = { -it / 2 },
                        ))
                    }
                },
                label = "agx_agent_mode_switch",
            ) { currentMode ->
                val shortLabel = when (currentMode) {
                    AgentMode.DEFAULT -> "Fast"
                    AgentMode.ACCEPT_EDITS -> "Edits"
                    AgentMode.AUTO -> "Turbo"
                    AgentMode.PLAN -> "Plan"
                }
                Text(
                    text = shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun SendStopButton(
    isActive: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.88f,
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isActive || canSend) 1f else 0.94f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "agx_send_stop_ready_scale",
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (isActive) 90f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "agx_send_stop_icon_rotation",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isActive -> colors.error
            canSend -> colors.accentPrimary
            else -> colors.surfaceSubtle
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_send_stop_container_color",
    )
    val iconColor by animateColorAsState(
        targetValue = when {
            isActive || canSend -> colors.textOnAccent
            else -> colors.textMuted
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_send_stop_icon_color",
    )
    val enabled = isActive || canSend

    Box(
        modifier = Modifier
            .size(44.dp)
            .graphicsLayer {
                val combined = scale.value * buttonScale
                scaleX = combined
                scaleY = combined
            }
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isActive) onCancel() else onSend()
                },
            )
            .semantics {
                contentDescription = if (isActive) "Stop response" else "Send message"
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isActive) {
            OndaOrbitalPulse(
                isActive = true,
                color = colors.error,
                modifier = Modifier.size(44.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isActive,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                        ) + scaleIn(
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                            initialScale = 0.62f,
                        )) togetherWith (fadeOut(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                        ) + scaleOut(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                            targetScale = 0.62f,
                        ))
                    }
                },
                label = "agx_send_stop_icon_morph",
            ) { active ->
                Icon(
                    imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier
                        .size(19.dp)
                        .graphicsLayer {
                            rotationZ = iconRotation
                        },
                )
            }
        }
    }
}

private fun stripEffortSuffix(rawLabel: String): String {
    val trimmed = rawLabel.trim()
    if (trimmed.isEmpty()) return "Models"
    val cleaned = EFFORT_SUFFIX_REGEX.replace(trimmed, "").trim()
    return cleaned.ifEmpty { trimmed }
}

private fun decodeAttachmentBitmap(base64Data: String): ImageBitmap? {
    if (base64Data.isBlank()) return null
    return runCatching {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / sampleSize > 256) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.asImageBitmap()
    }.getOrNull()
}
