package com.netdoc.core

/** One spot check: the phone stood in [room] and recorded what it heard. */
data class RoomReading(
    val room: String,
    val time: Long,
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val freqMhz: Int,
    val gwMs: Double?,
    /** Every node of the same network that was audible in this room. */
    val heard: List<Ap>,
)

enum class Grade { GREAT, GOOD, FAIR, POOR }

object Heatmap {

    fun grade(rssi: Int): Grade = when {
        rssi >= -60 -> Grade.GREAT
        rssi >= -67 -> Grade.GOOD
        rssi >= -75 -> Grade.FAIR
        else -> Grade.POOR
    }

    fun label(g: Grade): String = when (g) {
        Grade.GREAT -> "Great"
        Grade.GOOD -> "Good"
        Grade.FAIR -> "Fair"
        Grade.POOR -> "Dead zone"
    }

    /** Plain-language advice for placement, one line per problem room. */
    fun advice(rooms: List<RoomReading>, names: Map<String, String>): List<String> {
        fun nm(b: String) = names[b] ?: ("node …" + b.takeLast(5))
        val out = mutableListOf<String>()
        for (r in rooms) {
            val others = r.heard.filter { it.bssid != r.bssid }
            val stronger = others.maxByOrNull { it.rssi }
            when (grade(r.rssi)) {
                Grade.POOR -> {
                    if (stronger != null && stronger.rssi >= r.rssi + 8) {
                        out += "${r.room}: your phone is stuck on ${nm(r.bssid)} (${r.rssi} dBm) but ${nm(stronger.bssid)} is stronger here (${stronger.rssi} dBm). Turn Wi-Fi off and on in this room to re-pick."
                    } else {
                        val best = r.heard.maxByOrNull { it.rssi }
                        val near = if (best != null) " The strongest node here is ${nm(best.bssid)} at ${best.rssi} dBm." else ""
                        out += "${r.room}: dead zone (${r.rssi} dBm). No node reaches it well, so move a node toward this room or add one nearby.$near"
                    }
                }
                Grade.FAIR ->
                    out += "${r.room}: fair (${r.rssi} dBm). Fine for browsing, risky for video calls."
                else -> {}
            }
            val gw = r.gwMs
            if (gw != null && gw > 30.0 && grade(r.rssi) != Grade.POOR) {
                out += "${r.room}: the link to the router is slow here (${"%.0f".format(gw)} ms) even though signal looks okay. That usually means interference or a weak link between nodes."
            }
        }
        if (rooms.isNotEmpty() && rooms.all { grade(it.rssi) == Grade.GREAT || grade(it.rssi) == Grade.GOOD } && out.isEmpty()) {
            out += "Coverage looks solid in every room you checked."
        }
        return out
    }

    fun text(rooms: List<RoomReading>, names: Map<String, String>): String {
        if (rooms.isEmpty()) return ""
        val sb = StringBuilder()
        sb.appendLine("ROOM-BY-ROOM SIGNAL")
        for (r in rooms) {
            val node = names[r.bssid] ?: r.bssid
            sb.appendLine("${r.room}: ${r.rssi} dBm (${label(grade(r.rssi))}) on $node")
        }
        for (a in advice(rooms, names)) sb.appendLine("- $a")
        return sb.toString()
    }
}
