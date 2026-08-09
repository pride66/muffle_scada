package com.muffle.scada.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muffle.scada.ScadaUiState
import com.muffle.scada.data.FurnaceApi
import com.muffle.scada.data.FurnaceState
import com.muffle.scada.wifi.WifiPhase
import kotlinx.coroutines.delay

private val Bg = Color(0xFF0B1218)
private val Panel = Color(0xFF15202B)
private val TextPrimary = Color(0xFFE8EEF4)
private val TextMuted = Color(0xFF8FA3B5)
private val Accent = Color(0xFFE74C3C)
private val OkGreen = Color(0xFF27AE60)
private val Warn = Color(0xFFF39C12)

@Composable
fun ScadaScreen(
    state: ScadaUiState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onProgChange: (Int) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onVoiceToggle: (Boolean) -> Unit,
    onTempVoiceToggle: (Boolean) -> Unit,
    onTempStepChange: (Int) -> Unit,
    onScreenLockToggle: (Boolean) -> Unit,
    onClearChart: () -> Unit,
    onClearToast: () -> Unit,
    onExit: () -> Unit,
    onSaveChart: () -> Unit,
    onOpenHistory: () -> Unit,
    onCloseHistory: () -> Unit,
    onLoadSession: (String) -> Unit,
    onBackToLive: () -> Unit,
    onExportCsv: () -> Unit,
    onConnectWifi: () -> Unit,
    onOpenAlarms: () -> Unit,
    onCloseAlarms: () -> Unit,
    onClearAlarms: () -> Unit,
) {
    val context = LocalContext.current
    var progText by remember(state.progId) { mutableStateOf(state.progId.toString()) }
    var urlText by remember(state.baseUrl) { mutableStateOf(state.baseUrl.removePrefix("http://")) }
    var confirmExit by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(3500)
            onClearToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .padding(10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.padding(end = 8.dp)) {
                    Text(
                        "MUFFLE SCADA",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(wifiSubtitle(state), color = TextMuted, fontSize = 11.sp)
                }
                // Все иконки — один размер; сдвиг влево ~2 см от правого края
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 76.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
                ) {
                    ToolbarIcon(
                        onClick = { showSettings = true },
                        image = Icons.Default.Settings,
                        desc = "Установки",
                        tint = TextPrimary,
                    )
                    ToolbarIcon(
                        onClick = onOpenAlarms,
                        image = Icons.Default.Warning,
                        desc = "Журнал",
                        tint = Accent,
                    )
                    ToolbarIcon(
                        onClick = { onScreenLockToggle(!state.screenLocked) },
                        image = if (state.screenLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        desc = "Замок",
                        tint = if (state.screenLocked) Warn else TextMuted,
                    )
                    ToolbarIcon(
                        onClick = onConnectWifi,
                        image = Icons.Default.Wifi,
                        desc = "Wi‑Fi",
                        tint = when (state.wifiPhase) {
                            WifiPhase.CONNECTED -> OkGreen
                            WifiPhase.NO_WIFI -> Accent
                            WifiPhase.SEARCHING, WifiPhase.CONNECTING -> Warn
                            else -> TextMuted
                        },
                    )
                    ToolbarIcon(
                        onClick = { confirmExit = true },
                        image = Icons.AutoMirrored.Filled.ExitToApp,
                        desc = "Выход",
                        tint = TextMuted,
                    )
                    ToolbarIcon(
                        onClick = onSaveChart,
                        image = Icons.Default.Save,
                        desc = "Диск",
                        tint = TextMuted,
                    )
                    ToolbarIcon(
                        onClick = onOpenHistory,
                        image = Icons.Default.History,
                        desc = "История",
                        tint = TextMuted,
                    )
                    ToolbarIcon(
                        onClick = onExportCsv,
                        image = Icons.Default.Share,
                        desc = "CSV",
                        tint = TextMuted,
                    )
                    ToolbarIcon(
                        onClick = onClearChart,
                        image = Icons.Default.Clear,
                        desc = "Очистить",
                        tint = TextMuted,
                    )
                }
            }

            // Монитор: слева статус+кнопки, справа большой график
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatusCard(
                    state = state,
                    busy = state.busy,
                    onStart = onStart,
                    onPause = onPause,
                    onStop = onStop,
                    modifier = Modifier
                        .widthIn(min = 240.dp, max = 300.dp)
                        .fillMaxHeight(),
                )

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (state.viewingHistory) "История графика" else "Монитор температуры",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.viewingHistory) {
                            TextButton(onClick = onBackToLive) {
                                Text("← Живой", color = OkGreen, fontSize = 13.sp)
                            }
                        }
                    }
                    TempChart(
                        points = state.chart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        }

        if (state.screenLocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC0B1218))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Lock, null, tint = Warn)
                    Text("Экран заблокирован", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Случайные нажатия отключены", color = TextMuted)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { onScreenLockToggle(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = OkGreen),
                    ) {
                        Icon(Icons.Default.LockOpen, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Разблокировать")
                    }
                }
            }
        }

        state.toast?.let { msg ->
            Text(
                msg,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .background(Accent, RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    if (showSettings && !state.screenLocked) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Установки") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Программа", color = TextMuted, modifier = Modifier.weight(1f))
                        OutlinedTextField(
                            value = progText,
                            onValueChange = {
                                progText = it.filter { c -> c.isDigit() }.take(2)
                                progText.toIntOrNull()?.let(onProgChange)
                            },
                            modifier = Modifier.width(80.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors(),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Голос (события)", color = TextMuted, modifier = Modifier.weight(1f))
                        Switch(checked = state.voiceEnabled, onCheckedChange = onVoiceToggle)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Озвучка температуры", color = TextMuted)
                            Text("каждые ${state.tempStepC}° в РАБОТЕ", color = TextMuted, fontSize = 12.sp)
                        }
                        Switch(checked = state.tempVoiceEnabled, onCheckedChange = onTempVoiceToggle)
                    }
                    Text("Шаг озвучки °C", color = TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 20).forEach { step ->
                            val selected = state.tempStepC == step
                            OutlinedButton(
                                onClick = { onTempStepChange(step) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (selected) OkGreen else TextMuted,
                                ),
                            ) { Text("$step") }
                        }
                    }
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text("IP контроллера") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors(),
                        trailingIcon = {
                            TextButton(onClick = { onBaseUrlChange(urlText) }) { Text("OK") }
                        },
                    )
                    TextButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                        },
                    ) {
                        Text("Системные настройки Wi‑Fi", color = TextMuted)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text("Готово") }
            },
            containerColor = Panel,
            titleContentColor = TextPrimary,
            textContentColor = TextMuted,
        )
    }

    if (confirmExit && !state.screenLocked) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Выйти из SCADA?") },
            text = { Text("Приложение закроется. Контроллер продолжит работу сам.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    onExit()
                }) { Text("Выход", color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) { Text("Отмена") }
            },
            containerColor = Panel,
            titleContentColor = TextPrimary,
            textContentColor = TextMuted,
        )
    }

    if (state.showHistory) {
        AlertDialog(
            onDismissRequest = onCloseHistory,
            title = { Text("Сохранённые прогоны") },
            text = {
                if (state.sessions.isEmpty()) {
                    Text("Пока пусто.")
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp)) {
                        items(state.sessions, key = { it.id }) { s ->
                            TextButton(
                                onClick = { onLoadSession(s.id) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(s.title, color = TextPrimary) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseHistory) { Text("Закрыть") }
            },
            containerColor = Panel,
            titleContentColor = TextPrimary,
            textContentColor = TextMuted,
        )
    }

    if (state.showAlarms) {
        AlertDialog(
            onDismissRequest = onCloseAlarms,
            title = { Text("Журнал аварий") },
            text = {
                if (state.alarms.isEmpty()) {
                    Text("Аварий пока не было.")
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(state.alarms, key = { it.id }) { a ->
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Text(a.timeLabel, color = TextMuted, fontSize = 12.sp)
                                Text(a.reasonRu, color = Accent, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Прог.${a.progId} · ${a.currentT.toInt()} °C",
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseAlarms) { Text("Закрыть") }
            },
            dismissButton = {
                if (state.alarms.isNotEmpty()) {
                    TextButton(onClick = onClearAlarms) { Text("Очистить", color = Accent) }
                }
            },
            containerColor = Panel,
            titleContentColor = TextPrimary,
            textContentColor = TextMuted,
        )
    }
}

@Composable
private fun ToolbarIcon(
    onClick: () -> Unit,
    image: ImageVector,
    desc: String,
    tint: Color,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = image,
            contentDescription = desc,
            tint = tint,
            modifier = Modifier.size(30.dp),
        )
    }
}

private fun wifiSubtitle(state: ScadaUiState): String {
    val ssid = state.wifiSsid
    return when (state.wifiPhase) {
        WifiPhase.CONNECTED -> "Wi‑Fi: ${ssid ?: FurnaceApi.DEFAULT_SSID}"
        WifiPhase.SEARCHING -> "Ищу ${FurnaceApi.DEFAULT_SSID}…"
        WifiPhase.CONNECTING -> "Подключаю ${FurnaceApi.DEFAULT_SSID}…"
        WifiPhase.NO_WIFI -> "Нет Wi‑Fi · ${FurnaceApi.DEFAULT_SSID}"
        WifiPhase.IDLE -> "AP: ${FurnaceApi.DEFAULT_SSID}"
    }
}

@Composable
private fun StatusCard(
    state: ScadaUiState,
    busy: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val st = state.status
    val stateColor = when (st.state) {
        FurnaceState.RUN -> OkGreen
        FurnaceState.PAUSE -> Warn
        FurnaceState.ERROR -> Accent
        FurnaceState.STOP -> TextMuted
        FurnaceState.UNKNOWN -> Accent
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .background(if (st.connected) OkGreen else Accent, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        if (st.connected) "ONLINE" else "OFFLINE",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(st.time, color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            }
            Text(
                "${st.currentT.toInt()} °C",
                color = Accent,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ControlBtn("START", OkGreen, !busy, Modifier.weight(1f), onStart)
                ControlBtn(
                    if (st.state == FurnaceState.PAUSE) "CONT" else "PAUSE",
                    Warn,
                    !busy && st.state != FurnaceState.ERROR,
                    Modifier.weight(1f),
                    onPause,
                )
                ControlBtn("STOP", Accent, !busy, Modifier.weight(1f), onStop)
            }
            Spacer(Modifier.weight(1f))
            Text("Уставка: ${st.setT.toInt()} °C", color = TextPrimary, fontSize = 16.sp)
            Text(st.state.labelRu(), color = stateColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (st.state == FurnaceState.ERROR) {
                Text(st.errorLabelRu(), color = Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "Прог. ${if (st.progId > 0) st.progId else state.progId}" +
                    " · Этап ${st.step}" +
                    if (st.totalSteps > 0) "/${st.totalSteps}" else "",
                color = TextMuted,
                fontSize = 13.sp,
            )
            Text(
                "${st.stepTypeRu()} · ${st.stepRemainLabel()}",
                color = TextPrimary,
                fontSize = 15.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun ControlBtn(
    label: String,
    color: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            disabledContainerColor = color.copy(alpha = 0.35f),
        ),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
    ) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedBorderColor = Accent,
    unfocusedBorderColor = TextMuted,
    focusedLabelColor = TextMuted,
    unfocusedLabelColor = TextMuted,
    cursorColor = Accent,
)
