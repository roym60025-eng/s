package com.example.messaging

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

data class PeerTypingSignal(
    val isPresent: Boolean,
    val updatedAtMs: Long
)

class TypingIndicatorController(
    private val scope: CoroutineScope,
    private val cleanupDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val heartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val stalePeerTimeoutMs: Long = DEFAULT_STALE_PEER_TIMEOUT_MS,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val onSetTyping: suspend (Boolean) -> Result<Unit>
) {
    private var debounceJob: Job? = null
    private var writeJob: Job? = null
    private var isLocalTypingSent = false
    private var lastTypingWriteMs: Long? = null

    fun onComposerTextChanged(text: String) {
        if (text.isBlank()) {
            clearTyping()
            return
        }

        debounceJob?.cancel()
        val now = nowMs()
        val lastWrite = lastTypingWriteMs
        val needsWrite = !isLocalTypingSent || lastWrite == null || (now - lastWrite) >= heartbeatIntervalMs
        if (needsWrite) {
            isLocalTypingSent = true
            lastTypingWriteMs = now
            writeJob?.cancel()
            writeJob = scope.launch {
                val result = onSetTyping(true)
                if (result.isFailure) {
                    lastTypingWriteMs = null
                }
            }
        }

        debounceJob = scope.launch {
            delay(idleTimeoutMs)
            clearTyping()
        }
    }

    /**
     * Marks local typing as cleared and returns whether a remote typing flag was active.
     */
    fun onMessageSent(): Boolean {
        val wasActive = isLocalTypingSent
        debounceJob?.cancel()
        debounceJob = null
        writeJob?.cancel()
        writeJob = null
        isLocalTypingSent = false
        lastTypingWriteMs = null
        return wasActive
    }

    fun clearTyping(detached: Boolean = false, forceRemoteClear: Boolean = false) {
        debounceJob?.cancel()
        debounceJob = null
        if (!isLocalTypingSent && !forceRemoteClear) return

        isLocalTypingSent = false
        lastTypingWriteMs = null
        writeJob?.cancel()
        if (detached) {
            CoroutineScope(SupervisorJob() + cleanupDispatcher).launch {
                onSetTyping(false)
            }
        } else {
            writeJob = scope.launch {
                onSetTyping(false)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePeerTyping(signals: Flow<PeerTypingSignal>): Flow<Boolean> =
        signals
            .distinctUntilChanged()
            .transformLatest { signal ->
                if (!signal.isPresent) {
                    emit(false)
                } else {
                    emit(true)
                    delay(stalePeerTimeoutMs)
                    emit(false)
                }
            }
            .distinctUntilChanged()

    companion object {
        const val DEFAULT_HEARTBEAT_INTERVAL_MS = 4_000L
        const val DEFAULT_IDLE_TIMEOUT_MS = 3_000L
        const val DEFAULT_STALE_PEER_TIMEOUT_MS = 12_000L
    }
}
