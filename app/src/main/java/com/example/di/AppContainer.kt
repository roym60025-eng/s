package com.example.di

import android.content.Context
import com.example.R
import com.example.calls.CallRingtoneController
import com.example.calls.GroupCallWebRtcController
import com.example.calls.WebRtcCallManager
import com.example.data.local.PreferencesDataStore
import com.example.data.remote.StorageMediaRepository
import com.example.data.repository.AuditLogRepository
import com.example.data.repository.AuthAndUserRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.GroupRepository
import com.example.notifications.IncomingNotificationMonitor
import com.example.security.KeystoreManager
import com.example.utils.ConnectivityObserver
import com.example.utils.VoiceRecorderPlayer
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings

class AppContainer(appContext: Context) {
    private val context = appContext.applicationContext
    private val databaseId: String by lazy { context.getString(R.string.firestore_database_id) }

    val connectivityObserver: ConnectivityObserver by lazy {
        ConnectivityObserver(context)
    }

    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(databaseId).apply {
            runCatching {
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(100L * 1024L * 1024L)
                            .build()
                    )
                    .build()
            }
        }
    }
    val auth by lazy { Firebase.auth }

    val keystoreManager: KeystoreManager by lazy { KeystoreManager() }
    val preferencesDataStore: PreferencesDataStore by lazy {
        PreferencesDataStore(context, keystoreManager)
    }
    val storageMediaRepository: StorageMediaRepository by lazy {
        StorageMediaRepository(context)
    }
    val voiceRecorderPlayer: VoiceRecorderPlayer by lazy {
        VoiceRecorderPlayer(context)
    }

    val auditLogRepository: AuditLogRepository by lazy {
        AuditLogRepository(firestore, auth) { connectivityObserver.isOnline.value }
    }
    val authAndUserRepository: AuthAndUserRepository by lazy {
        AuthAndUserRepository(firestore, auth, auditLogRepository) { connectivityObserver.isOnline.value }
    }
    val chatRepository: ChatRepository by lazy {
        ChatRepository(firestore, auth, auditLogRepository) { connectivityObserver.isOnline.value }
    }
    val groupRepository: GroupRepository by lazy {
        GroupRepository(firestore, auth, auditLogRepository) { connectivityObserver.isOnline.value }
    }
    val callRepository: CallRepository by lazy {
        CallRepository(firestore, auth)
    }
    val callRingtoneController: CallRingtoneController by lazy {
        CallRingtoneController(context)
    }
    val webRtcCallManager: WebRtcCallManager by lazy {
        WebRtcCallManager(context, callRepository)
    }
    val groupCallWebRtcController: GroupCallWebRtcController by lazy {
        GroupCallWebRtcController(context, callRepository, webRtcCallManager.eglBase)
    }
    val notificationMonitor: IncomingNotificationMonitor by lazy {
        IncomingNotificationMonitor(
            appContext = context,
            authRepository = authAndUserRepository,
            chatRepository = chatRepository,
            groupRepository = groupRepository,
            callRepository = callRepository,
            preferencesDataStore = preferencesDataStore,
            callRingtoneController = callRingtoneController
        )
    }
}
