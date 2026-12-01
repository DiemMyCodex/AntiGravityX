package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.components.OndaMessageReveal
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.sin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ChatTimeline(
    messages: ImmutableList<ChatMessage>,
    activeSessionId: String?,
    topPadding: androidx.compose.ui.unit.Dp = AgxSpacing.xs,
    bottomPadding: androidx.compose.ui.unit.Dp = AgxSpacing.lg,
    imeBottomPx: Int = 0,
    isTurnActive: Boolean = false,
    translateThinkingToVi: Boolean = true,
    scrollToLatestSignal: Int = 0,
    onCanScrollForwardChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val density = LocalDensity.current
    val scrollBottomThresholdPx = with(density) { 40.dp.roundToPx() }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = messages.lastIndex.coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = if (messages.isNotEmpty()) 1_000_000 else 0,
    )
    val lastMessage = messages.lastOrNull()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()

    val userPinnedToBottomState = remember { mutableStateOf(true) }
    var userPinnedToBottom by userPinnedToBottomState
    var pendingSessionScroll by remember { mutableStateOf(true) }
    var lastObservedSessionId by remember { mutableStateOf(activeSessionId) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var lastViewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeSessionId) {
        if (lastObservedSessionId != activeSessionId) {
            val switchingExistingSessions = lastObservedSessionId != null && activeSessionId != null
            lastObservedSessionId = activeSessionId
            if (switchingExistingSessions || userPinnedToBottom) {
                pendingSessionScroll = true
                userPinnedToBottom = true
            }
        }
    }

    val showScrollToBottom by remember(listState, scrollBottomThresholdPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            shouldShowScrollToBottom(
                userPinnedToBottom = userPinnedToBottom,
                totalItemsCount = info.totalItemsCount,
                lastVisibleIndex = lastVisible?.index,
                lastVisibleBottomPx = lastVisible?.let { it.offset + it.size },
                viewportEndOffsetPx = info.viewportEndOffset,
                afterContentPaddingPx = info.afterContentPadding,
                canScrollForward = listState.canScrollForward,
                thresholdPx = scrollBottomThresholdPx,
            )
        }
    }

    val smartScrollNestedConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && listState.canScrollBackward) {
                    userPinnedToBottom = false
                    pendingSessionScroll = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (consumed.y > 0f && listState.canScrollForward) {
                        userPinnedToBottom = false
                        pendingSessionScroll = false
                    } else if (!isProgrammaticScroll && consumed.y < 0f && !listState.canScrollForward) {
                        userPinnedToBottom = true
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y > 0f && (listState.canScrollBackward || listState.canScrollForward)) {
                    userPinnedToBottom = false
                    pendingSessionScroll = false
                }
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(showScrollToBottom, activeSessionId) {
        onCanScrollForwardChange(showScrollToBottom)
    }

    LaunchedEffect(scrollToLatestSignal) {
        if (scrollToLatestSignal > 0 && messages.isNotEmpty()) {
            userPinnedToBottom = true
            isProgrammaticScroll = true
            try {
                scrollToExactBottom(
                    listState = listState,
                    lastIndex = messages.lastIndex,
                    animate = !reducedMotion,
                )
            } finally {
                isProgrammaticScroll = false
                userPinnedToBottom = true
            }
        }
    }

    LaunchedEffect(listState, activeSessionId) {
        snapshotFlow { Triple(listState.isScrollInProgress, listState.canScrollForward, isUserDragging) }
            .collect { (scrolling, canScrollForward, dragging) ->
                if (!scrolling && !dragging && !isProgrammaticScroll && !canScrollForward) {
                    userPinnedToBottom = true
                }
            }
    }

    LaunchedEffect(activeSessionId, messages.isNotEmpty(), pendingSessionScroll) {
        if (messages.isNotEmpty() && pendingSessionScroll && userPinnedToBottom && !isUserDragging) {
            isProgrammaticScroll = true
            try {
                scrollToExactBottom(
                    listState = listState,
                    lastIndex = messages.lastIndex,
                    animate = false,
                )
            } finally {
                isProgrammaticScroll = false
                pendingSessionScroll = false
            }
        }
    }

    LaunchedEffect(lastMessage?.id, lastMessage?.role) {
        if (lastMessage?.role == MessageRole.USER && !isUserDragging && !listState.isScrollInProgress) {
            userPinnedToBottom = true
            if (messages.isNotEmpty()) {
                isProgrammaticScroll = true
                try {
                    scrollToExactBottom(
                        listState = listState,
                        lastIndex = messages.lastIndex,
                        animate = false,
                    )
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    LaunchedEffect(imeBottomPx, viewportHeightPx, messages.size) {
        if (messages.isNotEmpty() && viewportHeightPx > 0) {
            val shrunk = lastViewportHeightPx > 0 && viewportHeightPx < lastViewportHeightPx
            lastViewportHeightPx = viewportHeightPx
            if (userPinnedToBottom && !isUserDragging && !listState.isScrollInProgress && (shrunk || imeBottomPx > 0)) {
                isProgrammaticScroll = true
                try {
                    scrollToExactBottom(
                        listState = listState,
                        lastIndex = messages.lastIndex,
                        animate = false,
                    )
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    val lastTool = lastMessage?.toolCalls?.lastOrNull()
    LaunchedEffect(
        userPinnedToBottom,
        messages.size,
        lastMessage?.id,
        lastMessage?.text?.length,
        lastMessage?.thought?.length,
        lastMessage?.toolCalls?.size,
        lastTool?.status,
        lastTool?.output?.length,
        lastMessage?.unknownEvents?.size,
    ) {
        if (messages.isNotEmpty() && userPinnedToBottom && !isUserDragging && !listState.isScrollInProgress) {
            isProgrammaticScroll = true
            try {
                scrollToExactBottom(
                    listState = listState,
                    lastIndex = messages.lastIndex,
                    animate = false,
                )
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    LaunchedEffect(listState, activeSessionId) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            listOf(
                info.totalItemsCount,
                lastVisible?.index ?: -1,
                lastVisible?.let { it.offset + it.size } ?: 0,
                info.viewportEndOffset,
                info.beforeContentPadding,
                info.afterContentPadding,
                if (listState.isScrollInProgress) 1 else 0,
                if (listState.canScrollForward) 1 else 0,
            )
        }.collect { snapshot ->
            val totalCount = snapshot[0]
            val scrolling = snapshot[6] == 1
            val canForward = snapshot[7] == 1
            if (
                totalCount > 0 &&
                userPinnedToBottom &&
                !isUserDragging &&
                !scrolling &&
                canForward
            ) {
                isProgrammaticScroll = true
                try {
                    scrollToExactBottom(
                        listState = listState,
                        lastIndex = totalCount - 1,
                        animate = false,
                    )
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(smartScrollNestedConnection)
            .onSizeChanged { viewportHeightPx = it.height },
        contentPadding = PaddingValues(
            start = AgxSpacing.md,
            end = AgxSpacing.md,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        items(
            items = messages,
            key = { it.id },
            contentType = { it.role },
        ) { message ->
            Box(
                modifier = Modifier.animateItem(
                    fadeInSpec = null,
                    placementSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                    fadeOutSpec = null,
                ),
            ) {
                OndaMessageReveal(key = message.id) {
                    ChatMessageRow(
                        message = message,
                        isLatestAssistant = message.id == lastMessage?.id && message.role == MessageRole.ASSISTANT,
                        isTurnActive = isTurnActive,
                        translateThinkingToVi = translateThinkingToVi,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ScrollToBottomPill(
    reducedMotion: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.92f,
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    OpticalSurface(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        cornerRadius = AgxRadius.pill,
        blurRadius = 20.dp,
        elevation = AgxElevation.floating,
        elevated = true,
        frostedBackdrop = true,
        containerColor = containerColor,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Scroll to latest message",
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Latest",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChatMessageRow(
    message: ChatMessage,
    isLatestAssistant: Boolean,
    isTurnActive: Boolean,
    translateThinkingToVi: Boolean,
) {
    when (message.role) {
        MessageRole.USER -> UserMessageBubble(
            text = message.text,
            attachments = message.attachments,
        )
        MessageRole.SYSTEM -> SystemMessageNotice(text = message.text, isError = message.isError)
        MessageRole.ASSISTANT -> AssistantMessageBlock(
            message = message,
            isLatestAssistant = isLatestAssistant,
            isTurnActive = isTurnActive,
            translateThinkingToVi = translateThinkingToVi,
        )
    }
}

@Composable
private fun UserMessageBubble(
    text: String,
    attachments: ImmutableList<ImageAttachment> = persistentListOf(),
) {
    val colors = AgxTheme.colors
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    var previewAttachment by remember { mutableStateOf<ImageAttachment?>(null) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        OpticalSurface(
            modifier = Modifier.widthIn(max = 312.dp),
            cornerRadius = if (isClaudeDark) 20.dp else AgxRadius.lg,
            blurRadius = 0.dp,
            elevation = 0.dp,
            borderWidth = if (isClaudeDark) 0.75.dp else 1.dp,
            containerColor = if (isClaudeDark) {
                colors.surfaceGlassElevated
            } else {
                colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f)
            },
            borderColor = if (isClaudeDark) colors.borderHairline else Color.Unspecified,
            contentPadding = if (isClaudeDark) {
                PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            } else {
                PaddingValues(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm)
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                if (attachments.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                    ) {
                        items(
                            items = attachments,
                            key = { it.id },
                        ) { attachment ->
                            UserAttachmentThumbnail(
                                attachment = attachment,
                                onClick = { previewAttachment = attachment },
                            )
                        }
                    }
                }
                if (text.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
    }

    val activePreview = previewAttachment
    if (activePreview != null) {
        AttachmentLightboxDialog(
            attachment = activePreview,
            onDismiss = { previewAttachment = null },
        )
    }
}

@Composable
private fun UserAttachmentThumbnail(
    attachment: ImageAttachment,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = AttachmentBitmapCache.get("${attachment.id}:256"),
        key1 = attachment.id,
        key2 = attachment.base64Data,
    ) {
        if (value == null && attachment.base64Data.isNotBlank()) {
            value = withContext(Dispatchers.Default) {
                decodeAttachmentBitmapCached(attachment.id, attachment.base64Data, maxDimPx = 256)
            }
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )
    val thumbShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }

    Box(
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = thumbShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderHairline, shape = thumbShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Image,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val thumbBitmap = bitmap
        if (thumbBitmap != null) {
            Image(
                bitmap = thumbBitmap,
                contentDescription = attachment.displayName.ifBlank { "Attached image" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "IMG",
                style = AgxTextStyles.badge,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun AttachmentLightboxDialog(
    attachment: ImageAttachment,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = AttachmentBitmapCache.get("${attachment.id}:1280"),
        key1 = attachment.id,
        key2 = attachment.base64Data,
    ) {
        if (value == null && attachment.base64Data.isNotBlank()) {
            value = withContext(Dispatchers.Default) {
                decodeAttachmentBitmapCached(attachment.id, attachment.base64Data, maxDimPx = 1280)
            }
        }
    }
    val reveal = remember(attachment.id) { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(attachment.id, reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }

    val closeInteraction = remember { MutableInteractionSource() }
    val closePressed by closeInteraction.collectIsPressedAsState()
    val closeScale by rememberPressScaleState(
        pressed = closePressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.90f,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.scrim.copy(alpha = 0.88f * reveal.value.coerceIn(0f, 1f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(AgxSpacing.lg),
        ) {
            OpticalSurface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = reveal.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = (0.92f + 0.08f * p).coerceIn(0.90f, 1.02f)
                        scaleX = s
                        scaleY = s
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                cornerRadius = AgxRadius.lg,
                elevation = AgxElevation.sheet,
                elevated = true,
                contentPadding = PaddingValues(AgxSpacing.md),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = attachment.displayName.ifBlank { "Attached image" },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                if (attachment.widthPx > 0 && attachment.heightPx > 0) {
                                    append("${attachment.widthPx}x${attachment.heightPx}")
                                }
                                if (attachment.sizeBytes > 0) {
                                    if (isNotEmpty()) append(" - ")
                                    append("${(attachment.sizeBytes / 1024).coerceAtLeast(1)} KB")
                                }
                            }
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = AgxTextStyles.badge,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(AgxSpacing.minTapTarget)
                                .graphicsLayer {
                                    scaleX = closeScale
                                    scaleY = closeScale
                                }
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle)
                                .clickable(
                                    interactionSource = closeInteraction,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDismiss()
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close preview",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    val previewBitmap = bitmap
                    if (previewBitmap != null) {
                        val imgShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = attachment.displayName.ifBlank { "Preview image" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(imgShape)
                                .background(colors.surfaceSubtle),
                        )
                    }
                }
            }
        }
    }
}

private val AttachmentBitmapCache = LruCache<String, ImageBitmap>(32)

internal fun clearAttachmentBitmapCache() {
    AttachmentBitmapCache.evictAll()
}

private fun decodeAttachmentBitmapCached(
    attachmentId: String,
    base64Data: String,
    maxDimPx: Int,
): ImageBitmap? {
    if (base64Data.isBlank()) return null
    val cacheKey = "$attachmentId:$maxDimPx"
    AttachmentBitmapCache.get(cacheKey)?.let { return it }
    return runCatching {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / (sampleSize * 2) >= maxDimPx) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.asImageBitmap()?.also {
            AttachmentBitmapCache.put(cacheKey, it)
        }
    }.getOrNull()
}

@Composable
internal fun SystemMessageNotice(
    text: String,
    isError: Boolean,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isError) colors.errorSurface else colors.surfaceSubtle)
            .border(
                width = 1.dp,
                color = if (isError) colors.error.copy(alpha = 0.45f) else colors.borderSubtle,
                shape = shape,
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
    ) {
        SelectionContainer {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) colors.error else colors.textSecondary,
            )
        }
    }
}

private suspend fun scrollToExactBottom(
    listState: androidx.compose.foundation.lazy.LazyListState,
    lastIndex: Int,
    animate: Boolean,
) {
    if (lastIndex < 0) return
    val targetOffset = 1_000_000
    if (animate) {
        listState.animateScrollToItem(lastIndex, targetOffset)
    } else {
        listState.scrollToItem(lastIndex, targetOffset)
    }
    if (listState.canScrollForward) {
        listState.scrollBy(1_000_000f)
    }
}

internal fun shouldShowScrollToBottom(
    userPinnedToBottom: Boolean,
    totalItemsCount: Int,
    lastVisibleIndex: Int?,
    lastVisibleBottomPx: Int?,
    viewportEndOffsetPx: Int,
    afterContentPaddingPx: Int,
    canScrollForward: Boolean,
    thresholdPx: Int,
): Boolean {
    if (userPinnedToBottom || totalItemsCount <= 0) return false
    if (lastVisibleIndex == null || lastVisibleBottomPx == null) return canScrollForward
    if (lastVisibleIndex < totalItemsCount - 1) return true
    if (!canScrollForward) return false
    val contentEndPx = viewportEndOffsetPx - afterContentPaddingPx
    val hiddenBelowContentPx = lastVisibleBottomPx - contentEndPx
    return hiddenBelowContentPx > thresholdPx
}

