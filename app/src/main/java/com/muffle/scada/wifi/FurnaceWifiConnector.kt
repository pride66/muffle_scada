package com.muffle.scada.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class WifiPhase {
    IDLE,
    SEARCHING,
    CONNECTING,
    CONNECTED,
    NO_WIFI,
}

/**
 * SoftAP контроллера держится через WifiNetworkSpecifier + NetworkCallback.
 * На Android 10+ unregisterNetworkCallback() ОБРЫВАЕТ Wi‑Fi — поэтому живой callback
 * нельзя снимать «на всякий случай» при реконнекте/аварии/сбое опроса.
 */
class FurnaceWifiConnector(context: Context) {
    private val app = context.applicationContext
    private val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var callback: ConnectivityManager.NetworkCallback? = null
    private var boundNetwork: Network? = null
    private var holdingSpecifier = false

    fun isWifiEnabled(): Boolean = wifi.isWifiEnabled

    fun currentSsid(): String? {
        val info = wifi.connectionInfo ?: return null
        var ssid = info.ssid ?: return null
        if (ssid == WifiManager.UNKNOWN_SSID || ssid == "<unknown ssid>") return null
        if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length >= 2) {
            ssid = ssid.substring(1, ssid.length - 1)
        }
        return ssid
    }

    fun isOnFurnaceAp(): Boolean {
        val ssid = currentSsid() ?: return false
        return ssid.equals(TARGET_SSID, ignoreCase = true)
    }

    /** Есть ли в эфире SSID печи (нужны разрешения на сканирование). */
    fun isFurnaceApVisible(): Boolean {
        return try {
            wifi.scanResults.any { it.SSID.equals(TARGET_SSID, ignoreCase = true) }
        } catch (_: SecurityException) {
            false
        }
    }

    fun triggerScan(): Boolean {
        return try {
            @Suppress("DEPRECATION")
            wifi.startScan()
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun ensureWifiOn(): Boolean {
        if (wifi.isWifiEnabled) return true
        return try {
            @Suppress("DEPRECATION")
            wifi.setWifiEnabled(true)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Живая линка к SoftAP: SSID, наш bind, callback specifier, или IP 192.168.4.x.
     * SSID на Android часто «unknown» — на него одного нельзя опираться.
     */
    fun hasFurnaceLink(): Boolean {
        if (isOnFurnaceAp()) return true
        if (holdingSpecifier && boundNetwork != null && isNetworkAlive(boundNetwork)) return true
        if (findFurnaceNetwork() != null) return true
        return false
    }

    /** Поддержать bind к SoftAP, не трогая requestNetwork/callback. */
    fun keepAlive(): Boolean {
        val n = findFurnaceNetwork() ?: boundNetwork?.takeIf { isNetworkAlive(it) }
        if (n != null) {
            runCatching {
                cm.bindProcessToNetwork(n)
                boundNetwork = n
            }
            return true
        }
        if (isOnFurnaceAp()) {
            bindCurrentWifiIfPossible()
            return boundNetwork != null || isOnFurnaceAp()
        }
        return false
    }

    /** @deprecated используйте keepAlive(); оставлено для совместимости вызовов */
    fun rebindIfOnFurnaceAp(): Boolean = keepAlive() && hasFurnaceLink()

    suspend fun connect(timeoutMs: Long = 25_000L): Result<Unit> {
        // Уже есть живая SoftAP — только bind. НЕ unregister (иначе Android рвёт Wi‑Fi).
        if (hasFurnaceLink()) {
            keepAlive()
            return Result.success(Unit)
        }

        ensureWifiOn()
        triggerScan()

        return suspendCancellableCoroutine { cont ->
            // Снимаем старый callback ТОЛЬКО если линка уже нет — иначе SoftAP умрёт
            if (!hasFurnaceLink()) {
                releaseRequest(unbind = true)
            } else {
                keepAlive()
                if (cont.isActive) cont.resume(Result.success(Unit))
                return@suspendCancellableCoroutine
            }

            val specifier = WifiNetworkSpecifier.Builder()
                .setSsid(TARGET_SSID)
                .build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build()

            var finished = false
            fun finish(result: Result<Unit>) {
                if (finished) return
                finished = true
                if (cont.isActive) cont.resume(result)
            }

            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    boundNetwork = network
                    holdingSpecifier = true
                    cm.bindProcessToNetwork(network)
                    finish(Result.success(Unit))
                }

                override fun onUnavailable() {
                    holdingSpecifier = false
                    finish(Result.failure(IllegalStateException("Сеть $TARGET_SSID недоступна")))
                }

                override fun onLost(network: Network) {
                    if (boundNetwork == network) {
                        // Не снимаем callback здесь — система сама сообщила о потере;
                        // unregister сделаем только при следующем connect(), когда линки нет.
                        runCatching { cm.bindProcessToNetwork(null) }
                        boundNetwork = null
                        holdingSpecifier = false
                    }
                }
            }
            callback = cb
            holdingSpecifier = true

            try {
                cm.requestNetwork(request, cb, timeoutMs.toInt().coerceAtLeast(5_000))
            } catch (e: Exception) {
                holdingSpecifier = false
                callback = null
                finish(Result.failure(e))
                return@suspendCancellableCoroutine
            }

            cont.invokeOnCancellation {
                // Отмена ожидания ДО успеха — можно снять; после успеха callback держим вечно
                if (!finished) {
                    runCatching { cm.unregisterNetworkCallback(cb) }
                    if (callback === cb) callback = null
                    holdingSpecifier = false
                }
            }
        }
    }

    private fun findFurnaceNetwork(): Network? {
        boundNetwork?.let { n ->
            if (isNetworkAlive(n) && isFurnaceNetwork(n)) return n
        }
        @Suppress("DEPRECATION")
        val networks = cm.allNetworks
        for (n in networks) {
            if (isFurnaceNetwork(n)) return n
        }
        return null
    }

    private fun isFurnaceNetwork(network: Network): Boolean {
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return false
        val lp = cm.getLinkProperties(network) ?: return holdingSpecifier && network == boundNetwork
        return looksLikeFurnaceSubnet(lp)
    }

    private fun looksLikeFurnaceSubnet(lp: LinkProperties): Boolean {
        val hasAddr = lp.linkAddresses.any { la ->
            val host = la.address?.hostAddress ?: return@any false
            host.startsWith("192.168.4.")
        }
        if (hasAddr) return true
        return lp.routes.any { route ->
            val gw = route.gateway?.hostAddress ?: return@any false
            gw.startsWith("192.168.4.")
        }
    }

    private fun isNetworkAlive(network: Network?): Boolean {
        if (network == null) return false
        return cm.getNetworkCapabilities(network) != null
    }

    private fun bindCurrentWifiIfPossible() {
        findFurnaceNetwork()?.let { n ->
            cm.bindProcessToNetwork(n)
            boundNetwork = n
            return
        }
        @Suppress("DEPRECATION")
        val networks = cm.allNetworks
        for (n in networks) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                cm.bindProcessToNetwork(n)
                boundNetwork = n
                return
            }
        }
    }

    fun releaseRequest(unbind: Boolean = true) {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
        holdingSpecifier = false
        if (unbind) {
            runCatching { cm.bindProcessToNetwork(null) }
            boundNetwork = null
        }
    }

    companion object {
        const val TARGET_SSID = "muffle_wifi"
    }
}
