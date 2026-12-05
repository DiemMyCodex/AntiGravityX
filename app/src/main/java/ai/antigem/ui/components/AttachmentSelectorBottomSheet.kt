package ai.antigem.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.antigem.i18n.L
import ai.antigem.theme.DesignGlass
import ai.antigem.theme.DesignPalette
import ai.antigem.theme.DesignRadii
import ai.antigem.theme.DesignSpacing
import ai.antigem.theme.FrostedDragHandle
import ai.antigem.theme.GlassLevel
import ai.antigem.theme.SoftGlass
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.theme.softGlass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentSelectorBottomSheet(
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onPickFromFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = isAppInDarkTheme()
    val haptic = LocalHapticFeedback.current
    val electricBlue = MaterialTheme.colorScheme.primary

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberSheetStateFullUnderTalkBack(),
        containerColor = SoftGlass.sheetContainerColor(MaterialTheme.colorScheme.surface, isDark),
        tonalElevation = 0.dp,
        dragHandle = { FrostedDragHandle() },
        shape = DesignRadii.sheetShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .softGlass(
                    shape = DesignRadii.sheetShape,
                    baseColor = DesignGlass.TintDark,
                    isDark = isDark,
                    level = GlassLevel.SUBTLE,
                    borderWidth = DesignGlass.BorderWidth,
                    liveBlur = true
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DesignSpacing.xl, vertical = DesignSpacing.sm)
                .navigationBarsPadding()
                .padding(bottom = DesignSpacing.lg)
        ) {
            Text(
                text = L.components.attachmentSelectorBottom.addToChat,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(modifier = Modifier.height(DesignSpacing.lg))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DesignSpacing.md)
            ) {
                AttachmentGridTile(
                    icon = Icons.Outlined.PhotoCamera,
                    iconColor = electricBlue,
                    title = L.components.attachmentSelectorBottom.cameraPhoto,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onTakePhoto()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentGridTile(
                    icon = Icons.Outlined.Image,
                    iconColor = DesignPalette.ElectricBlueBright,
                    title = L.components.attachmentSelectorBottom.photoImage,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onPickImage()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(DesignSpacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DesignSpacing.md)
            ) {
                AttachmentGridTile(
                    icon = Icons.Outlined.Description,
                    iconColor = ai.antigem.theme.AppColors.accentTeal,
                    title = L.components.attachmentSelectorBottom.documentFile,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onPickFile()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentGridTile(
                    icon = Icons.Outlined.Folder,
                    iconColor = ai.antigem.theme.AppColors.accentIndigo,
                    title = L.components.attachmentSelectorBottom.fromFiles,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onPickFromFiles()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AttachmentGridTile(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isAppInDarkTheme()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = DesignRadii.cardShape,
        color = SoftGlass.containerColor(MaterialTheme.colorScheme.surface, isDark, GlassLevel.CARD, liveBlur = true),
        border = BorderStroke(DesignGlass.BorderWidth, SoftGlass.borderBrush(isDark, level = GlassLevel.CARD)),
        modifier = modifier
            .heightIn(min = 104.dp)
            .pressScale(interaction)
            .semantics { role = Role.Button }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DesignSpacing.md, vertical = DesignSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = if (isDark) 0.16f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.height(DesignSpacing.sm + 2.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
