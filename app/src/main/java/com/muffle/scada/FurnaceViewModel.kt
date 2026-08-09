package com.muffle.scada

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muffle.scada.data.AlarmEvent
import com.muffle.scada.data.AlarmJournalStore
import com.muffle.scada.data.ChartHistoryStore
import com.muffle.scada.data.ChartPoint
import com.muffle.scada.data.ChartSession
import com.muffle.scada.data.FurnaceApi
import com.muffle.scada.data.FurnaceState
import com.muffle.scada.data.FurnaceStatus
import com.muffle.scada.data.SettingsStore
import com.muffle.scada.voice.ScadaTtsAnnouncer
import com.muffle.scada.voice.VoiceAnnouncer
import com.muffle.scada.wifi.FurnaceWifiConnector
import com.muffle.scada.wifi.WifiPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ScadaUiState(
    val status: FurnaceStatus = FurnaceStatus(),
    val chart: List<ChartPoint> = emptyList(),
    val progId: Int = 1,
    val baseUrl: String = FurnaceApi.DEFAULT_BASE_URL,
    val voiceEnabled: Boolean = true,
    val tempVoiceEnabled: Boolean = true,
    val tempStepC: Int = 10,
    val screenLocked: Boolean = false,
    val busy: Boolean = false,
    val toast: String? = null,
    val sessions: List<ChartSession> = emptyList(),
    val showHistory: Boolean = false,
    val viewingHistory: Boolean = false,
    val alarms: List<AlarmEvent> = emptyList(),
    val showAlarms: Boolean = false,
    val wifiPhase: WifiPhase = WifiPhase.IDLE,
    val wifiSsid: String? = null,
)

class FurnaceViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore(app)
    private val api = FurnaceApi(settings.baseUrl)
    private val voice = VoiceAnnouncer(app).also { it.setEnabled(settings.voiceEnabled) }
    private val tts = ScadaTtsAnnouncer(app).also {
        it.setBusyCheck { voice.isPlaying() }
        it.setTempEnabled(settings.tempVoiceEnabled)
        it.setTempStepC(settings.tempStepC)
    }
    private val history = ChartHistoryStore(app)
    private val alarms = AlarmJournalStore(app)
    private val wifi = FurnaceWifiConnector(app)

    private val _ui = MutableStateFlow(
        ScadaUiState(
            progId = settings.progId,
            baseUrl = settings.baseUrl,
            voiceEnabled = settings.voiceEnabled,
            tempVoiceEnabled = settings.tempVoiceEnabled,
            tempStepC = settings.tempStepC,
            alarms = alarms.list(),
        )
    )
    val ui: StateFlow<ScadaUiState> = _ui.asStateFlow()

    private var pollJob: Job? = null
    private var wifiJob: Job? = null
    private var failStreak = 0
    private var prevState: FurnaceState = FurnaceState.UNKNOWN
    private var lastJournalError: String? = null
    private var liveChart = listOf<ChartPoint>()
    private var permissionsReady = false
    private var lastNoWifiVoiceAt = 0L
    private var nextAutoWifiAt = 0L

    init {
        refreshSessions()
        startPolling()
        refreshWifiUi()
    }

    fun onWifiPermissionResult() {
        permissionsReady = true
        nextAutoWifiAt = 0L
        ensureWifiLink(fromUser = false)
    }

    fun onAppResumed() {
        refreshWifiUi()
        if (permissionsReady && !_ui.value.status.connected) {
            ensureWifiLink(fromUser = false)
        }
    }

    fun connectWifi() {
        if (_ui.value.screenLocked) return
        nextAutoWifiAt = 0L
        ensureWifiLink(fromUser = true)
    }

    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                pollOnce()
                delay(POLL_MS)
            }
        }
    }

    private fun ensureWifiLink(fromUser: Boolean) {
        if (!permissionsReady && !fromUser) return

        // Живая SoftAP (SSID часто unknown) — только keepAlive, НИКОГДА requestNetwork
        if (wifi.hasFurnaceLink()) {
            wifi.keepAlive()
            _ui.update {
                it.copy(wifiPhase = WifiPhase.CONNECTED, wifiSsid = wifi.currentSsid())
            }
            if (fromUser) {
                _ui.update { it.copy(toast = "Wi‑Fi: ${FurnaceWifiConnector.TARGET_SSID}") }
            }
            viewModelScope.launch { pollOnce() }
            return
        }

        if (wifiJob?.isActive == true) {
            if (fromUser) {
                _ui.update { it.copy(toast = "Уже подключаюсь к ${FurnaceWifiConnector.TARGET_SSID}…") }
            }
            return
        }
        val now = System.currentTimeMillis()
        if (!fromUser && now < nextAutoWifiAt) return

        val inAlarm = _ui.value.status.state == FurnaceState.ERROR

        wifiJob = viewModelScope.launch {
            refreshWifiUi()

            // Гонка: пока ждали — линка могла восстановиться / SSID проясниться
            if (wifi.hasFurnaceLink()) {
                wifi.keepAlive()
                setWifiPhase(WifiPhase.CONNECTED, "Wi‑Fi: ${FurnaceWifiConnector.TARGET_SSID}")
                pollOnce()
                return@launch
            }

            if (!wifi.isWifiEnabled()) {
                wifi.ensureWifiOn()
                delay(800)
            }
            if (!wifi.isWifiEnabled()) {
                nextAutoWifiAt = System.currentTimeMillis() + AUTO_WIFI_RETRY_MS
                setWifiPhase(WifiPhase.NO_WIFI, "Wi‑Fi выключен на планшете")
                if (!inAlarm) speakNoWifi()
                return@launch
            }

            if (wifi.hasFurnaceLink()) {
                wifi.keepAlive()
                setWifiPhase(WifiPhase.CONNECTED, "Wi‑Fi: ${FurnaceWifiConnector.TARGET_SSID}")
                pollOnce()
                return@launch
            }

            setWifiPhase(WifiPhase.SEARCHING, "Ищу ${FurnaceWifiConnector.TARGET_SSID}…")
            if (!inAlarm && !voice.isPlaying()) {
                voice.speak(VoiceAnnouncer.Phrases.WIFI_SEARCHING)
            }
            wifi.triggerScan()
            delay(1200)

            if (wifi.hasFurnaceLink()) {
                wifi.keepAlive()
                setWifiPhase(WifiPhase.CONNECTED, "Wi‑Fi: ${FurnaceWifiConnector.TARGET_SSID}")
                pollOnce()
                return@launch
            }

            val visible = wifi.isFurnaceApVisible()
            if (!visible && fromUser) {
                _ui.update { it.copy(toast = "В эфире не видно AP — пробую подключить…") }
            }

            setWifiPhase(WifiPhase.CONNECTING, "Подключение к ${FurnaceWifiConnector.TARGET_SSID}…")
            val result = wifi.connect(timeoutMs = 25_000L)
            result.onSuccess {
                nextAutoWifiAt = Long.MAX_VALUE / 4
                setWifiPhase(WifiPhase.CONNECTED, "Wi‑Fi: ${FurnaceWifiConnector.TARGET_SSID}")
                delay(400)
                pollOnce()
            }.onFailure { e ->
                if (wifi.keepAlive() && wifi.hasFurnaceLink()) {
                    setWifiPhase(WifiPhase.CONNECTED, "Wi‑Fi: ${FurnaceWifiConnector.TARGET_SSID}")
                    pollOnce()
                    return@launch
                }
                nextAutoWifiAt = System.currentTimeMillis() + AUTO_WIFI_RETRY_MS
                setWifiPhase(
                    WifiPhase.NO_WIFI,
                    e.message ?: "Нет Wi‑Fi контроллера (${FurnaceWifiConnector.TARGET_SSID})",
                )
                if (!inAlarm) speakNoWifi()
            }
            refreshWifiUi()
        }
    }

    private fun speakNoWifi() {
        val now = System.currentTimeMillis()
        if (now - lastNoWifiVoiceAt < 8_000L) return
        lastNoWifiVoiceAt = now
        voice.speak(VoiceAnnouncer.Phrases.NO_WIFI)
    }

    private fun setWifiPhase(phase: WifiPhase, toast: String?) {
        _ui.update {
            it.copy(
                wifiPhase = phase,
                wifiSsid = wifi.currentSsid(),
                toast = toast,
            )
        }
    }

    private fun refreshWifiUi() {
        val linked = wifi.hasFurnaceLink()
        if (linked) wifi.keepAlive()
        _ui.update {
            it.copy(
                wifiSsid = wifi.currentSsid(),
                wifiPhase = when {
                    it.status.connected || linked -> WifiPhase.CONNECTED
                    it.wifiPhase == WifiPhase.SEARCHING || it.wifiPhase == WifiPhase.CONNECTING -> it.wifiPhase
                    !wifi.isWifiEnabled() -> WifiPhase.NO_WIFI
                    else -> it.wifiPhase
                },
            )
        }
    }

    private suspend fun pollOnce() {
        val result = api.fetchStatus()
        result.onSuccess { st ->
            failStreak = 0
            val stateBefore = prevState
            val wasRun = stateBefore == FurnaceState.RUN || stateBefore == FurnaceState.PAUSE
            val ended = wasRun && (st.state == FurnaceState.STOP || st.state == FurnaceState.ERROR)

            maybeLogAlarm(st)

            _ui.update { prev ->
                val wifiPhase = if (prev.wifiPhase == WifiPhase.SEARCHING ||
                    prev.wifiPhase == WifiPhase.CONNECTING
                ) {
                    prev.wifiPhase
                } else {
                    WifiPhase.CONNECTED
                }
                if (prev.viewingHistory) {
                    prev.copy(status = st, toast = null, wifiPhase = wifiPhase, wifiSsid = wifi.currentSsid())
                } else {
                    val point = ChartPoint(
                        label = st.time,
                        currentT = st.currentT,
                        setT = st.setT,
                    )
                    val base = if (stateBefore == FurnaceState.STOP && st.state == FurnaceState.RUN) {
                        emptyList()
                    } else {
                        prev.chart
                    }
                    val nextChart = (base + point).takeLast(MAX_POINTS)
                    liveChart = nextChart
                    prev.copy(
                        status = st,
                        chart = nextChart,
                        toast = null,
                        wifiPhase = wifiPhase,
                        wifiSsid = wifi.currentSsid(),
                    )
                }
            }
            if (ended && liveChart.size >= 2) {
                history.save(st.progId.takeIf { it > 0 } ?: _ui.value.progId, liveChart)
                refreshSessions()
            }

            val s = _ui.value
            voice.onStatus(
                st.state,
                true,
                st.step,
                st.progId.takeIf { it > 0 } ?: s.progId,
                st.errorCode,
                st.stepType,
            )
            tts.onStatus(
                prevState = stateBefore,
                st = st,
                processVoice = s.voiceEnabled,
            )
            prevState = st.state
            if (st.state != FurnaceState.ERROR) lastJournalError = null
            // Держим bind к SoftAP всегда (авария/RUN/STOP) — не даём Android увести трафик
            wifi.keepAlive()
        }.onFailure { e ->
            failStreak++
            // Пока SoftAP жив — только keepAlive. requestNetwork здесь ЗАПРЕЩЁН:
            // он снимал callback и реально рвал Wi‑Fi при моргании HTTP.
            if (wifi.hasFurnaceLink() || wifi.keepAlive()) {
                _ui.update {
                    it.copy(
                        status = it.status.copy(
                            connected = false,
                            lastError = e.message,
                        ),
                        wifiPhase = WifiPhase.CONNECTED,
                        wifiSsid = wifi.currentSsid(),
                    )
                }
                return@onFailure
            }

            if (failStreak >= 3) {
                val keepAlarm = _ui.value.status.state == FurnaceState.ERROR
                _ui.update {
                    it.copy(
                        status = it.status.copy(
                            connected = false,
                            state = if (keepAlarm) FurnaceState.ERROR else FurnaceState.UNKNOWN,
                            lastError = e.message,
                        ),
                        wifiSsid = wifi.currentSsid(),
                    )
                }
                if (!keepAlarm) {
                    voice.onStatus(FurnaceState.UNKNOWN, false, 0, _ui.value.progId)
                    prevState = FurnaceState.UNKNOWN
                }
                val phase = _ui.value.wifiPhase
                if (phase != WifiPhase.SEARCHING && phase != WifiPhase.CONNECTING) {
                    nextAutoWifiAt = 0L
                    ensureWifiLink(fromUser = false)
                }
            }
        }
    }

    private fun maybeLogAlarm(st: FurnaceStatus) {
        if (st.state != FurnaceState.ERROR) return
        val code = st.errorCode.ifBlank { "alarm" }
        if (code == lastJournalError) return
        lastJournalError = code
        val reason = st.errorLabelRu().ifBlank { "Авария" }
        alarms.add(
            errorCode = code,
            reasonRu = reason,
            progId = st.progId.takeIf { it > 0 } ?: _ui.value.progId,
            currentT = st.currentT,
            clock = st.time,
        )
        _ui.update { it.copy(alarms = alarms.list()) }
    }

    fun setProgId(id: Int) {
        if (_ui.value.screenLocked) return
        val clamped = id.coerceIn(1, 99)
        settings.progId = clamped
        _ui.update { it.copy(progId = clamped) }
    }

    fun setBaseUrl(url: String) {
        if (_ui.value.screenLocked) return
        val normalized = if (url.startsWith("http")) url else "http://$url"
        api.setBaseUrl(normalized)
        val saved = api.getBaseUrl()
        settings.baseUrl = saved
        _ui.update { it.copy(baseUrl = saved) }
    }

    fun setVoiceEnabled(enabled: Boolean) {
        if (_ui.value.screenLocked) return
        settings.voiceEnabled = enabled
        voice.setEnabled(enabled)
        _ui.update { it.copy(voiceEnabled = enabled) }
        if (enabled) voice.speak(VoiceAnnouncer.Phrases.VOICE_ON)
    }

    fun setTempVoiceEnabled(enabled: Boolean) {
        if (_ui.value.screenLocked) return
        settings.tempVoiceEnabled = enabled
        tts.setTempEnabled(enabled)
        _ui.update {
            it.copy(
                tempVoiceEnabled = enabled,
                toast = if (enabled) {
                    "Температура: каждые ${it.tempStepC} °C"
                } else {
                    "Озвучка температуры выкл."
                },
            )
        }
    }

    fun setTempStepC(step: Int) {
        if (_ui.value.screenLocked) return
        val s = when (step) {
            5, 10, 20 -> step
            else -> 10
        }
        settings.tempStepC = s
        tts.setTempStepC(s)
        _ui.update {
            it.copy(tempStepC = s, toast = "Шаг озвучки: $s °C")
        }
    }

    fun setScreenLocked(locked: Boolean) {
        _ui.update {
            it.copy(
                screenLocked = locked,
                toast = if (locked) "Экран заблокирован" else "Экран разблокирован",
            )
        }
    }

    fun start() {
        if (_ui.value.screenLocked) return
        send("start")
    }

    fun pause() {
        if (_ui.value.screenLocked) return
        send("pause")
    }

    fun stop() {
        if (_ui.value.screenLocked) return
        send("stop")
    }

    private fun send(cmd: String) {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val prog = _ui.value.progId
            val result = api.sendCommand(cmd, prog)
            result.onSuccess {
                delay(200)
                pollOnce()
            }.onFailure { e ->
                _ui.update { it.copy(toast = "Команда $cmd: ${e.message}") }
                voice.speak(VoiceAnnouncer.Phrases.CMD_ERROR)
            }
            _ui.update { it.copy(busy = false) }
        }
    }

    fun clearToast() {
        _ui.update { it.copy(toast = null) }
    }

    fun clearChart() {
        if (_ui.value.screenLocked) return
        liveChart = emptyList()
        _ui.update { it.copy(chart = emptyList(), viewingHistory = false) }
    }

    fun saveChartNow() {
        if (_ui.value.screenLocked) return
        val points = if (_ui.value.viewingHistory) _ui.value.chart else liveChart
        val prog = _ui.value.status.progId.takeIf { it > 0 } ?: _ui.value.progId
        val saved = history.save(prog, points)
        refreshSessions()
        _ui.update {
            it.copy(toast = if (saved != null) "График сохранён" else "Мало точек для сохранения")
        }
    }

    fun openHistory() {
        if (_ui.value.screenLocked) return
        refreshSessions()
        _ui.update { it.copy(showHistory = true) }
    }

    fun closeHistory() {
        _ui.update { it.copy(showHistory = false) }
    }

    fun loadSession(id: String) {
        if (_ui.value.screenLocked) return
        val s = history.load(id) ?: return
        _ui.update {
            it.copy(
                chart = s.points,
                viewingHistory = true,
                showHistory = false,
                toast = "История: ${s.title}",
            )
        }
    }

    fun backToLiveChart() {
        if (_ui.value.screenLocked) return
        _ui.update { it.copy(chart = liveChart, viewingHistory = false, toast = "Живой график") }
    }

    fun openAlarms() {
        if (_ui.value.screenLocked) return
        _ui.update { it.copy(showAlarms = true, alarms = alarms.list()) }
    }

    fun closeAlarms() {
        _ui.update { it.copy(showAlarms = false) }
    }

    fun clearAlarms() {
        if (_ui.value.screenLocked) return
        alarms.clear()
        lastJournalError = null
        _ui.update { it.copy(alarms = emptyList(), toast = "Журнал аварий очищен") }
    }

    fun exportCsv() {
        if (_ui.value.screenLocked) return
        viewModelScope.launch {
            val points = _ui.value.chart
            if (points.size < 2) {
                _ui.update { it.copy(toast = "Нет данных для CSV") }
                return@launch
            }
            val csv = history.toCsv(points)
            val file = withContext(Dispatchers.IO) {
                val f = File(getApplication<Application>().cacheDir, "muffle_chart.csv")
                f.writeText(csv)
                f
            }
            val uri = FileProvider.getUriForFile(
                getApplication(),
                "${getApplication<Application>().packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Muffle chart")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                getApplication<Application>().startActivity(
                    Intent.createChooser(intent, "Выгрузка CSV").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                _ui.update { s -> s.copy(toast = "Не удалось открыть Share") }
            }
        }
    }

    private fun refreshSessions() {
        _ui.update { it.copy(sessions = history.listSessions()) }
    }

    override fun onCleared() {
        pollJob?.cancel()
        wifiJob?.cancel()
        wifi.releaseRequest(unbind = true)
        voice.shutdown()
        tts.shutdown()
        super.onCleared()
    }

    companion object {
        private const val POLL_MS = 1000L
        private const val MAX_POINTS = 3600
        private const val AUTO_WIFI_RETRY_MS = 30_000L
    }
}
