package com.muffle.scada.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChartHistoryStore(context: Context) {
    private val dir = File(context.filesDir, "chart_sessions").also { it.mkdirs() }
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private val fileFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())

    fun listSessions(): List<ChartSession> {
        return dir.listFiles()
            ?.filter { it.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { readFile(it) }
            ?: emptyList()
    }

    fun save(progId: Int, points: List<ChartPoint>): ChartSession? {
        if (points.size < 2) return null
        val now = System.currentTimeMillis()
        val id = fileFmt.format(Date(now))
        val title = "Прог.$progId · ${fmt.format(Date(now))} · ${points.size} т."
        val session = ChartSession(id, title, progId, now, points)
        val json = JSONObject().apply {
            put("id", id)
            put("title", title)
            put("progId", progId)
            put("savedAtMs", now)
            put("points", JSONArray().also { arr ->
                points.forEach { p ->
                    arr.put(
                        JSONObject()
                            .put("label", p.label)
                            .put("currentT", p.currentT.toDouble())
                            .put("setT", p.setT.toDouble())
                            .put("timestampMs", p.timestampMs)
                    )
                }
            })
        }
        File(dir, "$id.json").writeText(json.toString())
        // хранить не больше 30 сессий
        dir.listFiles()?.filter { it.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(30)
            ?.forEach { it.delete() }
        return session
    }

    fun load(id: String): ChartSession? {
        val f = File(dir, "$id.json")
        if (!f.exists()) return null
        return readFile(f)
    }

    fun toCsv(points: List<ChartPoint>): String {
        val sb = StringBuilder("time,label,current_t,set_t\n")
        points.forEach { p ->
            sb.append(p.timestampMs).append(',')
                .append('"').append(p.label.replace("\"", "'")).append('"').append(',')
                .append(p.currentT).append(',')
                .append(p.setT).append('\n')
        }
        return sb.toString()
    }

    private fun readFile(f: File): ChartSession? = runCatching {
        val json = JSONObject(f.readText())
        val arr = json.getJSONArray("points")
        val points = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    ChartPoint(
                        label = o.optString("label"),
                        currentT = o.optDouble("currentT").toFloat(),
                        setT = o.optDouble("setT").toFloat(),
                        timestampMs = o.optLong("timestampMs"),
                    )
                )
            }
        }
        ChartSession(
            id = json.optString("id", f.nameWithoutExtension),
            title = json.optString("title", f.nameWithoutExtension),
            progId = json.optInt("progId"),
            savedAtMs = json.optLong("savedAtMs", f.lastModified()),
            points = points,
        )
    }.getOrNull()
}
