package com.example.calls

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Manages looping incoming-call ringtone playback and vibration while respecting
 * device ringer mode, audio focus, and call lifecycle transitions.
 */
class CallRingtoneController(private val appContext: Context) {

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var activeCallId: String? = null
    private var mediaPlayer: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null
    private var fallbackToneJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null

    fun startRinging(callId: String) {
        if (callId.isBlank()) return
        synchronized(lock) {
            if (activeCallId == callId && (mediaPlayer != null || fallbackRingtone != null || fallbackToneJob?.isActive == true)) {
                return
            }
            stopInternalLocked()
            activeCallId = callId

            val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
            if (ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return
            }

            startVibration()

            if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                requestAudioFocusLocked()
                val started = startMediaPlayerLocked() || startSystemRingtoneLocked()
                if (!started) {
                    startFallbackToneLoopLocked()
                }
            }
        }
    }

    fun stopRinging(callId: String? = null) {
        synchronized(lock) {
            if (callId != null && activeCallId != null && activeCallId != callId) {
                return
            }
            stopInternalLocked()
        }
    }

    private fun stopInternalLocked() {
        activeCallId = null
        fallbackToneJob?.cancel()
        fallbackToneJob = null

        runCatching {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                reset()
                release()
            }
        }
        mediaPlayer = null

        runCatching {
            fallbackRingtone?.stop()
        }
        fallbackRingtone = null

        stopVibration()
        abandonAudioFocusLocked()
    }

    private fun resolveRingtoneUri(): Uri? {
        return RingtoneManager.getActualDefaultRingtoneUri(appContext, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun ringtoneAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun startMediaPlayerLocked(): Boolean {
        val uri = resolveRingtoneUri() ?: return false
        return runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(ringtoneAudioAttributes())
                setDataSource(appContext, uri)
                isLooping = true
                setVolume(1.0f, 1.0f)
                prepare()
                start()
            }
            mediaPlayer = player
            true
        }.getOrElse {
            false
        }
    }

    private fun startSystemRingtoneLocked(): Boolean {
        val uri = resolveRingtoneUri() ?: return false
        return runCatching {
            val ringtone = RingtoneManager.getRingtone(appContext, uri) ?: return false
            ringtone.audioAttributes = ringtoneAudioAttributes()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = true
            }
            ringtone.play()
            fallbackRingtone = ringtone
            true
        }.getOrElse {
            false
        }
    }

    private fun startFallbackToneLoopLocked() {
        fallbackToneJob = scope.launch {
            val toneGen = runCatching { ToneGenerator(AudioManager.STREAM_RING, 85) }.getOrNull()
            try {
                while (isActive) {
                    runCatching { toneGen?.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1100) }
                    delay(2200L)
                }
            } finally {
                runCatching {
                    toneGen?.stopTone()
                    toneGen?.release()
                }
            }
        }
    }

    private fun requestAudioFocusLocked() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(ringtoneAudioAttributes())
                .build()
            focusRequest = req
            runCatching { manager.requestAudioFocus(req) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                manager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_RING,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    private fun abandonAudioFocusLocked() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { req ->
                runCatching { manager.abandonAudioFocusRequest(req) }
            }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { manager.abandonAudioFocus(null) }
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun startVibration() {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        val pattern = longArrayOf(0L, 650L, 950L)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val effect = VibrationEffect.createWaveform(pattern, 0)
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_RINGTONE)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(pattern, 0)
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, ringtoneAudioAttributes())
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        }
    }

    private fun stopVibration() {
        runCatching { getVibrator()?.cancel() }
    }
}
