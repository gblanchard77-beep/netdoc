package com.netdoc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {

    private val sample = """
        {
          "name": "NetDoc (latest build)",
          "body": "Debug build for sideloading on Android. versionCode=12",
          "assets": [
            {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt"},
            {"name": "NetDoc.apk", "digest": "sha256:abc123",
             "browser_download_url": "https://github.com/x/y/releases/download/latest/NetDoc.apk"}
          ]
        }
    """.trimIndent()

    @Test fun parsesVersionUrlAndHash() {
        val r = Update.parse(sample)!!
        assertEquals(12, r.versionCode)
        assertEquals("https://github.com/x/y/releases/download/latest/NetDoc.apk", r.url)
        assertEquals("abc123", r.sha256)
    }

    @Test fun missingVersionMeansNoUpdateInfo() {
        assertNull(Update.parse("""{"body": "no number here", "assets": []}"""))
    }

    @Test fun missingApkMeansNoUpdateInfo() {
        assertNull(Update.parse("""{"body": "versionCode=5", "assets": [{"name": "a.zip", "browser_download_url": "u"}]}"""))
    }

    @Test fun missingDigestIsFine() {
        val r = Update.parse("""{"body": "versionCode=3", "assets": [{"name": "NetDoc.apk", "browser_download_url": "u"}]}""")!!
        assertNull(r.sha256)
    }

    @Test fun newerOnlyWhenHigher() {
        assertTrue(Update.isNewer(7, 6))
        assertFalse(Update.isNewer(6, 6))
        assertFalse(Update.isNewer(5, 6))
    }


    @Test fun prefersHistoricalAssetNameWhenASecondApkIsListedFirst() {
        val r = Update.parse(
            """{"body": "versionCode=8", "name": "Wi-Fi Report by Atlas (latest sideload build)",
                "assets": [
                  {"name": "Wi-Fi-Report-by-Atlas.apk", "browser_download_url": "https://example.com/new.apk"},
                  {"name": "NetDoc.apk", "digest": "sha256:abc123", "browser_download_url": "https://github.com/gblanchard77-beep/netdoc/releases/download/latest/NetDoc.apk"}
                ]}"""
        )!!
        assertEquals(8, r.versionCode)
        assertEquals("https://github.com/gblanchard77-beep/netdoc/releases/download/latest/NetDoc.apk", r.url)
        assertEquals("abc123", r.sha256)
    }
}
