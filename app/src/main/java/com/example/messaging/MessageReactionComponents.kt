package com.example.messaging

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppThemeTokens

data class ReactionChipSummary(
    val emoji: String,
    val count: Int,
    val reactedByMe: Boolean
)

object MessageReactionPolicy {
    val QUICK_EMOJIS = listOf("❤️", "👍", "😂", "😮", "😢", "🙏")
    val EXTENDED_EMOJIS = listOf("🔥", "🎉", "👏", "🥳", "😍", "🤔", "💯", "👌", "😭", "🤣", "🤩", "🙌")

    fun summarizeReactions(
        reactions: Map<String, String>,
        currentUserId: String
    ): List<ReactionChipSummary> {
        if (reactions.isEmpty()) return emptyList()
        val myEmoji = reactions[currentUserId]
        val counts = linkedMapOf<String, Int>()
        reactions.values.forEach { emoji ->
            if (emoji.isNotBlank()) {
                counts[emoji] = (counts[emoji] ?: 0) + 1
            }
        }
        return counts.entries
            .map { (emoji, count) ->
                ReactionChipSummary(
                    emoji = emoji,
                    count = count,
                    reactedByMe = emoji == myEmoji
                )
            }
            .sortedByDescending { it.count }
    }
}

/**
 * Long-press context menu with an interactive WhatsApp-style emoji reaction bar + expandable tray.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageReactionActionMenu(
    expanded: Boolean,
    messageId: String,
    selectedEmoji: String?,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    actions: @Composable () -> Unit
) {
    val palette = AppThemeTokens.current
    var showMoreEmojis by remember(expanded) { mutableStateOf(false) }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 240.dp, max = 310.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MessageReactionPolicy.QUICK_EMOJIS.forEach { emoji ->
                    val isSelected = selectedEmoji == emoji
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) palette.accentColor.copy(alpha = 0.22f)
                                else Color.Transparent
                            )
                            .clickable {
                                onDismiss()
                                onReact(emoji)
                            }
                            .testTag("reaction_option_${messageId}_$emoji"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = emoji,
                            fontSize = 21.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { showMoreEmojis = !showMoreEmojis }
                        .testTag("reaction_more_button_$messageId"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (showMoreEmojis) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = if (showMoreEmojis) "Hide more emojis" else "More emojis",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = showMoreEmojis) {
                Column {
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MessageReactionPolicy.EXTENDED_EMOJIS.forEach { emoji ->
                            val isSelected = selectedEmoji == emoji
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) palette.accentColor.copy(alpha = 0.22f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        onDismiss()
                                        onReact(emoji)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        actions()
    }
}

/**
 * Interactive emoji reaction pills rendered directly beneath a message bubble.
 * Tapping any chip toggles the current user's reaction on that message.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageReactionsRow(
    messageId: String,
    reactions: Map<String, String>,
    currentUserId: String,
    isMine: Boolean,
    onToggleReaction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val summaries = remember(reactions, currentUserId) {
        MessageReactionPolicy.summarizeReactions(reactions, currentUserId)
    }
    if (summaries.isEmpty()) return

    val palette = AppThemeTokens.current
    val isDark = palette.isDark

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(
            space = 6.dp,
            alignment = if (isMine) Alignment.End else Alignment.Start
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .padding(top = 4.dp)
            .testTag("message_reactions_$messageId")
    ) {
        summaries.forEach { item ->
            val bgColor = if (item.reactedByMe) {
                palette.accentColor.copy(alpha = if (isDark) 0.28f else 0.16f)
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
            }
            val border = if (item.reactedByMe) {
                BorderStroke(1.dp, palette.accentColor.copy(alpha = 0.85f))
            } else {
                BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = bgColor,
                border = border,
                tonalElevation = 2.dp,
                shadowElevation = 0.6.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onToggleReaction(item.emoji) }
                    .testTag("reaction_chip_${messageId}_${item.emoji}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = item.emoji,
                        fontSize = 14.sp
                    )
                    if (item.count > 1) {
                        Text(
                            text = item.count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (item.reactedByMe) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (item.reactedByMe) palette.accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
