package com.netdoc.app

import android.content.Context
import com.netdoc.core.Ap
import com.netdoc.core.RoomReading
import org.json.JSONArray
import org.json.JSONObject

/** Tiny persistence: node names, plan speed, and a short test history. */
class Store(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("netdoc", Context.MODE_PRIVATE)

    fun nodeNames(): Map<String, String> =
        p.all.filterKeys { it.startsWith("node_") }
            .mapKeys { it.key.removePrefix("node_") }
            .mapNotNull { (k, v) -> (v as? String)?.let { k to it } }
            .toMap()

    fun setNodeName(bssid: String, name: String) {
        val e = p.edit()
        if (name.isBlank()) e.remove("node_$bssid") else e.putString("node_$bssid", name.trim())
        e.apply()
    }

    fun disclosureAccepted(): Boolean = p.getBoolean("location_disclosure_ok", false)

    fun setDisclosureAccepted() {
        p.edit().putBoolean("location_disclosure_ok", true).apply()
    }

    fun planDown(): Double? = if (p.contains("plan_down")) p.getFloat("plan_down", 0f).toDouble().takeIf { it > 0 } else null

    fun setPlanDown(mbps: Double?) {
        val e = p.edit()
        if (mbps == null || mbps <= 0) e.remove("plan_down") else e.putFloat("plan_down", mbps.toFloat())
        e.apply()
    }

    // ---- room readings, kept per Wi-Fi network name ----

    fun rooms(ssid: String): List<RoomReading> {
        val arr = JSONArray(p.getString("rooms_$ssid", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val h = o.getJSONArray("heard")
            RoomReading(
                room = o.getString("room"),
                time = o.getLong("t"),
                ssid = ssid,
                bssid = o.getString("bssid"),
                rssi = o.getInt("rssi"),
                freqMhz = o.getInt("freq"),
                gwMs = if (o.isNull("gw")) null else o.getDouble("gw"),
                heard = (0 until h.length()).map { i ->
                    val a = h.getJSONObject(i)
                    Ap(ssid, a.getString("b"), a.getInt("r"), a.getInt("f"))
                },
            )
        }
    }

    /** Adds a reading; re-measuring a room with the same name replaces the old one. */
    fun addRoom(r: RoomReading) {
        val kept = rooms(r.ssid).filter { !it.room.equals(r.room, ignoreCase = true) } + r
        val arr = JSONArray()
        for (x in kept) {
            val heard = JSONArray()
            for (a in x.heard) heard.put(JSONObject().put("b", a.bssid).put("r", a.rssi).put("f", a.freqMhz))
            arr.put(
                JSONObject()
                    .put("room", x.room).put("t", x.time).put("bssid", x.bssid)
                    .put("rssi", x.rssi).put("freq", x.freqMhz)
                    .put("gw", x.gwMs ?: JSONObject.NULL)
                    .put("heard", heard),
            )
        }
        p.edit().putString("rooms_${r.ssid}", arr.toString()).apply()
    }

    fun clearRooms(ssid: String) {
        p.edit().remove("rooms_$ssid").apply()
    }

    data class Entry(
        val time: Long,
        val ssid: String,
        val node: String,
        val rssi: Int?,
        val down: Double?,
        val up: Double?,
        val gwMs: Double?,
        val netMs: Double?,
        val headline: String,
    )

    fun addHistory(e: Entry) {
        val arr = JSONArray(p.getString("history", "[]"))
        val o = JSONObject()
            .put("t", e.time).put("ssid", e.ssid).put("node", e.node)
            .put("rssi", e.rssi ?: JSONObject.NULL)
            .put("down", e.down ?: JSONObject.NULL).put("up", e.up ?: JSONObject.NULL)
            .put("gw", e.gwMs ?: JSONObject.NULL).put("net", e.netMs ?: JSONObject.NULL)
            .put("h", e.headline)
        val keep = JSONArray()
        val start = maxOf(0, arr.length() - 99)
        for (i in start until arr.length()) keep.put(arr.get(i))
        keep.put(o)
        p.edit().putString("history", keep.toString()).apply()
    }

    fun history(): List<Entry> {
        val arr = JSONArray(p.getString("history", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            fun d(k: String): Double? = if (o.isNull(k)) null else o.getDouble(k)
            Entry(
                o.getLong("t"), o.getString("ssid"), o.getString("node"),
                if (o.isNull("rssi")) null else o.getInt("rssi"),
                d("down"), d("up"), d("gw"), d("net"), o.getString("h"),
            )
        }.reversed()
    }
}
