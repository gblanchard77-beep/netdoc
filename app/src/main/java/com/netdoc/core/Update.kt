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
     * `versionCode=N`. Prefers an asset named NetDoc.apk (the name already-installed v0.7 builds
     * also end up downloading, because CI uploads that file first); otherwise the first asset
     * ending in .apk. Returns null if either the version or an APK is missing.
     */
    fun parse(json: String): ReleaseInfo? {
        val o = JSONObject(json)
        val code = Regex("versionCode=(\\d+)").find(o.optString("body", ""))?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        val assets = o.optJSONArray("assets") ?: return null
        // Prefer the historical asset name so a second, newly named APK can be published
        // alongside it. Already-installed builds of v0.7 still take the first .apk; CI
        // must keep uploading NetDoc.apk first for those.
        var fallback: org.json.JSONObject? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name")
            if (!name.endsWith(".apk")) continue
            if (name == "NetDoc.apk") return info(a, code, o.optString("name", ""))
            if (fallback == null) fallback = a
        }
        return fallback?.let { info(it, code, o.optString("name", "")) }
    }

    private fun info(a: JSONObject, code: Int, title: String): ReleaseInfo {
        val digest = a.optString("digest", "")
        val sha = if (digest.startsWith("sha256:")) digest.removePrefix("sha256:") else null
        return ReleaseInfo(code, a.getString("browser_download_url"), sha, title)
    }

    fun isNewer(remote: Int, installed: Int): Boolean = remote > installed
}
