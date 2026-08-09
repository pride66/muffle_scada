package com.muffle.scada.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.muffle.scada.data.FurnaceState
import java.util.ArrayDeque

class VoiceAnnouncer(context: Context) {
    private val appContext = context.applicationContext
    private var player: MediaPlayer? = null
    private var enabled = true
    private var lastState: FurnaceState? = null
    private var lastConnected: Boolean? = null
    private var lastStep: Int? = null
    private var lastAnnouncedStepType: String? = null
    private var lastErrorCode: String? = null
    private var wasRunning = false
    private val queue = ArrayDeque<String>()
    private var playing = false

    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) {
            queue.clear()
            stopPlayer()
        }
    }

    fun speak(phraseKey: String) {
        enqueue(phraseKey)
    }

    /** Идёт ли озвучка MP3 (чтобы TTS не перебивал аварию/этап). */
    fun isPlaying(): Boolean = playing

    fun onStatus(
        state: FurnaceState,
        connected: Boolean,
        step: Int,
        progId: Int,
        errorCode: String = "",
        stepType: String = "",
    ) {
        if (!enabled) return

        val prevConnected = lastConnected
        // Краткий сбой опроса при живой SoftAP не должен давать «связь потеряна»
        // и перебивать аварию. LINK_LOST только если реально ушли в UNKNOWN без связи.
        if (prevConnected == true && !connected) {
            if (state == FurnaceState.UNKNOWN) {
                enqueue(Phrases.LINK_LOST)
            }
        } else if (prevConnected == false && connected) {
            enqueue(Phrases.LINK_OK)
        }
        lastConnected = connected
        if (!connected) {
            lastState = state
            return
        }

        val prevState = lastState
        if (prevState != null && prevState != state) {
            when (state) {
                FurnaceState.RUN -> {
                    if (prevState == FurnaceState.PAUSE) {
                        enqueue(Phrases.CONTINUE)
                    } else if (prevState == FurnaceState.STOP || prevState == FurnaceState.ERROR) {
                        enqueue(Phrases.PROGRAM_STARTED)
                        wasRunning = true
                        if (step > 0) announceStep(step, stepType)
                    }
                }
                FurnaceState.PAUSE -> enqueue(Phrases.PAUSE)
                FurnaceState.STOP -> {
                    if (wasRunning || prevState == FurnaceState.RUN || prevState == FurnaceState.PAUSE) {
                        enqueue(Phrases.STOPPED)
                    }
                    wasRunning = false
                    lastErrorCode = null
                    lastStep = null
                    lastAnnouncedStepType = null
                }
                FurnaceState.ERROR -> announceError(errorCode)
                FurnaceState.UNKNOWN -> Unit
            }
        } else if (state == FurnaceState.ERROR) {
            val code = errorCode.trim()
            if (code.isNotBlank() && code != lastErrorCode) {
                announceError(code)
            } else if (prevState != FurnaceState.ERROR && lastErrorCode == null) {
                announceError(code)
            }
        }

        if (state == FurnaceState.RUN) {
            wasRunning = true
            // смена этапа во время работы (не с паузы и не дубль старта)
            if (prevState == FurnaceState.RUN &&
                lastStep != null &&
                step > 0 &&
                step != lastStep
            ) {
                announceStep(step, stepType)
            } else if (
                step > 0 &&
                stepType.isNotBlank() &&
                stepType.uppercase() != lastAnnouncedStepType &&
                (lastStep == null || step == lastStep)
            ) {
                // тип пришёл чуть позже номера — доозвучить только тип
                announceStepType(stepType)
            }
        }

        if (state != FurnaceState.STOP) {
            lastStep = step
        }
        lastState = state
        @Suppress("UNUSED_PARAMETER")
        val unused = progId
    }

    private fun announceStep(step: Int, stepType: String) {
        val key = "voice_step_$step"
        if (rawExists(key)) {
            enqueue(key)
        } else {
            enqueue(Phrases.STEP)
        }
        // Новый номер этапа — тип озвучиваем всегда, даже если тот же (два нагрева подряд)
        lastAnnouncedStepType = null
        announceStepType(stepType)
    }

    private fun announceStepType(stepType: String) {
        val normalized = stepType.trim().uppercase()
        val key = when (normalized) {
            "RAMP" -> Phrases.STEP_RAMP
            "HOLD" -> Phrases.STEP_HOLD
            "COOL" -> Phrases.STEP_COOL
            else -> return
        }
        if (normalized == lastAnnouncedStepType) return
        enqueue(key)
        lastAnnouncedStepType = normalized
    }

    private fun rawExists(name: String): Boolean {
        return appContext.resources.getIdentifier(name, "raw", appContext.packageName) != 0
    }

    private fun announceError(code: String) {
        val normalized = code.trim()
        val reason = when (normalized) {
            "no_sensor" -> Phrases.NO_SENSOR
            "runaway" -> Phrases.RUNAWAY
            "over_temp" -> Phrases.OVER_TEMP
            else -> null
        }
        if (reason != null) {
            enqueue(reason)
            lastErrorCode = normalized
        } else {
            enqueue(Phrases.ALARM)
            if (normalized.isNotBlank()) lastErrorCode = normalized
        }
    }

    fun shutdown() {
        queue.clear()
        stopPlayer()
    }

    private fun enqueue(phraseKey: String) {
        if (!enabled || phraseKey.isBlank()) return
        queue.addLast(phraseKey)
        pump()
    }

    private fun pump() {
        if (!enabled || playing) return
        val next = queue.pollFirst() ?: return
        if (!startPlayer(next)) {
            when {
                next.startsWith("voice_step_") && startPlayer(Phrases.STEP) -> return
                next != Phrases.ALARM && startPlayer(Phrases.ALARM) -> return
                else -> pump()
            }
        }
    }

    private fun startPlayer(phraseKey: String): Boolean {
        val resId = appContext.resources.getIdentifier(
            phraseKey,
            "raw",
            appContext.packageName,
        )
        if (resId == 0) return false
        return try {
            stopPlayer()
            val mp = MediaPlayer.create(appContext, resId) ?: return false
            player = mp
            playing = true
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setOnCompletionListener {
                stopPlayer()
                pump()
            }
            mp.setOnErrorListener { _, _, _ ->
                stopPlayer()
                pump()
                true
            }
            mp.start()
            true
        } catch (_: Exception) {
            stopPlayer()
            false
        }
    }

    private fun stopPlayer() {
        playing = false
        try {
            player?.setOnCompletionListener(null)
            player?.setOnErrorListener(null)
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }

    object Phrases {
        const val LINK_LOST = "voice_link_lost"
        const val LINK_OK = "voice_link_ok"
        const val CONTINUE = "voice_continue"
        const val PROGRAM_STARTED = "voice_program_started"
        const val PAUSE = "voice_pause"
        const val STOPPED = "voice_stopped"
        const val ALARM = "voice_alarm"
        const val NO_SENSOR = "voice_no_sensor"
        const val RUNAWAY = "voice_runaway"
        const val OVER_TEMP = "voice_over_temp"
        const val STEP = "voice_step"
        const val STEP_RAMP = "voice_step_ramp"
        const val STEP_HOLD = "voice_step_hold"
        const val STEP_COOL = "voice_step_cool"
        const val VOICE_ON = "voice_on"
        const val CMD_ERROR = "voice_cmd_error"
        const val WIFI_SEARCHING = "voice_wifi_searching"
        const val NO_WIFI = "voice_no_wifi"
    }
}
