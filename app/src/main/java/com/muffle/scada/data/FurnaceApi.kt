package com.muffle.scada.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class FurnaceApi(
    private var baseUrl: String = DEFAULT_BASE_URL,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun setBaseUrl(url: String) {
        baseUrl = url.trimEnd('/')
    }

    fun getBaseUrl(): String = baseUrl

    suspend fun fetchStatus(): Result<FurnaceStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/api/status").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("Пустой ответ")
                val json = JSONObject(body)
                FurnaceStatus(
                    currentT = json.optDouble("current_t", 0.0).toFloat(),
                    setT = json.optDouble("set_t", 0.0).toFloat(),
                    state = FurnaceState.fromApi(json.optString("state")),
                    progId = json.optInt("cur_prog", 0),
                    step = json.optInt("cur_step", 0),
                    totalSteps = json.optInt("total_steps", 0),
                    stepType = json.optString("step_type", ""),
                    stepRemainSec = json.optLong("step_remain_s", 0L),
                    runElapsedSec = json.optLong("run_elapsed_s", 0L),
                    errorCode = json.optString("error", ""),
                    time = json.optString("time", "--:--:--"),
                    connected = true,
                )
            }
        }
    }

    suspend fun sendCommand(cmd: String, progId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$baseUrl/api/command?cmd=$cmd&prog=$progId"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = resp.body?.string().orEmpty()
                    error(msg.ifBlank { "HTTP ${resp.code}" })
                }
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://192.168.4.1"
        const val DEFAULT_SSID = "muffle_wifi"
    }
}
