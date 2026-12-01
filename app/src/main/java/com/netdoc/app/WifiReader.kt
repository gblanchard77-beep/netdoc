package com.netdoc.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import com.netdoc.core.Ap
import com.netdoc.core.Link
import java.net.Inet4Address
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Everything that needs Android's Wi-Fi and connectivity services. */
@Suppress("DEPRECATION")
class WifiReader(context: Context) {
    private val ctx = context.applicationContext
    private val wm = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    /** The Wi-Fi connection right now, or null if not on Wi-Fi or Android is hiding details. */
    fun link(): Link? {
        val info = wm.connectionInfo ?: return null
        val bssid = info.bssid ?: return null
        if (info.networkId == -1 || bssid == "02:00:00:00:00:00") return null
        val ssid = (info.ssid ?: "?").trim('"')
        if (ssid == "<unknown ssid>") return null
        return Link(ssid, bssid.lowercase(), info.rssi, info.frequency, info.linkSpeed)
    }

    private fun cached(): List<Ap> = try {
        wm.scanResults.map {
            Ap(
                ssid = if (it.SSID.isNullOrEmpty()) "(hidden)" else it.SSID,
                bssid = it.BSSID.lowercase(),
                rssi = it.level,
                freqMhz = it.frequency,
            )
        }
    } catch (e: SecurityException) {
        emptyList()
    }

    /** Ask Android for a fresh scan and wait for it. Android limits apps to a few scans per couple of minutes;
     *  if throttled, this returns the most recent results instead. */
    fun scan(): List<Ap> {
        val latch = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                latch.countDown()
            }
        }
        ctx.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        try {
            val started = try { wm.startScan() } catch (e: SecurityException) { false }
            if (started) latch.await(8, TimeUnit.SECONDS)
        } finally {
            try { ctx.unregisterReceiver(receiver) } catch (_: Exception) {}
        }
        return cached()
    }

    /** Default gateway and the DNS servers this network handed out (IPv4 only). */
    fun gatewayAndDns(): Pair<String?, List<String>> {
        val net = cm.activeNetwork ?: return null to emptyList()
        val lp = cm.getLinkProperties(net) ?: return null to emptyList()
        val gw = lp.routes
            .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
        val dns = lp.dnsServers.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        return gw to dns
    }
}
