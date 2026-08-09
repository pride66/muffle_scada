package com.muffle.scada.data

data class FurnaceStatus(
    val currentT: Float = 0f,
    val setT: Float = 0f,
    val state: FurnaceState = FurnaceState.UNKNOWN,
    val progId: Int = 0,
    val step: Int = 0,
    val totalSteps: Int = 0,
    val stepType: String = "",
    val stepRemainSec: Long = 0,
    val runElapsedSec: Long = 0,
    /** no_sensor | over_temp | runaway | "" */
    val errorCode: String = "",
    val time: String = "--:--:--",
    val connected: Boolean = false,
    val lastError: String? = null,
) {
    fun errorLabelRu(): String = when (errorCode) {
        "no_sensor" -> "Нет датчика"
        "over_temp" -> "Перегрев"
        "runaway" -> "Нет роста температуры"
        else -> if (state == FurnaceState.ERROR) "Авария" else ""
    }

    fun stepRemainLabel(): String {
        if (state != FurnaceState.RUN && state != FurnaceState.PAUSE) return "--:--:--"
        val s = stepRemainSec.coerceAtLeast(0)
        val hh = s / 3600
        val mm = (s % 3600) / 60
        val ss = s % 60
        return if (hh > 0) String.format("%d:%02d:%02d", hh, mm, ss)
        else String.format("%02d:%02d", mm, ss)
    }

    fun stepTypeRu(): String = when (stepType.uppercase()) {
        "RAMP" -> "Нагрев"
        "HOLD" -> "Выдержка"
        "COOL" -> "Охлаждение"
        else -> stepType.ifBlank { "—" }
    }
}

enum class FurnaceState {
    STOP, RUN, PAUSE, ERROR, UNKNOWN;

    companion object {
        fun fromApi(raw: String?): FurnaceState = when (raw?.uppercase()) {
            "STOP" -> STOP
            "RUN" -> RUN
            "PAUSE" -> PAUSE
            "ERROR" -> ERROR
            else -> UNKNOWN
        }
    }

    fun labelRu(): String = when (this) {
        STOP -> "СТОП"
        RUN -> "РАБОТА"
        PAUSE -> "ПАУЗА"
        ERROR -> "АВАРИЯ"
        UNKNOWN -> "НЕТ СВЯЗИ"
    }
}

data class ChartPoint(
    val label: String,
    val currentT: Float,
    val setT: Float,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class ChartSession(
    val id: String,
    val title: String,
    val progId: Int,
    val savedAtMs: Long,
    val points: List<ChartPoint>,
)
