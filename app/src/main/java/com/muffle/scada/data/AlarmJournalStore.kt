package com.muffle.scada.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AlarmEvent(
    val id: String,
    val timeMs: Long,
    val timeLabel: String,
    val errorCode: String,
    val reasonRu: String,
    val progId: Int,
    val currentT: Float,
)

class AlarmJournalStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault())

    fun list(): List<AlarmEvent> {
        val raw = prefs.getString(KEY, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        AlarmEvent(
                            id = o.optString("id"),
                            timeMs = o.optLong("timeMs"),
                            timeLabel = o.optString("timeLabel"),
                            errorCode = o.optString("errorCode"),
                            reasonRu = o.optString("reasonRu"),
                            progId = o.optInt("progId"),
                            currentT = o.optDouble("currentT").toFloat(),
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    fun add(errorCode: String, reasonRu: String, progId: Int, currentT: Float, clock: String): AlarmEvent {
        val now = System.currentTimeMillis()
        val ev = AlarmEvent(
            id = now.toString(),
            timeMs = now,
            timeLabel = if (clock.isNotBlank() && clock != "--:--:--") {
                "${fmt.format(Date(now)).substring(0, 10)} $clock"
            } else {
                fmt.format(Date(now))
            },
            errorCode = errorCode,
            reasonRu = reasonRu.ifBlank { "Авария" },
            progId = progId,
            currentT = currentT,
        )
        val next = (listOf(ev) + list()).take(MAX)
        save(next)
        return ev
    }

    fun clear() {
        prefs.edit().putString(KEY, "[]").apply()
    }

    private fun save(items: List<AlarmEvent>) {
        val arr = JSONArray()
        items.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("timeMs", e.timeMs)
                    .put("timeLabel", e.timeLabel)
                    .put("errorCode", e.errorCode)
                    .put("reasonRu", e.reasonRu)
                    .put("progId", e.progId)
                    .put("currentT", e.currentT.toDouble()),
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        private const val PREFS = "muffle_alarm_journal"
        private const val KEY = "events"
        private const val MAX = 100
    }
}
