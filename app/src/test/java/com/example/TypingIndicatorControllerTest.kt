package com.example

import com.example.messaging.PeerTypingSignal
import com.example.messaging.TypingIndicatorController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TypingIndicatorControllerTest {

    @Test
    fun `typing throttles repeated keystrokes and clears after idle timeout`() = runTest {
        val events = mutableListOf<Boolean>()
        val controller = TypingIndicatorController(
            scope = backgroundScope,
            cleanupDispatcher = StandardTestDispatcher(testScheduler),
            heartbeatIntervalMs = 4_000L,
            idleTimeoutMs = 3_000L,
            nowMs = { testScheduler.currentTime },
            onSetTyping = { typing ->
                events += typing
                Result.success(Unit)
            }
        )

        controller.onComposerTextChanged("h")
        runCurrent()
        assertEquals(listOf(true), events)

        advanceTimeBy(1_000L)
        controller.onComposerTextChanged("he")
        advanceTimeBy(1_000L)
        controller.onComposerTextChanged("hel")
        runCurrent()
        assertEquals(listOf(true), events)

        // Heartbeat fires after 4s since the initial write.
        advanceTimeBy(2_000L)
        controller.onComposerTextChanged("hell")
        runCurrent()
        assertEquals(listOf(true, true), events)

        // Idle for 3s clears typing state automatically.
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(listOf(true, true, false), events)
    }

    @Test
    fun `clearing text or cancelling stops debounce and clears typing once`() = runTest {
        val events = mutableListOf<Boolean>()
        val controller = TypingIndicatorController(
            scope = backgroundScope,
            cleanupDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { testScheduler.currentTime },
            onSetTyping = { typing ->
                events += typing
                Result.success(Unit)
            }
        )

        controller.onComposerTextChanged("hi")
        runCurrent()
        controller.onComposerTextChanged("")
        runCurrent()
        // Calling clearTyping again when already cleared is a no-op.
        controller.clearTyping()
        runCurrent()

        assertEquals(listOf(true, false), events)
    }

    @Test
    fun `sending message resets typing without redundant false write`() = runTest {
        val events = mutableListOf<Boolean>()
        val controller = TypingIndicatorController(
            scope = backgroundScope,
            cleanupDispatcher = StandardTestDispatcher(testScheduler),
            idleTimeoutMs = 3_000L,
            nowMs = { testScheduler.currentTime },
            onSetTyping = { typing ->
                events += typing
                Result.success(Unit)
            }
        )

        controller.onComposerTextChanged("hello")
        runCurrent()
        controller.onMessageSent()
        advanceTimeBy(5_000L)
        runCurrent()

        assertEquals(listOf(true), events)
    }

    @Test
    fun `peer typing signal emits live updates and expires if peer goes stale`() = runTest {
        val controller = TypingIndicatorController(
            scope = backgroundScope,
            cleanupDispatcher = StandardTestDispatcher(testScheduler),
            stalePeerTimeoutMs = 12_000L,
            nowMs = { testScheduler.currentTime },
            onSetTyping = { Result.success(Unit) }
        )

        val signalFlow = MutableStateFlow(PeerTypingSignal(isPresent = false, updatedAtMs = 0L))
        val observed = mutableListOf<Boolean>()
        val job = backgroundScope.launch {
            controller.observePeerTyping(signalFlow).collect { observed += it }
        }
        runCurrent()
        assertFalse(observed.last())

        // Peer starts typing
        signalFlow.value = PeerTypingSignal(isPresent = true, updatedAtMs = 1_000L)
        runCurrent()
        assertTrue(observed.last())

        // Peer sends heartbeat at +4s -> still active after 10s total
        advanceTimeBy(4_000L)
        signalFlow.value = PeerTypingSignal(isPresent = true, updatedAtMs = 5_000L)
        runCurrent()
        advanceTimeBy(8_000L)
        runCurrent()
        assertTrue(observed.last())

        // No further updates for 12s after heartbeat -> expires to false
        advanceTimeBy(4_500L)
        runCurrent()
        assertFalse(observed.last())

        job.cancel()
    }
}
