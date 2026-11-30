package com.example.messaging

import com.example.domain.model.ChatMessage
import com.example.domain.model.GroupMessage
import com.example.domain.model.MessageType

/**
 * Formats sender labels and concise reply quote snippets across 1-to-1 and group chats
 * while respecting Firestore field length bounds (sender <= 80, text <= 300).
 */
object ReplyQuoteHelper {
    const val MAX_REPLY_SENDER_LEN = 80
    const val MAX_REPLY_TEXT_LEN = 300

    fun resolveAnchorSenderLabel(
        senderId: String,
        senderName: String?,
        currentUserId: String,
        fallbackPeerName: String? = null
    ): String {
        if (senderId == currentUserId && currentUserId.isNotBlank()) return "You"
        return senderName?.trim()?.takeIf { it.isNotBlank() }?.take(MAX_REPLY_SENDER_LEN)
            ?: fallbackPeerName?.trim()?.takeIf { it.isNotBlank() }?.take(MAX_REPLY_SENDER_LEN)
            ?: "Message"
    }

    fun resolvePersistedReplySender(
        senderId: String,
        senderName: String?,
        fallbackName: String? = null
    ): String {
        return senderName?.trim()?.takeIf { it.isNotBlank() }?.take(MAX_REPLY_SENDER_LEN)
            ?: fallbackName?.trim()?.takeIf { it.isNotBlank() }?.take(MAX_REPLY_SENDER_LEN)
            ?: if (senderId.isNotBlank()) "Member" else "Message"
    }

    fun formatReplyPreviewText(
        type: MessageType,
        text: String,
        mediaName: String? = null
    ): String {
        val cleanText = text.trim()
        val raw = when (type) {
            MessageType.IMAGE -> if (cleanText.isNotEmpty()) "📷 $cleanText" else "📷 Photo"
            MessageType.VIDEO -> if (cleanText.isNotEmpty()) "🎥 $cleanText" else "🎥 ${mediaName?.takeIf { it.isNotBlank() } ?: "Video"}"
            MessageType.VOICE -> "🎤 Voice message"
            MessageType.AUDIO -> "🎵 ${mediaName?.takeIf { it.isNotBlank() } ?: "Audio message"}"
            MessageType.DOCUMENT -> "📄 ${mediaName?.takeIf { it.isNotBlank() } ?: "Document"}"
            MessageType.TEXT -> cleanText.ifEmpty { "Message" }
        }
        return raw.take(MAX_REPLY_TEXT_LEN)
    }

    fun fromChatMessage(message: ChatMessage): String =
        formatReplyPreviewText(message.messageType, message.text, message.mediaName)

    fun fromGroupMessage(message: GroupMessage): String =
        formatReplyPreviewText(message.messageType, message.text, message.mediaName)

    fun computeDampedSwipeOffset(
        currentPx: Float,
        dragDeltaPx: Float,
        triggerPx: Float,
        maxPx: Float
    ): Float {
        if (maxPx <= 0f) return 0f
        val safeTrigger = triggerPx.coerceAtLeast(1f)
        val effectiveDelta = if (currentPx >= safeTrigger && dragDeltaPx > 0f) {
            dragDeltaPx * 0.35f
        } else {
            dragDeltaPx
        }
        return (currentPx + effectiveDelta).coerceIn(0f, maxPx)
    }

    fun shouldTriggerSwipeReply(offsetPx: Float, triggerPx: Float): Boolean =
        triggerPx > 0f && offsetPx >= triggerPx
}
