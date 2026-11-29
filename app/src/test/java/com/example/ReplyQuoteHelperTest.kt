package com.example

import com.example.domain.model.ChatMessage
import com.example.domain.model.GroupMessage
import com.example.domain.model.MessageType
import com.example.messaging.ReplyQuoteHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyQuoteHelperTest {

    @Test
    fun resolveAnchorSenderLabel_usesYouForCurrentUserAndNameForPeer() {
        assertEquals(
            "You",
            ReplyQuoteHelper.resolveAnchorSenderLabel(
                senderId = "uid_me",
                senderName = "Manoj",
                currentUserId = "uid_me",
                fallbackPeerName = "Sonali"
            )
        )
        assertEquals(
            "Sonali",
            ReplyQuoteHelper.resolveAnchorSenderLabel(
                senderId = "uid_peer",
                senderName = "",
                currentUserId = "uid_me",
                fallbackPeerName = "Sonali"
            )
        )
    }

    @Test
    fun formatReplyPreviewText_formatsMediaAndCaptionlessMessages() {
        assertEquals("📷 Photo", ReplyQuoteHelper.formatReplyPreviewText(MessageType.IMAGE, ""))
        assertEquals("📷 Sunset at the lake", ReplyQuoteHelper.formatReplyPreviewText(MessageType.IMAGE, "Sunset at the lake"))
        assertEquals("🎤 Voice message", ReplyQuoteHelper.formatReplyPreviewText(MessageType.VOICE, ""))
        assertEquals("📄 Invoice.pdf", ReplyQuoteHelper.formatReplyPreviewText(MessageType.DOCUMENT, "", "Invoice.pdf"))
        assertEquals("🎥 Trip.mp4", ReplyQuoteHelper.formatReplyPreviewText(MessageType.VIDEO, "", "Trip.mp4"))
        assertEquals("Hello there", ReplyQuoteHelper.formatReplyPreviewText(MessageType.TEXT, "  Hello there  "))
    }

    @Test
    fun formatReplyPreviewText_respectsFirestore300CharLimit() {
        val longText = "a".repeat(500)
        val formatted = ReplyQuoteHelper.fromChatMessage(
            ChatMessage(id = "m1", type = MessageType.TEXT.name, text = longText)
        )
        assertEquals(300, formatted.length)

        val groupFormatted = ReplyQuoteHelper.fromGroupMessage(
            GroupMessage(id = "gm1", type = MessageType.IMAGE.name, text = longText)
        )
        assertTrue(groupFormatted.length <= 300)
        assertTrue(groupFormatted.startsWith("📷 "))
    }
}
