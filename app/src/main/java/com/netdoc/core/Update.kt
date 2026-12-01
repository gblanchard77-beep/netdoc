package com.netdoc.core

import org.json.JSONObject

data class ReleaseInfo(
    val versionCode: Int,
    val url: String,
    /** Hex SHA-256 of the APK as GitHub reports it, if available. */
    val sha256: String?,
    val title: String,
)

object Update {

    /**
     * Reads GitHub's "release by tag" JSON. The build number is carried in the release notes as
     * `versionCode=N`; the APK is the first asset ending in .apk. Returns null if either is missing.
     */
    fun parse(json: String): ReleaseInfo? {
        val o = JSONObject(json)
        val code = Regex("versionCode=(\\d+)").find(o.optString("body", ""))?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (!a.optString("name").endsWith(".apk")) continue
            val digest = a.optString("digest", "")
            val sha = if (digest.startsWith("sha256:")) digest.removePrefix("sha256:") else null
            return ReleaseInfo(code, a.getString("browser_download_url"), sha, o.optString("name", ""))
        }
        return null
    }

    fun isNewer(remote: Int, installed: Int): Boolean = remote > installed
}
