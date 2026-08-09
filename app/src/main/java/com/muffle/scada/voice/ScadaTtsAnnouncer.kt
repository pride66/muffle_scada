package com.muffle.scada.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import com.muffle.scada.data.FurnaceState
import com.muffle.scada.data.FurnaceStatus
import java.util.Locale

/**
 * Динамическая озвучка через системный TTS (без MP3):
 * — температура каждые N °C в RUN;
 * — остаток выдержки 10…1 мин;
 * — «Алгоритм выполнен».
 */
class ScadaTtsAnnouncer(context: Context) {
    private val app = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var tempEnabled = true
    private var stepC = 10
    private var lastTempBucket: Int? = null
    private var lastHoldMin: Int? = null
    private var busyCheck: (() -> Boolean)? = null

    init {
        tts = TextToSpeech(app) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                val ru = Locale("ru", "RU")
                val r = tts?.setLanguage(ru)
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setSpeechRate(0.95f)
            }
        }
    }

    fun setTempEnabled(value: Boolean) {
        tempEnabled = value
        if (!value) lastTempBucket = null
    }

    fun setTempStepC(step: Int) {
        val s = when (step) {
            5, 10, 20 -> step
            else -> 10
        }
        if (s != stepC) {
            stepC = s
            lastTempBucket = null
        }
    }

    fun setBusyCheck(check: () -> Boolean) {
        busyCheck = check
    }

    fun onStatus(prevState: FurnaceState, st: FurnaceStatus, processVoice: Boolean) {
        if (!ready) return

        if (st.state != FurnaceState.RUN) {
            lastTempBucket = null
            if (st.state != FurnaceState.PAUSE) lastHoldMin = null
        }

        if (processVoice) {
            maybeHoldRemain(st)
            maybeProgramDone(prevState, st)
        }

        if (tempEnabled) {
            maybeTemp(st)
        }
    }

    private fun maybeTemp(st: FurnaceStatus) {
        if (st.state != FurnaceState.RUN || st.currentT.isNaN()) return
        val bucket = bucketOf(st.currentT)
        val prev = lastTempBucket
        if (prev == null) {
            lastTempBucket = bucket
            return
        }
        if (bucket == prev) return
        if (busyCheck?.invoke() == true) return
        lastTempBucket = bucket
        val degrees = bucket * stepC
        if (degrees < 0) return
        speak("$degrees градусов", "temp_$degrees")
    }

    private fun maybeHoldRemain(st: FurnaceStatus) {
        if (st.state != FurnaceState.RUN) return
        if (!st.stepType.equals("HOLD", ignoreCase = true)) {
            lastHoldMin = null
            return
        }
        val mins = (st.stepRemainSec / 60L).toInt()
        if (mins !in 1..10) {
            if (mins > 10) lastHoldMin = null
            return
        }
        val prev = lastHoldMin
        if (prev != null && mins >= prev) return
        if (busyCheck?.invoke() == true) return
        lastHoldMin = mins
        speak("Осталось $mins ${minuteWord(mins)}", "hold_$mins")
    }

    private fun maybeProgramDone(prevState: FurnaceState, st: FurnaceStatus) {
        val wasRun = prevState == FurnaceState.RUN || prevState == FurnaceState.PAUSE
        if (wasRun && st.state == FurnaceState.STOP) {
            lastHoldMin = null
            lastTempBucket = null
            if (busyCheck?.invoke() == true) {
                // всё равно скажем чуть позже — повторим при следующем STOP уже не сработает
                speak("Алгоритм выполнен", "prog_done")
                return
            }
            speak("Алгоритм выполнен", "prog_done")
        }
    }

    private fun speak(text: String, utteranceId: String) {
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId)
    }

    private fun bucketOf(temp: Float): Int {
        val t = temp.toInt()
        return if (t >= 0) t / stepC else (t - (stepC - 1)) / stepC
    }

    private fun minuteWord(n: Int): String {
        val n10 = n % 10
        val n100 = n % 100
        return when {
            n100 in 11..14 -> "минут"
            n10 == 1 -> "минута"
            n10 in 2..4 -> "минуты"
            else -> "минут"
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
