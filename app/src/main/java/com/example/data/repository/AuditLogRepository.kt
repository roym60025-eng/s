package com.example.data.repository

import android.os.Build
import android.util.Log
import com.example.domain.model.AdminMember
import com.example.domain.model.AuditActionType
import com.example.domain.model.AuditCategory
import com.example.domain.model.AuditLogEntry
import com.example.domain.model.UserProfile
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
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AuditLogRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val isOnline: () -> Boolean = { true }
) {
    companion object {
        const val SUPER_ADMIN_EMAIL = "roym60025@gmail.com"
    }

    @Volatile
    private var lastLoggedSessionUid: String? = null

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing audit logs.")

    fun isSuperAdminCurrentUser(): Boolean {
        val user = auth.currentUser ?: return false
        return user.email?.trim()?.equals(SUPER_ADMIN_EMAIL, ignoreCase = true) == true
    }

    fun clearSessionMarker() {
        lastLoggedSessionUid = null
    }

    fun observeIsAppAdmin(): Flow<Boolean> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(false)
            return@flow
        }
        if (isSuperAdminCurrentUser()) {
            emit(true)
            return@flow
        }
        val path = "admins/$uid"
        emitAll(
            db.collection("admins").document(uid)
                .snapshots()
                .map { snap -> isSuperAdminCurrentUser() || snap.exists() }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    emit(isSuperAdminCurrentUser())
                }
        )
    }

    fun observeAuditLogs(limit: Long = 200L): Flow<List<AuditLogEntry>> = flow {
        val uid = requireUserId()
        val path = "auditLogs"
        emitAll(
            db.collection(path)
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(limit)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snap ->
                    snap.toObjects(AuditLogEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    fun observeAllUsersForAdmin(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<UserProfile> { it.online }
                                .thenByDescending { it.lastSeen?.toDate()?.time ?: it.updatedAt?.toDate()?.time ?: 0L }
                                .thenBy { it.displayName.lowercase() }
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

    fun observeAdminMembers(): Flow<List<AdminMember>> = flow {
        val uid = requireUserId()
        val path = "admins"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdminMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.displayName.lowercase() }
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
                    emit(emptyList())
                }
        )
    }

    suspend fun setAdminAccess(targetUser: UserProfile, makeAdmin: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User must be signed in."))
        val path = "admins/${targetUser.uid}"
        return try {
            val ref = db.document(path)
            if (makeAdmin) {
                val payload = InputValidator.nonNullFields(
                    "uid" to targetUser.uid,
                    "displayName" to targetUser.displayName.ifBlank { "Member" }.take(80),
                    "addedBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            } else {
                ref.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (makeAdmin) OperationType.CREATE else OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAuditLog(logId: String): Result<Unit> {
        val path = "auditLogs/$logId"
        return try {
            requireUserId()
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun logSessionOpenedIfNeeded(uid: String) {
        if (uid.isBlank() || lastLoggedSessionUid == uid) return
        logEventInternal(
            category = AuditCategory.LOGIN,
            actionType = AuditActionType.SESSION_OPENED,
            targetType = "USER",
            targetId = uid,
            targetName = null,
            previewText = "Opened app session",
            waitForServerAck = false
        )
        lastLoggedSessionUid = uid
    }

    suspend fun logLogin(
        actionType: AuditActionType,
        detail: String? = null
    ) {
        val uid = auth.currentUser?.uid ?: return
        logEventInternal(
            category = AuditCategory.LOGIN,
            actionType = actionType,
            targetType = "USER",
            targetId = uid,
            targetName = null,
            previewText = detail ?: actionType.label,
            waitForServerAck = false
        )
        lastLoggedSessionUid = uid
    }

    suspend fun logDeletion(
        actionType: AuditActionType,
        targetType: String? = null,
        targetId: String? = null,
        targetName: String? = null,
        previewText: String? = null,
        waitForServerAck: Boolean = false
    ) {
        logEventInternal(
            category = AuditCategory.DELETE,
            actionType = actionType,
            targetType = targetType,
            targetId = targetId,
            targetName = targetName,
            previewText = previewText,
            waitForServerAck = waitForServerAck
        )
    }

    private suspend fun logEventInternal(
        category: AuditCategory,
        actionType: AuditActionType,
        targetType: String?,
        targetId: String?,
        targetName: String?,
        previewText: String?,
        waitForServerAck: Boolean
    ) {
        val user = auth.currentUser ?: return
        val uid = user.uid
        var path = "auditLogs"
        try {
            val profileSnap = runCatching {
                db.collection("users").document(uid).get().await()
            }.getOrNull()
            val profileName = profileSnap?.getString("displayName")?.takeIf { it.isNotBlank() }
            val profilePhoto = profileSnap?.getString("photoUrl")?.takeIf { it.isNotBlank() }
            val resolvedPhone = user.phoneNumber?.takeIf { it.isNotBlank() }
                ?: runCatching {
                    db.collection("users").document(uid)
                        .collection("private").document("settings")
                        .get().await()
                        .getString("phoneNumber")
                }.getOrNull()?.takeIf { it.isNotBlank() }

            val actorName = (
                profileName
                    ?: user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                    ?: resolvedPhone
                    ?: "Member"
                ).trim().take(80)

            val docRef = db.collection("auditLogs").document()
            path = docRef.path

            val payload = InputValidator.nonNullFields(
                "actorUid" to uid,
                "actorName" to actorName,
                "actorEmail" to user.email?.takeIf { it.isNotBlank() }?.take(254),
                "actorPhone" to resolvedPhone?.take(32),
                "actorPhotoUrl" to (profilePhoto ?: user.photoUrl?.toString())?.takeIf { it.length <= 120000 },
                "category" to category.name,
                "actionType" to actionType.name,
                "targetType" to targetType?.take(32),
                "targetId" to targetId?.take(128),
                "targetName" to targetName?.takeIf { it.isNotBlank() }?.take(120),
                "previewText" to previewText?.takeIf { it.isNotBlank() }?.take(300),
                "deviceInfo" to buildDeviceInfo(),
                "timestamp" to FieldValue.serverTimestamp()
            )

            if (waitForServerAck) {
                docRef.set(payload).await()
            } else {
                awaitQueuedWrite(
                    task = docRef.set(payload),
                    operationType = OperationType.CREATE,
                    path = path,
                    isOnline = isOnline()
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuditLog", "Audit event skipped (${actionType.name}): ${e.message}")
            handleFirestoreError(e, OperationType.CREATE, path)
        }
    }

    private fun buildDeviceInfo(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val model = Build.MODEL.orEmpty().trim()
        val deviceLabel = if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }
        return "$deviceLabel • Android ${Build.VERSION.RELEASE}".trim().take(120)
    }
}
