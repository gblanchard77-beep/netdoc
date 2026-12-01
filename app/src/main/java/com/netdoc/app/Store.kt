package com.netdoc.app

import android.content.Context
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

    fun planDown(): Double? = if (p.contains("plan_down")) p.getFloat("plan_down", 0f).toDouble().takeIf { it > 0 } else null

    fun setPlanDown(mbps: Double?) {
        val e = p.edit()
        if (mbps == null || mbps <= 0) e.remove("plan_down") else e.putFloat("plan_down", mbps.toFloat())
        e.apply()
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
