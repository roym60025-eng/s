package com.example

import com.example.messaging.MessageReactionPolicy
import com.example.messaging.ReactionChipSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageReactionPolicyTest {

    @Test
    fun `summarizeReactions returns empty for empty or blank reaction maps`() {
        assertTrue(MessageReactionPolicy.summarizeReactions(emptyMap(), "u1").isEmpty())
        assertTrue(MessageReactionPolicy.summarizeReactions(mapOf("u1" to "  "), "u1").isEmpty())
    }

    @Test
    fun `summarizeReactions groups counts sorts by popularity and flags current user`() {
        val reactions = mapOf(
            "u2" to "👍",
            "u1" to "❤️",
            "u3" to "❤️",
            "u4" to "😂",
            "u5" to "❤️"
        )

        val summaries = MessageReactionPolicy.summarizeReactions(reactions, currentUserId = "u1")

        assertEquals(
            listOf(
                ReactionChipSummary(emoji = "❤️", count = 3, reactedByMe = true),
                ReactionChipSummary(emoji = "👍", count = 1, reactedByMe = false),
                ReactionChipSummary(emoji = "😂", count = 1, reactedByMe = false)
            ),
            summaries
        )
        assertTrue(summaries.first().reactedByMe)
        assertFalse(summaries[1].reactedByMe)
    }

    @Test
    fun `quick emoji palette contains core WhatsApp reactions`() {
        assertTrue(MessageReactionPolicy.QUICK_EMOJIS.containsAll(listOf("❤️", "👍", "😂", "😮", "😢", "🙏")))
    }
}
