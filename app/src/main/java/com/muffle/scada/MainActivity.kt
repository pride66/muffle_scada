package com.muffle.scada

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.muffle.scada.ui.ScadaScreen

class MainActivity : ComponentActivity() {
    private val vm: FurnaceViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.onWifiPermissionResult()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestWifiPermissions()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFE74C3C),
                    background = Color(0xFF0B1218),
                    surface = Color(0xFF15202B),
                )
            ) {
                val state by vm.ui.collectAsStateWithLifecycle()
                ScadaScreen(
                    state = state,
                    onStart = vm::start,
                    onPause = vm::pause,
                    onStop = vm::stop,
                    onProgChange = vm::setProgId,
                    onBaseUrlChange = vm::setBaseUrl,
                    onVoiceToggle = vm::setVoiceEnabled,
                    onTempVoiceToggle = vm::setTempVoiceEnabled,
                    onTempStepChange = vm::setTempStepC,
                    onScreenLockToggle = vm::setScreenLocked,
                    onClearChart = vm::clearChart,
                    onClearToast = vm::clearToast,
                    onExit = { finishAffinity() },
                    onSaveChart = vm::saveChartNow,
                    onOpenHistory = vm::openHistory,
                    onCloseHistory = vm::closeHistory,
                    onLoadSession = vm::loadSession,
                    onBackToLive = vm::backToLiveChart,
                    onExportCsv = vm::exportCsv,
                    onConnectWifi = vm::connectWifi,
                    onOpenAlarms = vm::openAlarms,
                    onCloseAlarms = vm::closeAlarms,
                    onClearAlarms = vm::clearAlarms,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }

    private fun requestWifiPermissions() {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) {
            vm.onWifiPermissionResult()
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }
}
