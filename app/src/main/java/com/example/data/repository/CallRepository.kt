package com.example.data.repository

import com.example.domain.model.CallSession
import com.example.domain.model.CallStatus
import com.example.domain.model.CallType
import com.example.domain.model.GroupCallSignal
import com.example.security.InputValidator
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CallRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing calls.")

    fun observeCallHistory(): Flow<List<CallSession>> = flow {
        val uid = requireUserId()
        val path = "calls"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.startedAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCall(callId: String): Flow<CallSession?> = flow {
        val uid = requireUserId()
        val path = "calls/$callId"
        emitAll(
            db.document(path)
                .snapshots()
                .map { it.toObject(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun initiateCall(
        callerName: String,
        callerPhotoUrl: String?,
        receiverId: String,
        receiverName: String,
        receiverPhotoUrl: String?,
        callType: CallType
    ): Result<String> {
        var path = "calls"
        return try {
            val uid = requireUserId()
            val ref = db.collection("calls").document()
            path = ref.path
            val payload = InputValidator.nonNullFields(
                "callerId" to uid,
                "callerName" to callerName.ifBlank { "Member" }.take(80),
                "callerPhotoUrl" to callerPhotoUrl?.takeIf { it.isNotBlank() },
                "receiverId" to receiverId,
                "receiverName" to receiverName.ifBlank { "Member" }.take(80),
                "receiverPhotoUrl" to receiverPhotoUrl?.takeIf { it.isNotBlank() },
                "participantIds" to listOf(uid, receiverId),
                "callType" to callType.name,
                "status" to CallStatus.RINGING.name,
                "callerCandidates" to emptyList<String>(),
                "receiverCandidates" to emptyList<String>(),
                "startedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishOfferSdp(callId: String, offerSdp: String): Result<Unit> =
        updateCall(callId, mapOf("offerSdp" to offerSdp.take(50000)), ignoreIfTerminal = true)

    suspend fun acceptCallWithAnswer(callId: String, answerSdp: String): Result<Unit> =
        updateCall(
            callId,
            mapOf(
                "status" to CallStatus.ACCEPTED.name,
                "answerSdp" to answerSdp.take(50000)
            ),
            ignoreIfTerminal = true
        )

    suspend fun addIceCandidate(callId: String, isCaller: Boolean, candidateSerialized: String): Result<Unit> {
        val field = if (isCaller) "callerCandidates" else "receiverCandidates"
        return updateCall(callId, mapOf(field to FieldValue.arrayUnion(candidateSerialized)), ignoreIfTerminal = true)
    }

    suspend fun updateCallStatus(callId: String, status: CallStatus): Result<Unit> {
        val isTargetTerminal = status == CallStatus.ENDED || status == CallStatus.REJECTED || status == CallStatus.MISSED
        val updates = mutableMapOf<String, Any>("status" to status.name)
        if (isTargetTerminal) {
            updates["endedAt"] = FieldValue.serverTimestamp()
        }
        return updateCall(callId, updates, ignoreIfTerminal = isTargetTerminal)
    }

    fun observeActiveGroupCall(groupId: String): Flow<CallSession?> = observeCallHistory()
        .map { calls ->
            val cutoffMs = System.currentTimeMillis() - 2L * 60L * 60L * 1000L
            calls.firstOrNull { call ->
                val startedMs = call.startedAt?.toDate()?.time ?: System.currentTimeMillis()
                call.groupCall &&
                    call.groupId == groupId &&
                    (call.statusEnum == CallStatus.RINGING || call.statusEnum == CallStatus.ACCEPTED) &&
                    startedMs >= cutoffMs
            }
        }

    suspend fun initiateOrJoinGroupCall(
        groupId: String,
        groupName: String,
        groupPhotoUrl: String?,
        callerName: String,
        callerPhotoUrl: String?,
        memberIds: List<String>,
        callType: CallType
    ): Result<String> {
        var path = "calls"
        return try {
            val uid = requireUserId()
            // Join an already-active call in this group if present
            val cutoffMs = System.currentTimeMillis() - 2L * 60L * 60L * 1000L
            val existingSnap = db.collection("calls")
                .whereArrayContains("participantIds", uid)
                .get()
                .await()
            val activeExisting = existingSnap
                .toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.startedAt?.toDate()?.time ?: 0L }
                .firstOrNull { call ->
                    val startedMs = call.startedAt?.toDate()?.time ?: System.currentTimeMillis()
                    call.groupCall &&
                        call.groupId == groupId &&
                        (call.statusEnum == CallStatus.RINGING || call.statusEnum == CallStatus.ACCEPTED) &&
                        startedMs >= cutoffMs
                }
            if (activeExisting != null) {
                joinGroupCall(activeExisting.id)
                return Result.success(activeExisting.id)
            }

            val boundedParticipants = (listOf(uid) + memberIds.filter { it.isNotBlank() && it != uid })
                .distinct()
                .take(16)
            if (boundedParticipants.size < 2) {
                return Result.failure(IllegalStateException("Add at least one more member to start a group call."))
            }

            val ref = db.collection("calls").document()
            path = ref.path
            val safeGroupName = groupName.ifBlank { "Group Call" }.take(80)
            val payload = InputValidator.nonNullFields(
                "callerId" to uid,
                "callerName" to callerName.ifBlank { "Member" }.take(80),
                "callerPhotoUrl" to callerPhotoUrl?.takeIf { it.isNotBlank() },
                "receiverId" to groupId,
                "receiverName" to safeGroupName,
                "receiverPhotoUrl" to groupPhotoUrl?.takeIf { it.isNotBlank() },
                "participantIds" to boundedParticipants,
                "activeParticipantIds" to listOf(uid),
                "groupCall" to true,
                "groupId" to groupId,
                "groupName" to safeGroupName,
                "callType" to callType.name,
                "status" to CallStatus.RINGING.name,
                "callerCandidates" to emptyList<String>(),
                "receiverCandidates" to emptyList<String>(),
                "startedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinGroupCall(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            val uid = requireUserId()
            val snap = db.document(path).get().await()
            val session = snap.toObject(CallSession::class.java)
                ?: return Result.failure(IllegalStateException("Call not found"))
            if (session.statusEnum == CallStatus.ENDED ||
                session.statusEnum == CallStatus.REJECTED ||
                session.statusEnum == CallStatus.MISSED
            ) {
                return Result.success(Unit)
            }
            val nextActive = (session.activeParticipantIds + uid).distinct().take(16)
            val updates = mutableMapOf<String, Any>(
                "activeParticipantIds" to nextActive
            )
            if (session.callerId != uid && session.statusEnum == CallStatus.RINGING) {
                updates["status"] = CallStatus.ACCEPTED.name
            }
            updateCall(callId, updates, ignoreIfTerminal = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveGroupCall(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            val uid = requireUserId()
            val snap = db.document(path).get().await()
            val session = snap.toObject(CallSession::class.java) ?: return Result.success(Unit)
            if (session.statusEnum == CallStatus.ENDED ||
                session.statusEnum == CallStatus.REJECTED ||
                session.statusEnum == CallStatus.MISSED
            ) {
                return Result.success(Unit)
            }
            val remaining = session.activeParticipantIds.filter { it != uid }
            if (remaining.isEmpty()) {
                updateCall(
                    callId,
                    mapOf(
                        "activeParticipantIds" to emptyList<String>(),
                        "status" to CallStatus.ENDED.name,
                        "endedAt" to FieldValue.serverTimestamp()
                    ),
                    ignoreIfTerminal = true
                )
            } else {
                updateCall(
                    callId,
                    mapOf("activeParticipantIds" to remaining),
                    ignoreIfTerminal = true
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeGroupSignals(callId: String): Flow<List<GroupCallSignal>> = flow {
        val uid = requireUserId()
        val path = "calls/$callId/signals"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GroupCallSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun publishGroupOffer(
        callId: String,
        remoteUid: String,
        offerSdp: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val pairId = listOf(uid, remoteUid).sorted().joinToString("__")
        val path = "calls/$callId/signals/$pairId"
        return try {
            val docRef = db.document(path)
            val existing = docRef.get().await()
            val safeOffer = offerSdp.take(50000)
            if (!existing.exists()) {
                val payload = mapOf(
                    "callId" to callId,
                    "participantIds" to listOf(uid, remoteUid).sorted(),
                    "callerId" to uid,
                    "offerSdp" to safeOffer,
                    "callerCandidates" to emptyList<String>(),
                    "receiverCandidates" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "offerSdp" to safeOffer,
                        "answerSdp" to null,
                        "callerCandidates" to emptyList<String>(),
                        "receiverCandidates" to emptyList<String>(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishGroupAnswer(
        callId: String,
        pairId: String,
        answerSdp: String
    ): Result<Unit> {
        val path = "calls/$callId/signals/$pairId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "answerSdp" to answerSdp.take(50000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addGroupIceCandidate(
        callId: String,
        pairId: String,
        isOfferer: Boolean,
        candidateSerialized: String
    ): Result<Unit> {
        val path = "calls/$callId/signals/$pairId"
        val field = if (isOfferer) "callerCandidates" else "receiverCandidates"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    field to FieldValue.arrayUnion(candidateSerialized),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun updateCall(
        callId: String,
        fields: Map<String, Any>,
        ignoreIfTerminal: Boolean = false
    ): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            val payload = fields.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.document(path).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (ignoreIfTerminal && e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                val existingStatus = runCatching {
                    db.document(path).get().await().getString("status")
                }.getOrNull()
                if (existingStatus == CallStatus.ENDED.name ||
                    existingStatus == CallStatus.REJECTED.name ||
                    existingStatus == CallStatus.MISSED.name
                ) {
                    return Result.success(Unit)
                }
            }
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
