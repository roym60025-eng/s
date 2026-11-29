package com.example

import com.example.domain.model.ChatMessage
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.GroupMessage
import com.example.messaging.DeliveryStatusPolicy
import com.example.messaging.DeliveryStatusUpdateTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryStatusPolicyTest {

    @Test
    fun `transitions remain strictly monotonic from SENT to DELIVERED to READ`() {
        assertTrue(DeliveryStatusPolicy.canTransition(DeliveryStatus.SENT, DeliveryStatus.DELIVERED))
        assertTrue(DeliveryStatusPolicy.canTransition(DeliveryStatus.SENT, DeliveryStatus.READ))
        assertTrue(DeliveryStatusPolicy.canTransition(DeliveryStatus.DELIVERED, DeliveryStatus.READ))

        assertFalse(DeliveryStatusPolicy.canTransition(DeliveryStatus.DELIVERED, DeliveryStatus.SENT))
        assertFalse(DeliveryStatusPolicy.canTransition(DeliveryStatus.READ, DeliveryStatus.DELIVERED))
        assertFalse(DeliveryStatusPolicy.canTransition(DeliveryStatus.READ, DeliveryStatus.SENT))
        assertFalse(DeliveryStatusPolicy.canTransition(DeliveryStatus.READ, DeliveryStatus.READ))
    }

    @Test
    fun `open chat marks incoming SENT and DELIVERED as READ and adds reader uid to readBy when enabled`() {
        val messages = listOf(
            ChatMessage(id = "m1", senderId = "peer", deliveryStatus = DeliveryStatus.SENT.name, readBy = emptyList()),
            ChatMessage(id = "m2", senderId = "peer", deliveryStatus = DeliveryStatus.DELIVERED.name, readBy = emptyList()),
            ChatMessage(id = "m3", senderId = "peer", deliveryStatus = DeliveryStatus.READ.name, readBy = listOf("me")),
            ChatMessage(id = "m4", senderId = "me", deliveryStatus = DeliveryStatus.SENT.name, readBy = emptyList()),
            ChatMessage(id = "", senderId = "peer", deliveryStatus = DeliveryStatus.SENT.name, readBy = emptyList()),
            ChatMessage(id = "m5", senderId = "peer", deliveryStatus = DeliveryStatus.READ.name, readBy = emptyList())
        )

        val targets = DeliveryStatusPolicy.resolveOpenChatReceiptUpdates(
            messages = messages,
            currentUserId = "me",
            readReceiptsEnabled = true
        )

        assertEquals(
            listOf(
                DeliveryStatusUpdateTarget("m1", DeliveryStatus.READ, addReaderUid = true),
                DeliveryStatusUpdateTarget("m2", DeliveryStatus.READ, addReaderUid = true),
                DeliveryStatusUpdateTarget("m5", DeliveryStatus.READ, addReaderUid = true)
            ),
            targets
        )
    }

    @Test
    fun `open chat upgrades SENT to DELIVERED without READ or readBy when read receipts disabled`() {
        val messages = listOf(
            ChatMessage(id = "m1", senderId = "peer", deliveryStatus = DeliveryStatus.SENT.name),
            ChatMessage(id = "m2", senderId = "peer", deliveryStatus = DeliveryStatus.DELIVERED.name),
            ChatMessage(id = "m3", senderId = "peer", deliveryStatus = DeliveryStatus.READ.name)
        )

        val targets = DeliveryStatusPolicy.resolveOpenChatReceiptUpdates(
            messages = messages,
            currentUserId = "me",
            readReceiptsEnabled = false
        )

        assertEquals(
            listOf(DeliveryStatusUpdateTarget("m1", DeliveryStatus.DELIVERED, addReaderUid = false)),
            targets
        )
        assertNull(DeliveryStatusPolicy.nextIncomingStatusForOpenChat(DeliveryStatus.DELIVERED, false))
        assertNull(DeliveryStatusPolicy.nextIncomingStatusForOpenChat(DeliveryStatus.READ, false))
    }

    @Test
    fun `delivery ack only upgrades incoming SENT messages`() {
        val messages = listOf(
            ChatMessage(id = "m1", senderId = "peer", deliveryStatus = DeliveryStatus.SENT.name),
            ChatMessage(id = "m2", senderId = "peer", deliveryStatus = DeliveryStatus.DELIVERED.name),
            ChatMessage(id = "m3", senderId = "peer", deliveryStatus = DeliveryStatus.READ.name),
            ChatMessage(id = "m4", senderId = "me", deliveryStatus = DeliveryStatus.SENT.name)
        )

        val ids = DeliveryStatusPolicy.resolveDeliveryAckMessageIds(
            messages = messages,
            currentUserId = "me"
        )

        assertEquals(listOf("m1"), ids)
    }

    @Test
    fun `message status resolves to READ when recipient uid is present in readBy`() {
        val unreadByRecipient = ChatMessage(
            id = "m1",
            senderId = "me",
            deliveryStatus = DeliveryStatus.SENT.name,
            readBy = emptyList()
        )
        val selfOnlyReadBy = ChatMessage(
            id = "m2",
            senderId = "me",
            deliveryStatus = DeliveryStatus.SENT.name,
            readBy = listOf("me")
        )
        val readByRecipient = ChatMessage(
            id = "m3",
            senderId = "me",
            deliveryStatus = DeliveryStatus.SENT.name,
            readBy = listOf("peer")
        )

        assertEquals(DeliveryStatus.SENT, unreadByRecipient.status)
        assertEquals(DeliveryStatus.SENT, selfOnlyReadBy.status)
        assertEquals(DeliveryStatus.READ, readByRecipient.status)
    }

    @Test
    fun `group messages resolve readBy targets and sender READ status`() {
        val unread = GroupMessage(id = "g1", senderId = "alice", readBy = emptyList())
        val alreadyReadByMe = GroupMessage(id = "g2", senderId = "alice", readBy = listOf("me"))
        val myOwn = GroupMessage(id = "g3", senderId = "me", readBy = emptyList())

        assertEquals(
            listOf("g1"),
            DeliveryStatusPolicy.resolveGroupReadReceiptMessageIds(
                messages = listOf(unread, alreadyReadByMe, myOwn),
                currentUserId = "me",
                readReceiptsEnabled = true
            )
        )
        assertEquals(
            emptyList<String>(),
            DeliveryStatusPolicy.resolveGroupReadReceiptMessageIds(
                messages = listOf(unread, alreadyReadByMe, myOwn),
                currentUserId = "me",
                readReceiptsEnabled = false
            )
        )
        assertEquals(DeliveryStatus.SENT, unread.status)
        assertEquals(DeliveryStatus.READ, alreadyReadByMe.status)
    }
}

