package com.example.data.repository

import com.example.domain.model.AuditActionType
import com.example.domain.model.GroupChat
import com.example.domain.model.GroupMessage
import com.example.domain.model.MessageType
import com.example.messaging.DeliveryStatusPolicy
import com.example.messaging.ReplyQuoteHelper
import com.example.security.InputValidator
import com.example.security.OperationType
import com.example.security.awaitQueuedWrite
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class GroupRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val auditLogRepository: AuditLogRepository? = null,
    private val isOnline: () -> Boolean = { true }
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing groups.")

    fun observeMyGroups(): Flow<List<GroupChat>> = flow {
        val uid = requireUserId()
        val path = "groups"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberIds", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(GroupChat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastMessageTime?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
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

    fun observeGroup(groupId: String): Flow<GroupChat?> = flow {
        val uid = requireUserId()
        val path = "groups/$groupId"
        emitAll(
            db.collection("groups").document(groupId)
                .snapshots(MetadataChanges.INCLUDE)
                .map { it.toObject(GroupChat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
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

    fun observeGroupMessages(groupId: String, pageSize: Long = 50L): Flow<List<GroupMessage>> = flow {
        val uid = requireUserId()
        val path = "groups/$groupId/messages"
        emitAll(
            db.collection("groups").document(groupId).collection("messages")
                .whereArrayContains("memberIds", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(GroupMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.copy(pendingSync = doc.metadata.hasPendingWrites())
                    }
                        .sortedBy { it.timestamp?.toDate()?.time ?: Long.MAX_VALUE }
                        .takeLast(pageSize.toInt().coerceAtLeast(1))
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

    suspend fun createGroup(
        name: String,
        description: String,
        imageUrl: String?,
        memberIds: List<String>
    ): Result<String> {
        var path = "groups"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(InputValidator.MAX_GROUP_NAME)
            InputValidator.validateGroupName(cleanName)?.let {
                return Result.failure(IllegalArgumentException(it))
            }
            val members = (memberIds + uid).distinct().take(100)
            val ref = db.collection("groups").document()
            path = ref.path
            val payload = InputValidator.nonNullFields(
                "name" to cleanName,
                "description" to description.trim().take(InputValidator.MAX_GROUP_DESC),
                "imageUrl" to imageUrl,
                "memberIds" to members,
                "adminIds" to listOf(uid),
                "createdBy" to uid,
                "lastMessage" to "Group created",
                "lastMessageTime" to FieldValue.serverTimestamp(),
                "mutedBy" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp(),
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

    suspend fun sendGroupMessage(
        groupId: String,
        memberIds: List<String>,
        senderName: String,
        type: MessageType,
        text: String,
        mediaUrl: String? = null,
        mediaName: String? = null,
        mediaSizeBytes: Long? = null,
        voiceDurationMs: Long? = null,
        replyTo: GroupMessage? = null
    ): Result<Unit> {
        var path = "groups/$groupId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(InputValidator.MAX_MESSAGE_TEXT)
            if (type == MessageType.TEXT && cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message cannot be empty."))
            }
            val ref = db.collection("groups").document(groupId).collection("messages").document()
            path = ref.path
            val payload = InputValidator.nonNullFields(
                "groupId" to groupId,
                "senderId" to uid,
                "senderName" to senderName.take(80),
                "memberIds" to memberIds,
                "type" to type.name,
                "text" to cleanText,
                "mediaUrl" to mediaUrl,
                "mediaName" to mediaName?.take(255),
                "mediaSizeBytes" to mediaSizeBytes,
                "voiceDurationMs" to voiceDurationMs,
                "replyToId" to replyTo?.id?.take(128),
                "replyToText" to replyTo?.let { ReplyQuoteHelper.fromGroupMessage(it) },
                "replyToSender" to replyTo?.let {
                    ReplyQuoteHelper.resolvePersistedReplySender(
                        senderId = it.senderId,
                        senderName = it.senderName,
                        fallbackName = "Member"
                    )
                },
                "reactions" to emptyMap<String, String>(),
                "readBy" to emptyList<String>(),
                "deletedFor" to emptyList<String>(),
                "timestamp" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val summary = when (type) {
                MessageType.TEXT -> cleanText.take(120)
                MessageType.IMAGE -> "Photo"
                MessageType.VIDEO -> "Video"
                MessageType.DOCUMENT -> mediaName ?: "Document"
                MessageType.AUDIO -> "Audio"
                MessageType.VOICE -> "Voice note"
            }

            val batch = db.batch()
            batch.set(ref, payload)
            batch.update(
                db.collection("groups").document(groupId),
                mapOf(
                    "lastMessage" to summary,
                    "lastMessageSenderName" to senderName.take(80),
                    "lastMessageTime" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            awaitQueuedWrite(
                task = batch.commit(),
                operationType = OperationType.CREATE,
                path = path,
                isOnline = isOnline()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleGroupReaction(groupId: String, message: GroupMessage, emoji: String): Result<Unit> {
        val path = "groups/$groupId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val reactionValue: Any = if (message.reactions[uid] == emoji) FieldValue.delete() else emoji
            awaitQueuedWrite(
                task = db.document(path).update(
                    mapOf(
                        "reactions.$uid" to reactionValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ),
                operationType = OperationType.UPDATE,
                path = path,
                isOnline = isOnline()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteGroupMessageForEveryone(
        groupId: String,
        messageId: String,
        deletedMessage: GroupMessage? = null,
        groupName: String? = null
    ): Result<Unit> {
        val path = "groups/$groupId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val result = awaitQueuedWrite(
                task = db.document(path).update(
                    mapOf(
                        "text" to "This message was deleted",
                        "mediaUrl" to FieldValue.delete(),
                        "mediaName" to FieldValue.delete(),
                        "deletedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ),
                operationType = OperationType.UPDATE,
                path = path,
                isOnline = isOnline()
            )
            if (result.isSuccess) {
                val isPhoto = deletedMessage?.messageType == MessageType.IMAGE
                val baseSnippet = when {
                    deletedMessage == null -> "Deleted group message"
                    isPhoto && deletedMessage.text.isNotBlank() -> "Photo: ${deletedMessage.text.take(120)}"
                    isPhoto -> "Photo${deletedMessage.mediaName?.let { ": $it" } ?: ""}"
                    deletedMessage.messageType == MessageType.VOICE -> "Voice message"
                    deletedMessage.text.isNotBlank() -> deletedMessage.text.take(180)
                    else -> deletedMessage.mediaName ?: deletedMessage.messageType.name
                }
                val senderNote = if (deletedMessage != null && deletedMessage.senderId != uid && !deletedMessage.senderName.isNullOrBlank()) {
                    " (by admin · from ${deletedMessage.senderName})"
                } else ""
                runCatching {
                    auditLogRepository?.logDeletion(
                        actionType = if (isPhoto) AuditActionType.DELETE_GROUP_PHOTO_EVERYONE else AuditActionType.DELETE_GROUP_MESSAGE_EVERYONE,
                        targetType = if (isPhoto) "PHOTO" else "MESSAGE",
                        targetId = messageId,
                        targetName = groupName?.takeIf { it.isNotBlank() }?.let { "Group: $it" } ?: "Group Chat",
                        previewText = (baseSnippet + senderNote).take(300)
                    )
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteGroupMessageForMe(
        groupId: String,
        messageId: String,
        deletedMessage: GroupMessage? = null,
        groupName: String? = null
    ): Result<Unit> {
        val path = "groups/$groupId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val result = awaitQueuedWrite(
                task = db.document(path).update(
                    mapOf(
                        "deletedFor" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ),
                operationType = OperationType.UPDATE,
                path = path,
                isOnline = isOnline()
            )
            if (result.isSuccess) {
                val isPhoto = deletedMessage?.messageType == MessageType.IMAGE
                val snippet = when {
                    deletedMessage == null -> "Deleted for me"
                    isPhoto && deletedMessage.text.isNotBlank() -> "Photo: ${deletedMessage.text.take(120)}"
                    isPhoto -> "Photo${deletedMessage.mediaName?.let { ": $it" } ?: ""}"
                    deletedMessage.messageType == MessageType.VOICE -> "Voice message"
                    deletedMessage.text.isNotBlank() -> deletedMessage.text.take(180)
                    else -> deletedMessage.mediaName ?: deletedMessage.messageType.name
                }
                runCatching {
                    auditLogRepository?.logDeletion(
                        actionType = if (isPhoto) AuditActionType.DELETE_GROUP_PHOTO_FOR_ME else AuditActionType.DELETE_GROUP_MESSAGE_FOR_ME,
                        targetType = if (isPhoto) "PHOTO" else "MESSAGE",
                        targetId = messageId,
                        targetName = groupName?.takeIf { it.isNotBlank() }?.let { "Group: $it" } ?: "Group Chat",
                        previewText = snippet
                    )
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markGroupMessagesRead(
        groupId: String,
        messages: List<GroupMessage>,
        readReceiptsEnabled: Boolean = true
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (!readReceiptsEnabled) return Result.success(Unit)
        val path = "groups/$groupId/messages"
        return try {
            val targetIds = DeliveryStatusPolicy.resolveGroupReadReceiptMessageIds(
                messages = messages,
                currentUserId = uid,
                readReceiptsEnabled = true
            )
            if (targetIds.isNotEmpty()) {
                targetIds.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { msgId ->
                        val ref = db.collection("groups").document(groupId)
                            .collection("messages").document(msgId)
                        batch.update(
                            ref,
                            mapOf(
                                "readBy" to FieldValue.arrayUnion(uid),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    awaitQueuedWrite(
                        task = batch.commit(),
                        operationType = OperationType.UPDATE,
                        path = path,
                        isOnline = isOnline()
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupInfo(groupId: String, name: String, description: String): Result<Unit> {
        val path = "groups/$groupId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(InputValidator.MAX_GROUP_NAME)
            InputValidator.validateGroupName(cleanName)?.let {
                return Result.failure(IllegalArgumentException(it))
            }
            db.document(path).update(
                mapOf(
                    "name" to cleanName,
                    "description" to description.trim().take(InputValidator.MAX_GROUP_DESC),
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

    suspend fun addMember(groupId: String, userId: String): Result<Unit> = updateGroupField(
        groupId,
        mapOf("memberIds" to FieldValue.arrayUnion(userId), "updatedAt" to FieldValue.serverTimestamp())
    )

    suspend fun removeMember(groupId: String, userId: String): Result<Unit> = updateGroupField(
        groupId,
        mapOf(
            "memberIds" to FieldValue.arrayRemove(userId),
            "adminIds" to FieldValue.arrayRemove(userId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    suspend fun setAdmin(groupId: String, userId: String, isAdmin: Boolean): Result<Unit> = updateGroupField(
        groupId,
        mapOf(
            "adminIds" to if (isAdmin) FieldValue.arrayUnion(userId) else FieldValue.arrayRemove(userId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    )

    suspend fun leaveGroup(groupId: String, currentMembers: List<String>, currentAdmins: List<String>): Result<Unit> {
        val path = "groups/$groupId"
        return try {
            val uid = requireUserId()
            val newMembers = currentMembers.filter { it != uid }
            if (newMembers.isEmpty()) {
                return deleteGroup(groupId)
            }
            val newAdmins = currentAdmins.filter { it != uid }.ifEmpty {
                listOf(newMembers.first())
            }
            db.document(path).update(
                mapOf(
                    "memberIds" to newMembers,
                    "adminIds" to newAdmins,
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

    suspend fun deleteGroup(groupId: String, groupName: String? = null): Result<Unit> {
        val path = "groups/$groupId"
        return try {
            requireUserId()
            val resolvedName = groupName?.takeIf { it.isNotBlank() }
                ?: runCatching { db.document(path).get().await().getString("name") }.getOrNull()
            db.document(path).delete().await()
            runCatching {
                auditLogRepository?.logDeletion(
                    actionType = AuditActionType.DELETE_GROUP,
                    targetType = "GROUP",
                    targetId = groupId,
                    targetName = resolvedName ?: "Group",
                    previewText = "Deleted group \"${resolvedName ?: groupId}\""
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun updateGroupField(groupId: String, updates: Map<String, Any>): Result<Unit> {
        val path = "groups/$groupId"
        return try {
            requireUserId()
            db.document(path).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun searchMessagesInGroups(
        groupIds: List<String>,
        query: String
    ): Map<String, GroupMessage> = coroutineScope {
        val uid = auth.currentUser?.uid ?: return@coroutineScope emptyMap()
        val needle = query.trim().lowercase()
        if (needle.isEmpty() || groupIds.isEmpty()) return@coroutineScope emptyMap()

        groupIds.take(25).map { groupId ->
            async {
                val match = runCatching {
                    val snap = db.collection("groups").document(groupId).collection("messages")
                        .whereArrayContains("memberIds", uid)
                        .get()
                        .await()
                    snap.toObjects(GroupMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .asSequence()
                        .filter { it.deletedAt == null && !it.isDeletedFor(uid) }
                        .filter { msg ->
                            msg.text.lowercase().contains(needle) ||
                                (msg.mediaName?.lowercase()?.contains(needle) == true) ||
                                (msg.senderName?.lowercase()?.contains(needle) == true)
                        }
                        .maxByOrNull { it.timestamp?.toDate()?.time ?: 0L }
                }.getOrNull()
                if (match != null) groupId to match else null
            }
        }.awaitAll().filterNotNull().toMap()
    }
}
