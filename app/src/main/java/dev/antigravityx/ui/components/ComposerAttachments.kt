package dev.antigravityx.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList

internal const val MAX_ATTACHMENTS = 5

@Composable
internal fun PendingAttachmentStrip(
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
internal fun AttachmentThumbnailItem(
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
internal fun AttachTriggerPill(
    isMenuOpen: Boolean,
    attachmentCount: Int,
    onToggleMenu: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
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
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_attach_plus_rotation",
    )

    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val hasAttachments = attachmentCount > 0

    val bgColor by animateColorAsState(
        targetValue = when {
            isClaudeDark && (isMenuOpen || hasAttachments) -> colors.surfaceHover
            isMenuOpen || hasAttachments -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
            else -> colors.surfaceSubtle
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_attach_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isClaudeDark && (isMenuOpen || hasAttachments) -> colors.accentSecondary.copy(alpha = 0.65f)
            isMenuOpen || hasAttachments -> colors.accentPrimary.copy(alpha = 0.55f)
            else -> colors.borderHairline
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_attach_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isMenuOpen || hasAttachments) {
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        } else if (isClaudeDark) {
            colors.textPrimary
        } else {
            colors.textSecondary
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_attach_tint",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 36.dp, minHeight = 44.dp)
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
                .size(30.dp)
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
    }
}

@Composable
internal fun InlineAttachBar(
    attachmentCount: Int,
    onPickPhotos: () -> Unit,
    onPasteImage: () -> Unit,
) {
    val colors = AgxTheme.colors
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AgxSpacing.xs, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OpticalPill(
                modifier = Modifier.weight(1f),
                containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
                borderColor = accent.copy(alpha = 0.42f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                onClick = onPickPhotos,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Photos ($attachmentCount/$MAX_ATTACHMENTS)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            OpticalPill(
                modifier = Modifier.weight(1f),
                containerColor = colors.surfaceSubtle,
                borderColor = colors.borderHairline,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                onClick = onPasteImage,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Paste Image",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = AgxSpacing.xs),
            color = colors.borderSubtle,
            thickness = 1.dp,
        )
    }
}


internal fun decodeAttachmentBitmap(base64Data: String): ImageBitmap? {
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
