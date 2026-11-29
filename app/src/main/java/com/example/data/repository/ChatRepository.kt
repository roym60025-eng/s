package com.example.data.repository

import com.example.domain.model.AuditActionType
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatRoom
import com.example.domain.model.DeliveryStatus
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
import com.google.firebase.firestore.Source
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
import kotlinx.coroutines.withTimeoutOrNull

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val auditLogRepository: AuditLogRepository? = null,
    private val isOnline: () -> Boolean = { true }
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing chats.")

    fun deterministicChatId(uid1: String, uid2: String): String {
        val sorted = listOf(uid1, uid2).sorted()
        return InputValidator.sanitizeId("${sorted[0]}_${sorted[1]}")
    }

    fun observeMyChats(): Flow<List<ChatRoom>> = flow {
        val uid = requireUserId()
        val path = "chats"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantIds", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<ChatRoom> { uid in it.pinnedBy }
                                .thenByDescending { it.lastMessageTime?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                        )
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

    fun observeChatRoom(chatId: String): Flow<ChatRoom?> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots(MetadataChanges.INCLUDE)
                .map { it.toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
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

    fun observeMessages(chatId: String, pageSize: Long = 40L): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("participantIds", uid)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    fun observeLatestMessageStatus(chatId: String): Flow<DeliveryStatus?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .maxByOrNull { it.timestamp?.toDate()?.time ?: Long.MAX_VALUE }
                        ?.status
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(null)
                }
        )
    }

    suspend fun getOrCreateChat(peerUid: String): Result<String> {
        var path = "chats"
        var operation = OperationType.GET
        return try {
            val uid = requireUserId()
            require(peerUid.isNotBlank() && peerUid != uid) { "Invalid chat recipient." }
            val chatId = deterministicChatId(uid, peerUid)
            val ref = db.collection("chats").document(chatId)
            path = ref.path
            val snap = if (isOnline()) {
                withTimeoutOrNull(2500L) { runCatching { ref.get().await() }.getOrNull() }
                    ?: runCatching { ref.get(Source.CACHE).await() }.getOrNull()
            } else {
                runCatching { ref.get(Source.CACHE).await() }.getOrNull()
            }
            if (snap == null || !snap.exists()) {
                operation = OperationType.CREATE
                val payload = mapOf(
                    "participantIds" to listOf(uid, peerUid).sorted(),
                    "createdBy" to uid,
                    "lastMessage" to "",
                    "lastMessageType" to MessageType.TEXT.name,
                    "typingUserIds" to emptyList<String>(),
                    "pinnedBy" to emptyList<String>(),
                    "mutedBy" to emptyList<String>(),
                    "unreadCounts" to mapOf(uid to 0L, peerUid to 0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                awaitQueuedWrite(ref.set(payload), OperationType.CREATE, path, isOnline())
                    .onFailure { createErr ->
                        val racedDoc = runCatching { ref.get(Source.CACHE).await() }.getOrNull()
                        if (racedDoc == null || !racedDoc.exists()) {
                            throw createErr
                        }
                    }
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, operation, path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        chatId: String,
        participantIds: List<String>,
        senderName: String,
        type: MessageType,
        text: String,
        mediaUrl: String? = null,
        mediaName: String? = null,
        mediaSizeBytes: Long? = null,
        voiceDurationMs: Long? = null,
        replyTo: ChatMessage? = null,
        replySenderFallback: String? = null,
        forwarded: Boolean = false
    ): Result<Unit> {
        var path = "chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(InputValidator.MAX_MESSAGE_TEXT)
            if (type == MessageType.TEXT && cleanText.isEmpty()) {
                return Result.failure(IllegalArgumentException("Message cannot be empty."))
            }

            val msgRef = db.collection("chats").document(chatId).collection("messages").document()
            path = msgRef.path

            val payload = InputValidator.nonNullFields(
                "chatId" to chatId,
                "senderId" to uid,
                "senderName" to senderName.take(80),
                "participantIds" to participantIds,
                "type" to type.name,
                "text" to cleanText,
                "mediaUrl" to mediaUrl,
                "mediaName" to mediaName?.take(255),
                "mediaSizeBytes" to mediaSizeBytes,
                "voiceDurationMs" to voiceDurationMs,
                "replyToId" to replyTo?.id?.take(128),
                "replyToText" to replyTo?.let { ReplyQuoteHelper.fromChatMessage(it) },
                "replyToSender" to replyTo?.let {
                    ReplyQuoteHelper.resolvePersistedReplySender(
                        senderId = it.senderId,
                        senderName = it.senderName,
                        fallbackName = replySenderFallback
                    )
                },
                "forwarded" to forwarded,
                "deliveryStatus" to DeliveryStatus.SENT.name,
                "readBy" to emptyList<String>(),
                "reactions" to emptyMap<String, String>(),
                "timestamp" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val summary = when (type) {
                MessageType.TEXT -> cleanText.take(120)
                MessageType.IMAGE -> "Photo"
                MessageType.VIDEO -> "Video"
                MessageType.DOCUMENT -> mediaName ?: "Document"
                MessageType.AUDIO -> "Audio file"
                MessageType.VOICE -> "Voice message"
            }

            val peerId = participantIds.firstOrNull { it != uid }
            val roomUpdates = mutableMapOf<String, Any>(
                "lastMessage" to summary,
                "lastMessageType" to type.name,
                "lastMessageSenderId" to uid,
                "lastMessageTime" to FieldValue.serverTimestamp(),
                "typingUserIds" to FieldValue.arrayRemove(uid),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (peerId != null) {
                roomUpdates["unreadCounts.$peerId"] = FieldValue.increment(1L)
            }

            val batch = db.batch()
            batch.set(msgRef, payload)
            batch.update(db.collection("chats").document(chatId), roomUpdates)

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

    suspend fun markChatDelivered(chatId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "chats/$chatId/messages"
        return try {
            val snap = db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("participantIds", uid)
                .get()
                .await()
            val msgs = snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val targetIds = DeliveryStatusPolicy.resolveDeliveryAckMessageIds(msgs, uid)
            if (targetIds.isNotEmpty()) {
                targetIds.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { msgId ->
                        val ref = db.collection("chats").document(chatId)
                            .collection("messages").document(msgId)
                        batch.update(
                            ref,
                            mapOf(
                                "deliveryStatus" to DeliveryStatus.DELIVERED.name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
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

    suspend fun markChatRead(
        chatId: String,
        messages: List<ChatMessage>,
        sendReadReceipt: Boolean = true,
        chatUnreadCount: Int? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            if (chatUnreadCount == null || chatUnreadCount > 0) {
                awaitQueuedWrite(
                    task = db.collection("chats").document(chatId).update(
                        mapOf(
                            "unreadCounts.$uid" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ),
                    operationType = OperationType.UPDATE,
                    path = "chats/$chatId",
                    isOnline = isOnline()
                )
            }

            val candidateMessages = if (messages.isNotEmpty()) {
                messages
            } else {
                db.collection("chats").document(chatId).collection("messages")
                    .whereArrayContains("participantIds", uid)
                    .get()
                    .await()
                    .toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

            val targets = DeliveryStatusPolicy.resolveOpenChatReceiptUpdates(
                messages = candidateMessages,
                currentUserId = uid,
                readReceiptsEnabled = sendReadReceipt
            )
            if (targets.isNotEmpty()) {
                targets.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { target ->
                        val ref = db.collection("chats").document(chatId)
                            .collection("messages").document(target.messageId)
                        val updates = mutableMapOf<String, Any>(
                            "deliveryStatus" to target.targetStatus.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (target.addReaderUid) {
                            updates["readBy"] = FieldValue.arrayUnion(uid)
                        }
                        batch.update(ref, updates)
                    }
                    awaitQueuedWrite(
                        task = batch.commit(),
                        operationType = OperationType.UPDATE,
                        path = "chats/$chatId/messages",
                        isOnline = isOnline()
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun setTyping(chatId: String, isTyping: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (!isOnline()) return Result.success(Unit)
        return try {
            val op = if (isTyping) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
            db.collection("chats").document(chatId).update(
                mapOf(
                    "typingUserIds" to op,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun togglePinChat(chatId: String, pinned: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val op = if (pinned) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
            db.collection("chats").document(chatId).update(
                mapOf("pinnedBy" to op, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun toggleMuteChat(chatId: String, muted: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val op = if (muted) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
            db.collection("chats").document(chatId).update(
                mapOf("mutedBy" to op, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun editMessage(chatId: String, messageId: String, newText: String): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"
        return try {
            requireUserId()
            val clean = newText.trim().take(InputValidator.MAX_MESSAGE_TEXT)
            require(clean.isNotEmpty()) { "Message text cannot be empty." }
            awaitQueuedWrite(
                task = db.document(path).update(
                    mapOf(
                        "text" to clean,
                        "editedAt" to FieldValue.serverTimestamp(),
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

    suspend fun deleteMessageForEveryone(
        chatId: String,
        messageId: String,
        deletedMessage: ChatMessage? = null,
        peerName: String? = null
    ): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"
        return try {
            requireUserId()
            val result = awaitQueuedWrite(
                task = db.document(path).update(
                    mapOf(
                        "text" to "This message was deleted",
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
                val snippet = when {
                    deletedMessage == null -> "Deleted message"
                    isPhoto && deletedMessage.text.isNotBlank() -> "Photo: ${deletedMessage.text.take(120)}"
                    isPhoto -> "Photo${deletedMessage.mediaName?.let { ": $it" } ?: ""}"
                    deletedMessage.messageType == MessageType.VOICE -> "Voice message"
                    deletedMessage.text.isNotBlank() -> deletedMessage.text.take(200)
                    else -> deletedMessage.mediaName ?: deletedMessage.messageType.name
                }
                runCatching {
                    auditLogRepository?.logDeletion(
                        actionType = if (isPhoto) AuditActionType.DELETE_CHAT_PHOTO else AuditActionType.DELETE_CHAT_MESSAGE,
                        targetType = if (isPhoto) "PHOTO" else "MESSAGE",
                        targetId = messageId,
                        targetName = peerName?.takeIf { it.isNotBlank() }?.let { "Chat with $it" } ?: "Direct Chat",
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

    suspend fun toggleReaction(chatId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val path = "chats/$chatId/messages/${message.id}"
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

    suspend fun searchMessagesInChats(
        chatIds: List<String>,
        query: String
    ): Map<String, ChatMessage> = coroutineScope {
        val uid = auth.currentUser?.uid ?: return@coroutineScope emptyMap()
        val needle = query.trim().lowercase()
        if (needle.isEmpty() || chatIds.isEmpty()) return@coroutineScope emptyMap()

        chatIds.take(25).map { chatId ->
            async {
                val match = runCatching {
                    val snap = db.collection("chats").document(chatId).collection("messages")
                        .whereArrayContains("participantIds", uid)
                        .get()
                        .await()
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .asSequence()
                        .filter { !it.isDeleted }
                        .filter { msg ->
                            msg.text.lowercase().contains(needle) ||
                                (msg.mediaName?.lowercase()?.contains(needle) == true)
                        }
                        .maxByOrNull { it.timestamp?.toDate()?.time ?: 0L }
                }.getOrNull()
                if (match != null) chatId to match else null
            }
        }.awaitAll().filterNotNull().toMap()
    }
}
