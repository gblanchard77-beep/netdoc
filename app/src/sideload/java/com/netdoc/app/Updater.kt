package com.netdoc.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.netdoc.core.ReleaseInfo
import com.netdoc.core.Update
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Self-updater for sideloaded builds: checks the GitHub release, downloads the APK, hands it to Android's installer. */
object Updater {
    const val enabled = true

    // Already-installed NetDoc builds use this exact URL. Do not change the repo, the
        // "latest" tag, or the requirement that the release notes contain versionCode=N.
        private const val API = "https://api.github.com/repos/gblanchard77-beep/netdoc/releases/tags/latest"

    /** Blocking. Returns null if the release can't be read. */
    fun fetchLatest(): ReleaseInfo? {
        val c = URL(API).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "NetDoc")
        return try {
            if (c.responseCode != 200) null else Update.parse(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
    }

    /** Blocking. Downloads to the app's private cache and checks the SHA-256 when GitHub supplies one. */
    fun download(ctx: Context, info: ReleaseInfo, onProgress: (Int) -> Unit): File {
        val out = File(ctx.cacheDir, "update.apk")
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "NetDoc")
        try {
            val total = c.contentLengthLong
            val md = MessageDigest.getInstance("SHA-256")
            c.inputStream.use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        md.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            if (info.sha256 != null && !sha.equals(info.sha256, ignoreCase = true)) {
                out.delete()
                throw IllegalStateException("The download was corrupted. Please try again.")
            }
        } finally {
            c.disconnect()
        }
        return out
    }

    /** Streams the APK into a PackageInstaller session. Android then asks the user to confirm (see InstallReceiver). */
    fun install(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = pi.createSession(params)
        pi.openSession(id).use { session ->
            apk.inputStream().use { ins ->
                session.openWrite("netdoc.apk", 0, apk.length()).use { out ->
                    ins.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(ctx, InstallReceiver::class.java).setPackage(ctx.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(ctx, id, intent, flags)
            session.commit(pending.intentSender)
        }
    }
}
