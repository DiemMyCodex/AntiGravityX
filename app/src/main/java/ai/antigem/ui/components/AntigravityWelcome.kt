package ai.antigem.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class CosmicStarter(
    val icon: ImageVector,
    val label: String,
    val prompt: String
)

private val CosmicStarters = listOf(
    CosmicStarter(
        icon = Icons.Outlined.Bolt,
        label = "Catch up on recent changes in this workspace",
        prompt = "Summarize recent changes and current status in this workspace."
    ),
    CosmicStarter(
        icon = Icons.Outlined.Code,
        label = "Review local diff and catch edge-case bugs",
        prompt = "Review the current git diff for bugs, security risks, and missing checks."
    ),
    CosmicStarter(
        icon = Icons.Outlined.AutoAwesome,
        label = "Design a plan before touching any code",
        prompt = "Help me scope and plan the next feature cleanly before editing files."
    )
)

@Composable
fun AntigravityWelcome(
    userEmail: String?,
    companionsCount: Int,
    onPickPrompt: (String) -> Unit,
    onOpenCompanions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val greetingName = remember(userEmail) {
        val raw = userEmail?.substringBefore('@')?.trim().orEmpty()
        if (raw.isBlank()) "" else ", $raw"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AntigravityMark(
            size = 64.dp,
            animate = true,
            modifier = Modifier.staggeredEntrance(index = 0, offsetDp = 10.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Welcome back$greetingName. Where should we pick up?",
            fontSize = 21.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { heading() }
                .staggeredEntrance(index = 1, offsetDp = 10.dp)
        )

        Spacer(modifier = Modifier.height(22.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CosmicStarters.forEachIndexed { idx, starter ->
                val interaction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .staggeredEntrance(index = idx + 2, offsetDp = 8.dp)
                        .pressScale(interaction, pressedScale = 0.985f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPickPrompt(starter.prompt)
                        }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = starter.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = starter.label,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val badgeInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenCompanions()
            },
            interactionSource = badgeInteraction,
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF171826).copy(alpha = 0.86f),
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF8B7BFF).copy(alpha = 0.45f),
                        Color(0xFF38BDF8).copy(alpha = 0.25f)
                    )
                )
            ),
            modifier = Modifier
                .align(Alignment.Start)
                .staggeredEntrance(index = 5, offsetDp = 8.dp)
                .pressScale(badgeInteraction, pressedScale = 0.96f)
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF6D5AE6), Color(0xFF38BDF8))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Pets,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Antigravity 2.0",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFA78BFA)
                    )
                    Text(
                        text = "Companions ($companionsCount active)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF1F5F9)
                    )
                }
            }
        }
    }
}
