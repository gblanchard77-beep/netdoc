package com.netdoc.core

import kotlin.math.abs
import kotlin.math.max

object Channels {
    const val B24 = "2.4 GHz"
    const val B5 = "5 GHz"
    const val B6 = "6 GHz"

    fun band(freq: Int): String = when {
        freq in 2400..2500 -> B24
        freq in 4900..5900 -> B5
        freq >= 5925 -> B6
        else -> "?"
    }

    fun channel(freq: Int): Int = when {
        freq == 2484 -> 14
        freq in 2400..2500 -> (freq - 2407) / 5
        freq in 4900..5900 -> (freq - 5000) / 5
        freq >= 5925 -> (freq - 5950) / 5
        else -> 0
    }

    /** How much airtime a neighbor at this signal strength is likely to eat. */
    fun weight(rssi: Int): Double = when {
        rssi >= -60 -> 3.0
        rssi >= -70 -> 2.0
        rssi >= -80 -> 1.0
        else -> 0.0
    }

    /** 2.4 GHz channels overlap with neighbors up to 4 channels away; 5/6 GHz only on the same channel. */
    private fun overlap(band: String, a: Int, b: Int): Double {
        val d = abs(a - b)
        return if (band == B24) max(0.0, 1.0 - d / 5.0) else if (d == 0) 1.0 else 0.0
    }

    fun congestionAt(band: String, ch: Int, others: List<Ap>): Double {
        var s = 0.0
        for (o in others) {
            if (band(o.freqMhz) != band) continue
            s += weight(o.rssi) * overlap(band, ch, channel(o.freqMhz))
        }
        return s
    }

    fun level(score: Double): String = when {
        score < 3.0 -> "low"
        score < 8.0 -> "moderate"
        else -> "high"
    }

    /** Number of audible (>= -80 dBm) neighbors that overlap a channel. */
    fun neighborCount(band: String, ch: Int, others: List<Ap>): Int =
        others.count {
            band(it.freqMhz) == band && it.rssi >= -80 && overlap(band, ch, channel(it.freqMhz)) > 0.0
        }

    /** Least crowded of the three non-overlapping 2.4 GHz channels. */
    fun bestChannel24(others: List<Ap>): Int =
        listOf(1, 6, 11).minByOrNull { congestionAt(B24, it, others) } ?: 1
}
