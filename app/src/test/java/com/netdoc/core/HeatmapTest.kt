package com.netdoc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatmapTest {
    private val names = mapOf("aa:01" to "Kitchen", "aa:02" to "Patio")

    private fun room(name: String, bssid: String, rssi: Int, heard: List<Ap>, gw: Double? = 5.0) =
        RoomReading(name, 0L, "Home", bssid, rssi, 5180, gw, heard)

    @Test fun gradeThresholds() {
        assertEquals(Grade.GREAT, Heatmap.grade(-55))
        assertEquals(Grade.GOOD, Heatmap.grade(-65))
        assertEquals(Grade.FAIR, Heatmap.grade(-72))
        assertEquals(Grade.POOR, Heatmap.grade(-80))
    }

    @Test fun stuckOnWrongNodeIsCalledOut() {
        val heard = listOf(Ap("Home", "aa:01", -80, 5180), Ap("Home", "aa:02", -62, 5180))
        val a = Heatmap.advice(listOf(room("Bedroom", "aa:01", -80, heard)), names)
        assertTrue(a.single().contains("stuck on Kitchen"))
        assertTrue(a.single().contains("Patio"))
    }

    @Test fun deadZoneWithNoBetterNode() {
        val heard = listOf(Ap("Home", "aa:01", -82, 5180), Ap("Home", "aa:02", -85, 5180))
        val a = Heatmap.advice(listOf(room("Garage", "aa:01", -82, heard)), names)
        assertTrue(a.single().contains("dead zone"))
        assertTrue(a.single().contains("No node reaches"))
    }

    @Test fun allGoodSaysSolid() {
        val heard = listOf(Ap("Home", "aa:01", -50, 5180))
        val a = Heatmap.advice(listOf(room("Office", "aa:01", -50, heard), room("Kitchen", "aa:01", -58, heard)), names)
        assertEquals(listOf("Coverage looks solid in every room you checked."), a)
    }

    @Test fun slowRouterLinkFlaggedDespiteGoodSignal() {
        val heard = listOf(Ap("Home", "aa:01", -55, 5180))
        val a = Heatmap.advice(listOf(room("Den", "aa:01", -55, heard, gw = 60.0)), names)
        assertTrue(a.single().contains("slow here"))
    }

    @Test fun textListsRoomsAndNodeNames() {
        val heard = listOf(Ap("Home", "aa:01", -50, 5180))
        val t = Heatmap.text(listOf(room("Office", "aa:01", -50, heard)), names)
        assertTrue(t.contains("Office: -50 dBm (Great) on Kitchen"))
    }
}
