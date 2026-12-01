package com.netdoc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnoseTest {

    private val good = Latency(avgMs = 4.0, jitterMs = 1.0, lossPct = 0.0, sent = 12)
    private val goodNet = Latency(avgMs = 25.0, jitterMs = 3.0, lossPct = 0.0, sent = 12)

    private fun snap(
        rssi: Int = -50,
        freq: Int = 5180,
        aps: List<Ap> = emptyList(),
        gw: Latency? = good,
        net: Latency? = goodNet,
        dns: List<DnsTime> = listOf(DnsTime("Router", 12.0, false), DnsTime("1.1.1.1", 15.0, true)),
        down: Double? = 300.0,
        up: Double? = 30.0,
    ) = Snapshot(
        time = 0L,
        link = Link("Home", "aa:bb:cc:dd:ee:01", rssi, freq, 866),
        aps = aps,
        gateway = gw,
        internet = net,
        dns = dns,
        downMbps = down,
        upMbps = up,
        nodeNames = mapOf("aa:bb:cc:dd:ee:01" to "Kitchen"),
    )

    @Test fun channelMath() {
        assertEquals(1, Channels.channel(2412))
        assertEquals(6, Channels.channel(2437))
        assertEquals(11, Channels.channel(2462))
        assertEquals(14, Channels.channel(2484))
        assertEquals(36, Channels.channel(5180))
        assertEquals(149, Channels.channel(5745))
        assertEquals(1, Channels.channel(5955))
        assertEquals("2.4 GHz", Channels.band(2437))
        assertEquals("5 GHz", Channels.band(5180))
        assertEquals("6 GHz", Channels.band(5955))
    }

    @Test fun healthyNetwork() {
        val v = Diagnose.run(snap(), planDown = 300.0)
        assertEquals(Culprit.NONE, v.culprit)
        assertTrue(v.headline.contains("healthy"))
    }

    @Test fun weakSignalBlamesWifi() {
        val bad = Latency(60.0, 30.0, 4.0, 12)
        val v = Diagnose.run(snap(rssi = -80, gw = bad, down = 12.0), planDown = 300.0)
        assertEquals(Culprit.WIFI_SIGNAL, v.culprit)
        assertEquals(Severity.BAD, v.findings.first().severity)
    }

    @Test fun cleanWifiButInternetLossBlamesIsp() {
        val lossy = Latency(40.0, 20.0, 8.0, 12)
        val v = Diagnose.run(snap(net = lossy), planDown = 300.0)
        assertEquals(Culprit.ISP, v.culprit)
    }

    @Test fun lowSpeedWithCleanWifiBlamesIsp() {
        val v = Diagnose.run(snap(down = 40.0), planDown = 300.0)
        assertEquals(Culprit.ISP, v.culprit)
    }

    @Test fun slowDnsDetected() {
        val dns = listOf(DnsTime("Router", 250.0, false), DnsTime("1.1.1.1", 15.0, true))
        val v = Diagnose.run(snap(dns = dns), planDown = null)
        assertEquals(Culprit.DNS, v.culprit)
    }

    @Test fun crowdedChannelFlaggedAndBlamedWhenLinkBad() {
        val neighbors = (1..5).map { Ap("Neighbor$it", "00:00:00:00:00:0$it", -55, 2437) }
        val badGw = Latency(55.0, 30.0, 3.0, 12)
        val v = Diagnose.run(snap(rssi = -55, freq = 2437, aps = neighbors, gw = badGw, down = 10.0), planDown = 300.0)
        assertEquals(Culprit.WIFI_INTERFERENCE, v.culprit)
        assertTrue(v.findings.any { it.title.startsWith("Crowded airwaves") })
    }

    @Test fun strongerNodeSuggested() {
        val aps = listOf(
            Ap("Home", "aa:bb:cc:dd:ee:01", -72, 5180),
            Ap("Home", "aa:bb:cc:dd:ee:02", -55, 5180),
        )
        val v = Diagnose.run(snap(rssi = -72, aps = aps), planDown = null)
        assertTrue(v.findings.any { it.title == "Stronger node available" })
    }

    @Test fun twoPointFourWhileFiveAvailable() {
        val aps = listOf(Ap("Home", "aa:bb:cc:dd:ee:03", -60, 5180))
        val v = Diagnose.run(snap(rssi = -55, freq = 2437, aps = aps), planDown = null)
        assertTrue(v.findings.any { it.title.startsWith("Connected on 2.4 GHz") })
    }

    @Test fun noDataVerdict() {
        val v = Diagnose.run(snap(gw = null, net = null, down = null, up = null, dns = emptyList()), planDown = null)
        assertEquals(Culprit.NO_DATA, v.culprit)
    }

    @Test fun bestChannelPicksQuietOne() {
        val others = listOf(Ap("a", "1", -50, 2412), Ap("b", "2", -50, 2437))
        assertEquals(11, Channels.bestChannel24(others))
    }

    @Test fun reportMentionsNodeName() {
        val s = snap()
        val v = Diagnose.run(s, 300.0)
        val text = Report.build(s, v, 300.0)
        assertTrue(text.contains("Kitchen"))
        assertTrue(text.contains("NETWORK TEST REPORT"))
    }
}
