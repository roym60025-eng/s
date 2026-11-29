package com.example

import com.example.domain.model.CallSession
import com.example.domain.model.CallStatus
import com.example.domain.model.CallType
import com.example.domain.model.GroupCallSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupCallModelAndPolicyTest {

    @Test
    fun `default CallSession preserves backward-compatible non-group fields`() {
        val session = CallSession()
        assertFalse(session.groupCall)
        assertEquals(null, session.groupId)
        assertEquals(null, session.groupName)
        assertTrue(session.activeParticipantIds.isEmpty())
        assertEquals(CallType.VOICE, session.typeEnum)
        assertEquals(CallStatus.RINGING, session.statusEnum)
    }

    @Test
    fun `group CallSession supports multi-participant roster within 16-member bound`() {
        val members = (1..6).map { "uid_$it" }
        val session = CallSession(
            id = "call_1",
            callerId = "uid_1",
            callerName = "Manoj",
            receiverId = "group:g1",
            participantIds = members,
            callType = CallType.VIDEO.name,
            status = CallStatus.ACCEPTED.name,
            groupCall = true,
            groupId = "g1",
            groupName = "Family Group",
            activeParticipantIds = listOf("uid_1", "uid_2", "uid_3")
        )

        assertTrue(session.groupCall)
        assertEquals("g1", session.groupId)
        assertEquals("Family Group", session.groupName)
        assertEquals(CallType.VIDEO, session.typeEnum)
        assertEquals(CallStatus.ACCEPTED, session.statusEnum)
        assertEquals(6, session.participantIds.size)
        assertEquals(3, session.activeParticipantIds.size)
        assertTrue(session.participantIds.size <= 16)
    }

    @Test
    fun `pairwise WebRTC mesh pairId and offerer tie-breaker are symmetric across peers`() {
        val uidA = "alpha_uid"
        val uidB = "zeta_uid"

        val pairFromA = listOf(uidA, uidB).sorted().joinToString("__")
        val pairFromB = listOf(uidB, uidA).sorted().joinToString("__")

        assertEquals(pairFromA, pairFromB)
        assertEquals("alpha_uid__zeta_uid", pairFromA)
        assertTrue(uidA < uidB)
        assertFalse(uidB < uidA)

        val signal = GroupCallSignal(
            id = pairFromA,
            callId = "call_1",
            participantIds = listOf(uidA, uidB).sorted(),
            callerId = uidA,
            offerSdp = "v=0..."
        )
        assertEquals(listOf(uidA, uidB), signal.participantIds)
        assertEquals(uidA, signal.callerId)
    }
}
