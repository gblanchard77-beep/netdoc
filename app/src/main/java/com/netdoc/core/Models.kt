package com.netdoc.core

/** One access point heard in a Wi-Fi scan. */
data class Ap(val ssid: String, val bssid: String, val rssi: Int, val freqMhz: Int)

/** The connection this phone is on right now. */
data class Link(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val freqMhz: Int,
    val linkMbps: Int,
)

/** Round-trip timing results. avg/jitter are null if nothing answered. */
data class Latency(
    val avgMs: Double?,
    val jitterMs: Double?,
    val lossPct: Double,
    val sent: Int,
)

data class DnsTime(val label: String, val ms: Double?, val isPublic: Boolean)

data class Snapshot(
    val time: Long,
    val link: Link?,
    val aps: List<Ap>,
    val gateway: Latency?,
    val internet: Latency?,
    val dns: List<DnsTime>,
    val downMbps: Double?,
    val upMbps: Double?,
    /** bssid (lowercase) -> name the user gave that node */
    val nodeNames: Map<String, String>,
)

enum class Severity { BAD, WARN, INFO, GOOD }

enum class Culprit { WIFI_SIGNAL, WIFI_INTERFERENCE, ISP, DNS, NONE, NO_DATA }

data class Finding(
    val severity: Severity,
    val title: String,
    val detail: String,
    val fix: String,
)

data class Verdict(
    val headline: String,
    val culprit: Culprit,
    val findings: List<Finding>,
)
