package dev.antigravityx.ui.components

import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.PermissionDecision
import dev.antigravityx.model.PermissionRequest
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

/**
 * Interactive approval sheet for ACP `session/request_permission`. Offers three explicit
 * choices (Approve Once, Approve Session, Deny); dismissing the sheet counts as Deny.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionDialog(
    request: PermissionRequest,
    onDecision: (PermissionDecision) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val colors = AgxTheme.colors
    val corner = AgxRadius.sheet.coerceAtLeast(0.dp)
    val sheetShape = remember(corner) { RoundedCornerShape(topStart = corner, topEnd = corner) }

    ModalBottomSheet(
        onDismissRequest = { onDecision(PermissionDecision.DENY) },
        modifier = modifier,
        sheetState = sheetState,
        shape = sheetShape,
        containerColor = colors.surfaceGlassElevated,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = AgxSpacing.md, bottom = AgxSpacing.sm)
                    .size(width = 36.dp, height = 4.dp)
                    .background(
                        color = colors.borderHairline,
                        shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                    ),
            )
        },
    ) {
        PermissionDialogContent(
            request = request,
            onDecision = onDecision,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
fun PermissionDialogContent(
    request: PermissionRequest,
    onDecision: (PermissionDecision) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val revealProgress = remember(request.requestId) {
        Animatable(if (reducedMotion) 1f else 0f)
    }

    LaunchedEffect(request.requestId, reducedMotion) {
        if (reducedMotion) {
            if (revealProgress.value != 1f) {
                revealProgress.snapTo(1f)
            }
        } else if (revealProgress.value < 1f) {
            revealProgress.animateTo(
                targetValue = 1f,
                animationSpec = AgxMotion.OndaBouncyFloat,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = revealProgress.value
                alpha = p.coerceIn(0f, 1f)
                val s = (0.94f + 0.06f * p).coerceIn(0.92f, 1.02f)
                scaleX = s
                scaleY = s
                translationY = (1f - p) * 16.dp.toPx()
            }
            .padding(horizontal = AgxSpacing.lg)
            .padding(bottom = AgxSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = colors.warning,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(AgxSpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Permission required",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = "Antigravity wants to use a tool",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OpticalPill(
                containerColor = colors.warningSurface,
                borderColor = colors.warning.copy(alpha = 0.45f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = request.toolName,
                    style = AgxTextStyles.badge,
                    color = colors.warning,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            if (request.summary.isNotBlank()) {
                Text(
                    text = request.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                )
            }
            if (request.commandOrPath.isNotBlank()) {
                CodeBlock(text = request.commandOrPath)
            }
            if (!request.diff.isNullOrBlank()) {
                DiffText(diff = request.diff)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
            DecisionButton(
                label = "Approve Once",
                container = colors.accentPrimary,
                content = colors.textOnAccent,
                border = Color.Transparent,
                onClick = { onDecision(PermissionDecision.APPROVE_ONCE) },
            )
            DecisionButton(
                label = "Approve Session",
                container = colors.surfaceSubtle,
                content = colors.textPrimary,
                border = colors.accentPrimary.copy(alpha = 0.55f),
                onClick = { onDecision(PermissionDecision.APPROVE_SESSION) },
            )
            DecisionButton(
                label = "Deny",
                container = Color.Transparent,
                content = colors.error,
                border = colors.error.copy(alpha = 0.55f),
                onClick = { onDecision(PermissionDecision.DENY) },
            )
        }
    }
}

@Composable
private fun DecisionButton(
    label: String,
    container: Color,
    content: Color,
    border: Color,
    onClick: () -> Unit,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.96f,
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(shape)
            .background(container)
            .border(width = 1.dp, color = border, shape = shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
