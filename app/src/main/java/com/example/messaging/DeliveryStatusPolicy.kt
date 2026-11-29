package com.example.messaging

import com.example.domain.model.ChatMessage
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.GroupMessage

data class DeliveryStatusUpdateTarget(
    val messageId: String,
    val targetStatus: DeliveryStatus,
    val addReaderUid: Boolean = false
)

object DeliveryStatusPolicy {

    fun canTransition(from: DeliveryStatus, to: DeliveryStatus): Boolean = when (from) {
        DeliveryStatus.SENT -> to == DeliveryStatus.DELIVERED || to == DeliveryStatus.READ
        DeliveryStatus.DELIVERED -> to == DeliveryStatus.READ
        DeliveryStatus.READ -> false
    }

    fun nextIncomingStatusForOpenChat(
        currentStatus: DeliveryStatus,
        readReceiptsEnabled: Boolean
    ): DeliveryStatus? {
        val desired = if (readReceiptsEnabled) DeliveryStatus.READ else DeliveryStatus.DELIVERED
        return if (canTransition(currentStatus, desired)) desired else null
    }

    fun nextIncomingStatusForDeliveryAck(currentStatus: DeliveryStatus): DeliveryStatus? =
        if (canTransition(currentStatus, DeliveryStatus.DELIVERED)) DeliveryStatus.DELIVERED else null

    fun resolveOpenChatReceiptUpdates(
        messages: List<ChatMessage>,
        currentUserId: String,
        readReceiptsEnabled: Boolean
    ): List<DeliveryStatusUpdateTarget> {
        if (currentUserId.isBlank()) return emptyList()
        return messages.mapNotNull { msg ->
            if (msg.senderId == currentUserId || msg.id.isBlank()) {
                null
            } else {
                val next = nextIncomingStatusForOpenChat(msg.status, readReceiptsEnabled)
                val needsReadBy = readReceiptsEnabled && currentUserId !in msg.readBy
                if (next != null || needsReadBy) {
                    DeliveryStatusUpdateTarget(
                        messageId = msg.id,
                        targetStatus = next ?: if (readReceiptsEnabled) DeliveryStatus.READ else msg.status,
                        addReaderUid = needsReadBy
                    )
                } else {
                    null
                }
            }
        }
    }

    fun resolveDeliveryAckMessageIds(
        messages: List<ChatMessage>,
        currentUserId: String
    ): List<String> {
        if (currentUserId.isBlank()) return emptyList()
        return messages.mapNotNull { msg ->
            if (msg.senderId != currentUserId &&
                msg.id.isNotBlank() &&
                nextIncomingStatusForDeliveryAck(msg.status) != null
            ) {
                msg.id
            } else {
                null
            }
        }
    }

    fun resolveGroupReadReceiptMessageIds(
        messages: List<GroupMessage>,
        currentUserId: String,
        readReceiptsEnabled: Boolean
    ): List<String> {
        if (!readReceiptsEnabled || currentUserId.isBlank()) return emptyList()
        return messages.mapNotNull { msg ->
            if (msg.id.isNotBlank() &&
                msg.senderId != currentUserId &&
                currentUserId !in msg.readBy
            ) {
                msg.id
            } else {
                null
            }
        }
    }
}

