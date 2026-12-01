package com.netdoc.core

import kotlin.math.roundToInt

object Diagnose {

    fun run(s: Snapshot, planDown: Double?): Verdict {
        val out = mutableListOf<Finding>()
        val link = s.link
        fun nm(bssid: String) = s.nodeNames[bssid] ?: ("node …" + bssid.takeLast(5))

        var weakSignal = false
        var fairSignal = false
        var congestionHigh = false

        // ---- Wi-Fi link: signal, node choice, band, channel crowding --------------------
        if (link == null) {
            out += Finding(
                Severity.INFO,
                "Can't read your Wi-Fi connection",
                "Either this phone isn't on Wi-Fi, or Android is hiding Wi-Fi details from NetDoc.",
                "Turn on Location, allow location access for NetDoc, connect to Wi-Fi, and run again.",
            )
        } else {
            val band = Channels.band(link.freqMhz)
            val ch = Channels.channel(link.freqMhz)
            val r = link.rssi
            when {
                r < -75 -> {
                    weakSignal = true
                    out += Finding(
                        Severity.BAD,
                        "Weak signal to ${nm(link.bssid)}",
                        "$r dBm on $band. Below about -75 dBm, speeds collapse and connections stall.",
                        "Move closer to a node, or move the nearest node closer to where this device is used.",
                    )
                }
                r < -67 -> {
                    fairSignal = true
                    out += Finding(
                        Severity.WARN,
                        "Fair signal to ${nm(link.bssid)}",
                        "$r dBm on $band. Usable, but video calls and big downloads may struggle.",
                        "A node a little closer, or a clearer path to it, would help.",
                    )
                }
                else -> out += Finding(
                    Severity.GOOD,
                    "Strong signal to ${nm(link.bssid)}",
                    "$r dBm on $band.",
                    "",
                )
            }

            val mine = s.aps.filter { it.ssid == link.ssid }
            val better = mine.filter { it.bssid != link.bssid }.maxByOrNull { it.rssi }
            if (better != null && better.rssi >= r + 8) {
                out += Finding(
                    Severity.WARN,
                    "Stronger node available",
                    "You're on ${nm(link.bssid)} ($r dBm) but ${nm(better.bssid)} is stronger (${better.rssi} dBm). " +
                        "Phones often cling to the first node they joined.",
                    "Turn Wi-Fi off and on to make the phone pick again, or walk closer to the stronger node.",
                )
            }

            if (band == Channels.B24) {
                val faster = mine.filter { Channels.band(it.freqMhz) != Channels.B24 && it.rssi >= -72 }
                if (faster.isNotEmpty()) {
                    out += Finding(
                        Severity.WARN,
                        "Connected on 2.4 GHz while 5 GHz is available",
                        "2.4 GHz is slower and far more crowded. A 5 GHz signal from this network is audible here.",
                        "Toggle Wi-Fi off/on near the node, or give the 5 GHz band its own network name if your router allows it.",
                    )
                }
            }

            val others = s.aps.filter { it.ssid != link.ssid }
            val score = Channels.congestionAt(band, ch, others)
            val level = Channels.level(score)
            val count = Channels.neighborCount(band, ch, others)
            if (level == "high") {
                congestionHigh = true
                val extra = if (band == Channels.B24) {
                    val best = Channels.bestChannel24(others)
                    if (best != ch) " Channel $best is the quietest of 1/6/11 right now." else ""
                } else ""
                out += Finding(
                    Severity.WARN,
                    "Crowded airwaves on channel $ch ($band)",
                    "$count nearby networks overlap your channel at usable strength.$extra",
                    if (band == Channels.B24) "Use 5 GHz where you can. If your router lets you pick a channel, choose the quiet one; auto-channel systems (like eero) may need a restart to re-pick."
                    else "If your router lets you pick a channel, choose a quieter one; auto-channel systems (like eero) may need a restart to re-pick.",
                )
            } else if (level == "moderate") {
                out += Finding(
                    Severity.INFO,
                    "Some neighbors on channel $ch ($band)",
                    "$count nearby networks overlap your channel. Not a problem on its own.",
                    "",
                )
            }
        }

        // ---- Latency: phone -> router, then router -> internet --------------------------
        val gw = s.gateway
        val net = s.internet
        val gwAvg = gw?.avgMs
        val gwBad = gw != null && (gw.lossPct >= 2.0 || (gwAvg != null && gwAvg > 30.0))
        val gwOk = gw != null && !gwBad && gwAvg != null

        if (gw != null) {
            if (gwBad) {
                out += Finding(
                    Severity.BAD,
                    "Wi-Fi link to your router is unhealthy",
                    "Router round-trip ${fmt(gwAvg)} ms, ${fmt(gw.lossPct)}% lost. A healthy Wi-Fi link is under 10 ms with no loss.",
                    "This is between your phone and the router, not your internet provider. See signal and airwave notes above.",
                )
            } else if (gwAvg != null && (gw.jitterMs ?: 0.0) > 25.0) {
                out += Finding(
                    Severity.WARN,
                    "Wi-Fi link is jittery",
                    "Router round-trip varies by about ${fmt(gw.jitterMs)} ms.",
                    "Usually interference or a weak node. Re-test closer to a node.",
                )
            } else if (gwAvg != null) {
                out += Finding(Severity.GOOD, "Wi-Fi link to router is clean", "${fmt(gwAvg)} ms, ${fmt(gw.lossPct)}% lost.", "")
            }
        }

        var netBad = false
        if (net != null) {
            val netAvg = net.avgMs
            when {
                net.lossPct >= 100.0 -> {
                    if (gwOk || gw == null) {
                        netBad = true
                        out += Finding(
                            Severity.BAD,
                            "No internet beyond the router",
                            "Nothing answered from the internet.",
                            "Restart the modem and router. If it persists, call your provider and read them the report.",
                        )
                    }
                }
                net.lossPct >= 2.0 -> {
                    netBad = gwOk
                    out += Finding(
                        Severity.BAD,
                        "Packet loss on the internet side",
                        "${fmt(net.lossPct)}% of test packets to the internet were lost" +
                            if (gwOk) " while the Wi-Fi link was clean." else ".",
                        if (gwOk) "That points at your provider or modem. Send them the report." else "Fix the Wi-Fi link first, then re-test.",
                    )
                }
                netAvg != null && gwAvg != null && netAvg - gwAvg > 100.0 -> {
                    netBad = gwOk
                    out += Finding(
                        Severity.WARN,
                        "Slow path to the internet",
                        "The internet side adds about ${fmt(netAvg - gwAvg)} ms beyond your router.",
                        "Typical when the provider's network is congested. Test at a different time of day.",
                    )
                }
                netAvg != null -> out += Finding(Severity.GOOD, "Internet response is normal", "${fmt(netAvg)} ms, ${fmt(net.lossPct)}% lost.", "")
            }

            val jitter = net.jitterMs
            if (net.lossPct < 100.0 && ((jitter != null && jitter > 30.0) || net.lossPct >= 2.0)) {
                out += Finding(
                    Severity.WARN,
                    "Video calls will stutter",
                    "Jitter ${fmt(jitter)} ms and ${fmt(net.lossPct)}% loss are too unsteady for calls.",
                    "",
                )
            }
        }

        // ---- DNS --------------------------------------------------------------------------
        var dnsBad = false
        val sys = s.dns.filter { !it.isPublic }
        val sysBest = sys.mapNotNull { it.ms }.minOrNull()
        val pubBest = s.dns.filter { it.isPublic }.mapNotNull { it.ms }.minOrNull()
        if (sys.isNotEmpty() && sysBest == null && pubBest != null) {
            dnsBad = true
            out += Finding(
                Severity.BAD,
                "Your network's DNS isn't answering",
                "Public DNS responded in ${fmt(pubBest)} ms, but the DNS your network hands out did not respond.",
                "Set Private DNS on the phone to one.one.one.one, and change the DNS on the router.",
            )
        } else if (sysBest != null && pubBest != null && sysBest > 100.0 && pubBest < sysBest * 0.5) {
            dnsBad = true
            out += Finding(
                Severity.WARN,
                "Slow DNS lookups",
                "Your network's DNS takes ${fmt(sysBest)} ms; public DNS answers in ${fmt(pubBest)} ms. Slow DNS makes every page feel slow even when speed is fine.",
                "Change DNS on the router to 1.1.1.1 / 8.8.8.8, or set Private DNS on the phone to one.one.one.one.",
            )
        } else if (sysBest != null) {
            out += Finding(Severity.GOOD, "DNS is fast", "${fmt(sysBest)} ms.", "")
        }

        // ---- Speed vs plan ------------------------------------------------------------------
        val down = s.downMbps
        val up = s.upMbps
        var speedLow = false
        if (down != null) {
            val upTxt = if (up != null) ", upload ${fmt(up)} Mbps" else ""
            if (planDown != null && planDown > 0) {
                val pct = (down / planDown * 100).roundToInt()
                if (down < planDown * 0.7) {
                    speedLow = true
                    out += Finding(
                        Severity.WARN,
                        "Speed is below your plan",
                        "Download ${fmt(down)} Mbps is $pct% of the $planDown Mbps you pay for$upTxt.",
                        "Phones can't always hit plan speed over Wi-Fi. Re-test standing next to the router; if it's still low, it's the provider.",
                    )
                } else {
                    out += Finding(Severity.GOOD, "Speed matches your plan", "Download ${fmt(down)} Mbps ($pct% of plan)$upTxt.", "")
                }
            } else {
                out += Finding(
                    Severity.INFO,
                    "Download ${fmt(down)} Mbps$upTxt",
                    "Enter your plan speed in Settings to see whether you're getting what you pay for.",
                    "",
                )
            }
        }

        // ---- Verdict: who's to blame ----------------------------------------------------------
        val noData = gw == null && net == null && down == null
        val wifiProblem = gwBad || (speedLow && !gwOk && !netBad) || (speedLow && (weakSignal))
        val culprit = when {
            noData -> Culprit.NO_DATA
            wifiProblem && (weakSignal || fairSignal && !congestionHigh) -> Culprit.WIFI_SIGNAL
            wifiProblem -> Culprit.WIFI_INTERFERENCE
            netBad || (speedLow && gwOk) -> Culprit.ISP
            dnsBad -> Culprit.DNS
            else -> Culprit.NONE
        }
        val headline = when (culprit) {
            Culprit.WIFI_SIGNAL -> "Your Wi-Fi signal is the problem, not your internet."
            Culprit.WIFI_INTERFERENCE -> "Your Wi-Fi link is the problem (interference or router load), not your internet provider."
            Culprit.ISP -> "Your Wi-Fi is fine. The slowdown is coming from your internet provider."
            Culprit.DNS -> "Your internet is fine, but slow DNS lookups make it feel slow."
            Culprit.NO_DATA -> "No measurements could run. Check you're connected, then try again."
            Culprit.NONE ->
                if (out.any { it.severity == Severity.BAD || it.severity == Severity.WARN })
                    "No single cause found, but there are things worth fixing below."
                else "Everything looks healthy right now."
        }

        val sorted = out.sortedBy { it.severity.ordinal }
        return Verdict(headline, culprit, sorted)
    }

    private fun fmt(v: Double?): String = if (v == null) "?" else if (v >= 100) v.roundToInt().toString() else "%.1f".format(v)
}
