package com.netdoc.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.netdoc.core.Channels
import com.netdoc.core.Culprit
import com.netdoc.core.Diagnose
import com.netdoc.core.DnsTime
import com.netdoc.core.Grade
import com.netdoc.core.Heatmap
import com.netdoc.core.Latency
import com.netdoc.core.ReleaseInfo
import com.netdoc.core.RoomReading
import com.netdoc.core.Probes
import com.netdoc.core.Report
import com.netdoc.core.Severity
import com.netdoc.core.Snapshot
import com.netdoc.core.Verdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch

class MainActivity : Activity() {

    private lateinit var reader: WifiReader
    private lateinit var store: Store
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private lateinit var runBtn: Button
    private lateinit var scanBtn: Button
    private val ui = Handler(Looper.getMainLooper())

    @Volatile private var running = false
    private var pendingScanOnly = false
    private var last: Pair<Snapshot, Verdict>? = null
    private var gauge: SpeedGauge? = null
    private lateinit var banner: LinearLayout
    @Volatile private var updating = false

    // Dark palette: deep navy background, slightly lighter cards, one cyan accent.
    private val bg = Color.parseColor("#0B1220")
    private val surface = Color.parseColor("#131C30")
    private val surface2 = Color.parseColor("#1A2640")
    private val line = Color.parseColor("#223050")
    private val textPri = Color.parseColor("#E8EEF9")
    private val cyan = Color.parseColor("#22D3EE")
    private val violet = Color.parseColor("#A78BFA")
    private val red = Color.parseColor("#F87171")
    private val amber = Color.parseColor("#FBBF24")
    private val blue = Color.parseColor("#60A5FA")
    private val green = Color.parseColor("#34D399")
    private val grey = Color.parseColor("#8FA1C2")

    // ---------------------------------------------------------------- UI scaffolding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reader = WifiReader(this)
        store = Store(this)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(44), dp(18), dp(28))
        }
        scroll.addView(root)
        setContentView(scroll)

        root.addView(
            text("NetDoc", 34f, bold = true).apply { letterSpacing = -0.02f },
        )
        root.addView(text("Find out what's really wrong with your Wi-Fi.", 15f, color = grey), lp(top = 2))
        root.addView(text("Build ${installedBuild()}", 12f, color = grey), lp(top = 2))

        runBtn = primaryButton("Diagnose my Wi-Fi") { start(scanOnly = false) }
        root.addView(
            runBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)).apply { topMargin = dp(22) },
        )

        scanBtn = tile("Scan nodes") { start(scanOnly = true) }
        val row1 = row()
        row1.addView(scanBtn, tileLp())
        row1.addView(tile("Room map") { showRooms() }, tileLp())
        root.addView(row1, lp(top = 10))

        val row2 = row()
        row2.addView(tile("Add room reading") { addRoomPrompt() }, tileLp())
        row2.addView(tile("Share report") { shareReport() }, tileLp())
        root.addView(row2, lp(top = 0))

        val row3 = row()
        row3.addView(tile("Plan speed") { planDialog() }, tileLp())
        row3.addView(tile("History") { historyDialog() }, tileLp())
        root.addView(row3, lp(top = 0))

        if (Updater.enabled) {
            root.addView(
                tile("Check for update") { checkUpdate(silent = false) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                },
            )
        }
        banner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(banner, lp(top = 10))

        status = text("Tap Diagnose to start. Stand where the problem happens.", 14f, color = grey)
        root.addView(status, lp(top = 14))

        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(results, lp(top = 8))

        if (Updater.enabled) checkUpdate(silent = true)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }

    private fun weight() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

    private fun text(s: String, size: Float, bold: Boolean = false, color: Int = textPri) =
        TextView(this).apply {
            this.text = s
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

    private fun shape(fill: Int, radiusDp: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun gradient(c1: Int, c2: Int, radiusDp: Int) =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(c1, c2)).apply {
            cornerRadius = dp(radiusDp).toFloat()
        }

    /** The big call-to-action: cyan-to-blue gradient, dark text. */
    private fun primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 18f
        setTextColor(Color.parseColor("#04121F"))
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        background = gradient(cyan, Color.parseColor("#3B82F6"), 18)
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    /** Small secondary button: dark rounded tile with a thin outline. */
    private fun tile(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(textPri)
        background = shape(surface2, 14, line)
        stateListAnimator = null
        minHeight = 0
        minimumHeight = 0
        setOnClickListener { onClick() }
    }

    private fun tileLp() = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
        setMargins(dp(4), dp(4), dp(4), dp(4))
    }

    private fun card(fill: Int = surface) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = shape(fill, 18, line)
    }

    private fun addCard(c: View) = results.addView(c, lp(top = 8))

    private fun setStatus(s: String) = ui.post { status.text = s }

    /** Runs [f] on the UI thread and waits for it to finish (call only from a worker thread). */
    private fun onUiSync(f: () -> Unit) {
        val latch = CountDownLatch(1)
        ui.post {
            try { f() } finally { latch.countDown() }
        }
        latch.await()
    }

    // ---------------------------------------------------------------- permissions & start

    private fun hasPerm() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locationOn(): Boolean {
        if (Build.VERSION.SDK_INT < 28) return true
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isLocationEnabled
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            start(pendingScanOnly)
        } else {
            status.text = "NetDoc needs Location permission only because Android requires it to read Wi-Fi details. " +
                "Nothing about your location is stored or sent."
        }
    }

    private fun start(scanOnly: Boolean) {
        if (running) return
        if (!hasPerm()) {
            pendingScanOnly = scanOnly
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1)
            return
        }
        if (!locationOn()) {
            status.text = "Turn on Location from your quick settings (swipe down), then tap again. " +
                "Android hides Wi-Fi details while Location is off."
            return
        }
        running = true
        runBtn.isEnabled = false
        scanBtn.isEnabled = false
        Thread {
            try {
                work(scanOnly)
            } catch (e: Exception) {
                setStatus("Something failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                ui.post {
                    running = false
                    runBtn.isEnabled = true
                    scanBtn.isEnabled = true
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- the actual test run (worker thread)

    private fun work(scanOnly: Boolean) {
        setStatus("Reading your connection…")
        val link = reader.link()
        setStatus("Scanning nearby Wi-Fi…")
        val aps = reader.scan()
        val names = store.nodeNames()

        if (scanOnly) {
            val snap = Snapshot(System.currentTimeMillis(), link, aps, null, null, emptyList(), null, null, names)
            ui.post {
                results.removeAllViews()
                renderNetworks(snap)
                status.text = if (link == null) "Scan done, but you're not on Wi-Fi (or Android is hiding it)."
                else "Scan done. Walk to another node and scan again to see which one you're on."
            }
            return
        }

        val (gw, dnsServers) = reader.gatewayAndDns()
        setStatus("Testing the link to your router…")
        val gwLat = gw?.let { Probes.gatewayLatency(it) }
        setStatus("Testing the internet connection…")
        val net = Probes.internetLatency()

        setStatus("Testing DNS…")
        val dns = mutableListOf<DnsTime>()
        for (s in dnsServers.distinct().take(3)) {
            Probes.dnsRtt(s) // warm-up
            val label = if (s == gw) "router ($s)" else "network ($s)"
            dns += DnsTime(label, Probes.dnsRtt(s), false)
        }
        Probes.dnsRtt("1.1.1.1")
        dns += DnsTime("Cloudflare (1.1.1.1)", Probes.dnsRtt("1.1.1.1"), true)
        Probes.dnsRtt("8.8.8.8")
        dns += DnsTime("Google (8.8.8.8)", Probes.dnsRtt("8.8.8.8"), true)

        // Live speedometer in the results area while the speed tests run.
        onUiSync {
            results.removeAllViews()
            val g = SpeedGauge(this)
            gauge = g
            g.start("Download")
            addCard(card().apply { addView(g) })
        }
        setStatus("Testing download speed (8 seconds)…")
        val down = Probes.downloadMbps(onProgress = { v -> ui.post { gauge?.setValue(v) } })
        ui.post { gauge?.finish(down) }
        Thread.sleep(900)
        ui.post { gauge?.start("Upload") }
        setStatus("Testing upload speed (6 seconds)…")
        val up = Probes.uploadMbps(onProgress = { v -> ui.post { gauge?.setValue(v) } })
        ui.post { gauge?.finish(up) }
        Thread.sleep(900)

        val snap = Snapshot(System.currentTimeMillis(), link, aps, gwLat, net, dns, down, up, names)
        val verdict = Diagnose.run(snap, store.planDown())
        store.addHistory(
            Store.Entry(
                snap.time, link?.ssid ?: "-", link?.let { names[it.bssid] ?: it.bssid.takeLast(8) } ?: "-",
                link?.rssi, down, up, gwLat?.avgMs, net.avgMs, verdict.headline,
            ),
        )
        ui.post {
            last = snap to verdict
            results.removeAllViews()
            renderVerdict(snap, verdict)
            renderNetworks(snap)
            status.text = "Done. Tap Share report to send this to your provider or installer."
        }
    }

    // ---------------------------------------------------------------- rendering

    private fun sevColor(s: Severity) = when (s) {
        Severity.BAD -> red
        Severity.WARN -> amber
        Severity.INFO -> blue
        Severity.GOOD -> green
    }

    private fun renderVerdict(s: Snapshot, v: Verdict) {
        val hasIssues = v.findings.any { it.severity == Severity.BAD || it.severity == Severity.WARN }
        val (c1, c2, tag) = when {
            v.culprit == Culprit.NO_DATA -> Triple(Color.parseColor("#475569"), Color.parseColor("#64748B"), "NO DATA")
            v.culprit == Culprit.NONE && !hasIssues -> Triple(Color.parseColor("#059669"), Color.parseColor("#10B981"), "ALL CLEAR")
            v.culprit == Culprit.NONE -> Triple(Color.parseColor("#D97706"), Color.parseColor("#F59E0B"), "WORTH A LOOK")
            else -> Triple(Color.parseColor("#DC2626"), Color.parseColor("#F97316"), "PROBLEM FOUND")
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = gradient(c1, c2, 20)
            addView(text(tag, 12f, bold = true, color = Color.parseColor("#CCFFFFFF")).apply { letterSpacing = 0.16f })
            addView(text(v.headline, 20f, bold = true, color = Color.WHITE), lp(top = 6))
        }
        addCard(head)

        // Numbers
        val nums = card().apply {
            val speed = row()
            speed.addView(stat("DOWNLOAD", s.downMbps?.let { "%.0f".format(it) } ?: "—", "Mbps", cyan), weight())
            speed.addView(stat("UPLOAD", s.upMbps?.let { "%.0f".format(it) } ?: "—", "Mbps", violet), weight())
            addView(speed)
            val lat = row()
            lat.addView(stat("TO ROUTER", ms(s.gateway), "ms", textPri), weight())
            lat.addView(stat("TO INTERNET", ms(s.internet), "ms", textPri), weight())
            addView(lat, lp(top = 14))
        }
        addCard(nums)

        for (f in v.findings) {
            // Colored accent bar on the left shows severity at a glance.
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = shape(surface, 16, line)
                clipToOutline = true
            }
            box.addView(
                View(this).apply { setBackgroundColor(sevColor(f.severity)) },
                LinearLayout.LayoutParams(dp(5), LinearLayout.LayoutParams.MATCH_PARENT),
            )
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                addView(text(f.title, 15f, bold = true, color = sevColor(f.severity)))
                if (f.detail.isNotBlank()) addView(text(f.detail, 14f), lp(top = 3))
                if (f.fix.isNotBlank()) addView(text("What to do: " + f.fix, 14f, color = grey), lp(top = 5))
            }
            box.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addCard(box)
        }
    }

    private fun ms(l: Latency?) = l?.avgMs?.let { if (it >= 100) "%.0f".format(it) else "%.1f".format(it) } ?: "—"

    private fun stat(label: String, value: String, unit: String, valueColor: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(text(label, 11f, color = grey).apply { letterSpacing = 0.14f })
        addView(text(value, 32f, bold = true, color = valueColor))
        addView(text(unit, 12f, color = grey))
    }

    private fun renderNetworks(s: Snapshot) {
        val link = s.link
        addCard(card().apply {
            if (link == null) {
                addView(text("Nodes", 16f, bold = true))
                addView(text("Connect to Wi-Fi to see which node you're on.", 14f), lp(top = 4))
            } else {
                addView(text("Nodes of \"${link.ssid}\"", 16f, bold = true))
                addView(text("Tap a node to name it (Kitchen, Patio…). The one marked ● is the one you're connected to.", 13f, color = grey), lp(top = 2))
                val mine = s.aps.filter { it.ssid == link.ssid }.sortedByDescending { it.rssi }
                // Show the connected BSSID even if the scan missed it.
                val shown = if (mine.none { it.bssid == link.bssid })
                    listOf(com.netdoc.core.Ap(link.ssid, link.bssid, link.rssi, link.freqMhz)) + mine else mine
                for (a in shown) {
                    val here = a.bssid == link.bssid
                    val name = s.nodeNames[a.bssid]
                    val label = (if (here) "● " else "○ ") + (name ?: "Unnamed (…${a.bssid.takeLast(5)})")
                    val line = text(
                        "$label\n${a.rssi} dBm · ${Channels.band(a.freqMhz)} ch ${Channels.channel(a.freqMhz)}" +
                            if (here) "  ← you are here" else "",
                        14f, bold = here, color = if (here) green else textPri,
                    ).apply {
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        if (here) background = shape(Color.parseColor("#0F2A2A"), 12)
                        setOnClickListener { nameDialog(a.bssid, name) }
                    }
                    addView(line, lp(top = 6))
                }
            }
        })

        // Neighbors & crowding
        val others = if (link != null) s.aps.filter { it.ssid != link.ssid } else s.aps
        addCard(card().apply {
            addView(text("Other networks you can hear", 16f, bold = true))
            if (link != null) {
                val band = Channels.band(link.freqMhz)
                val ch = Channels.channel(link.freqMhz)
                val lvl = Channels.level(Channels.congestionAt(band, ch, others))
                val n = Channels.neighborCount(band, ch, others)
                addView(
                    text("Your channel $ch ($band): $lvl crowding, $n nearby networks overlap it.", 14f,
                        color = when (lvl) { "high" -> red; "moderate" -> amber; else -> green }),
                    lp(top = 4),
                )
                if (band == Channels.B24) {
                    val parts = listOf(1, 6, 11).joinToString("   ") {
                        "ch $it: " + Channels.level(Channels.congestionAt(Channels.B24, it, others))
                    }
                    addView(text("2.4 GHz channels → $parts", 13f, color = grey), lp(top = 2))
                }
            }
            val bySsid = others.groupBy { it.ssid }
                .map { (ssid, list) -> ssid to list.maxByOrNull { it.rssi }!! }
                .sortedByDescending { it.second.rssi }
                .take(15)
            if (bySsid.isEmpty()) addView(text("None found. Android may have throttled the scan; wait a minute and retry.", 13f, color = grey), lp(top = 6))
            for ((ssid, a) in bySsid) {
                addView(
                    text("$ssid   ${a.rssi} dBm · ${Channels.band(a.freqMhz)} ch ${Channels.channel(a.freqMhz)}", 13f),
                    lp(top = 4),
                )
            }
        })
    }

    // ---------------------------------------------------------------- dialogs & sharing

    private fun nameDialog(bssid: String, current: String?) {
        val input = EditText(this).apply {
            setText(current ?: "")
            hint = "e.g. Kitchen"
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Name this node")
            .setMessage(bssid)
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                store.setNodeName(bssid, input.text.toString())
                last?.let { (snap, v) ->
                    val updated = snap.copy(nodeNames = store.nodeNames())
                    last = updated to v
                    results.removeAllViews()
                    renderVerdict(updated, v)
                    renderNetworks(updated)
                } ?: start(scanOnly = true)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun planDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            store.planDown()?.let { setText(it.toString().removeSuffix(".0")) }
            hint = "e.g. 300"
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Your plan's download speed (Mbps)")
            .setMessage("From your internet bill. NetDoc uses it to tell you if you're getting what you pay for. Leave empty to clear.")
            .setView(input)
            .setPositiveButton("Save") { _, _ -> store.setPlanDown(input.text.toString().toDoubleOrNull()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun historyDialog() {
        val items = store.history()
        val fmt = SimpleDateFormat("MMM d HH:mm", Locale.US)
        val body = if (items.isEmpty()) "No tests yet." else items.take(30).joinToString("\n\n") {
            val d = it.down?.let { v -> "↓%.0f".format(v) } ?: "↓—"
            val u = it.up?.let { v -> "↑%.0f".format(v) } ?: "↑—"
            val g = it.gwMs?.let { v -> "router %.0f ms".format(v) } ?: "router —"
            "${fmt.format(Date(it.time))} · ${it.node} · $d $u · $g\n${it.headline}"
        }
        AlertDialog.Builder(this).setTitle("Recent tests").setMessage(body).setPositiveButton("Close", null).show()
    }

    // ---------------------------------------------------------------- self-update (sideload builds only)

    @Suppress("DEPRECATION")
    private fun installedBuild(): Int =
        try { packageManager.getPackageInfo(packageName, 0).versionCode } catch (e: Exception) { 0 }

    /** Looks at the latest GitHub release. Silent checks only show the banner; manual checks also report in the status line. */
    private fun checkUpdate(silent: Boolean) {
        if (!silent) status.text = "Checking for updates…"
        Thread {
            val info = try { Updater.fetchLatest() } catch (e: Exception) { null }
            val mine = installedBuild()
            ui.post {
                if (info == null) {
                    if (!silent) status.text = "Couldn't check for updates. Are you online?"
                } else if (info.versionCode > mine) {
                    showUpdateBanner(info, mine)
                    if (!silent) status.text = "Update available: build ${info.versionCode}."
                } else if (!silent) {
                    status.text = "You're on the latest version (build $mine)."
                }
            }
        }.start()
    }

    private fun showUpdateBanner(info: ReleaseInfo, mine: Int) {
        banner.removeAllViews()
        banner.visibility = View.VISIBLE
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = shape(Color.parseColor("#0C2A33"), 18, cyan)
            addView(text("Update available", 16f, bold = true, color = cyan))
            addView(text("Build ${info.versionCode} is ready. You have build $mine.", 14f), lp(top = 2))
        }
        c.addView(
            primaryButton("Update now") { startUpdate(info) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(12) },
        )
        banner.addView(c)
    }

    private fun startUpdate(info: ReleaseInfo) {
        if (updating) return
        if (!packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("Allow NetDoc to update itself")
                .setMessage("Android needs your OK once. On the next screen, turn on the switch for NetDoc, then come back and tap Update now.")
                .setPositiveButton("Continue") { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        updating = true
        Thread {
            try {
                setStatus("Downloading update…")
                val apk = Updater.download(this, info) { p -> setStatus("Downloading update… $p%") }
                setStatus("Installing. Confirm when Android asks.")
                Updater.install(this, apk)
            } catch (e: Exception) {
                setStatus("Update failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                updating = false
            }
        }.start()
    }

    // ---------------------------------------------------------------- room-by-room signal map

    private fun addRoomPrompt() {
        if (running) return
        val input = EditText(this).apply {
            hint = "e.g. Master bedroom"
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Which room are you standing in?")
            .setMessage("Stand where you'd normally use your phone or laptop, then tap Measure. Takes about 10 seconds.")
            .setView(input)
            .setPositiveButton("Measure") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) measureRoom(name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun measureRoom(room: String) {
        if (!hasPerm()) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1)
            return
        }
        if (!locationOn()) {
            status.text = "Turn on Location from your quick settings, then try again."
            return
        }
        running = true
        runBtn.isEnabled = false
        scanBtn.isEnabled = false
        setStatus("Measuring $room…")
        Thread {
            try {
                val link = reader.link()
                if (link == null) {
                    setStatus("Connect to Wi-Fi first (and make sure Location is on).")
                } else {
                    val aps = reader.scan().filter { it.ssid == link.ssid }
                    val gw = reader.gatewayAndDns().first
                    val gwMs = gw?.let { Probes.gatewayLatency(it)?.avgMs }
                    store.addRoom(RoomReading(room, System.currentTimeMillis(), link.ssid, link.bssid, link.rssi, link.freqMhz, gwMs, aps))
                    ui.post { showRooms() }
                    setStatus("Saved $room. Walk to the next room and tap Add room reading again.")
                }
            } catch (e: Exception) {
                setStatus("Something failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                ui.post {
                    running = false
                    runBtn.isEnabled = true
                    scanBtn.isEnabled = true
                }
            }
        }.start()
    }

    private fun gradeColor(g: Grade) = when (g) {
        Grade.GREAT -> green
        Grade.GOOD -> Color.parseColor("#7CB342")
        Grade.FAIR -> amber
        Grade.POOR -> red
    }

    private fun showRooms() {
        val link = reader.link()
        results.removeAllViews()
        if (link == null) {
            addCard(card().apply { addView(text("Connect to Wi-Fi to see your room map.", 14f)) })
            return
        }
        val rooms = store.rooms(link.ssid)
        val names = store.nodeNames()
        addCard(card().apply {
            addView(text("Room map for \"${link.ssid}\"", 16f, bold = true))
            if (rooms.isEmpty()) {
                addView(text("No rooms yet. Walk to a room, tap Add room reading, and name it. Repeat for each room you care about.", 14f, color = grey), lp(top = 4))
            }
            for (r in rooms) {
                val g = Heatmap.grade(r.rssi)
                val node = names[r.bssid] ?: "node …${r.bssid.takeLast(5)}"
                addView(text("${r.room}: ${Heatmap.label(g)}", 15f, bold = true, color = gradeColor(g)), lp(top = 10))
                val barWidth = dp(((r.rssi + 95).coerceIn(4, 55)) * 5)
                addView(
                    View(this@MainActivity).apply {
                        background = GradientDrawable().apply { setColor(gradeColor(g)); cornerRadius = dp(5).toFloat() }
                    },
                    LinearLayout.LayoutParams(barWidth, dp(10)).apply { topMargin = dp(3) },
                )
                addView(text("${r.rssi} dBm on $node", 13f, color = grey), lp(top = 2))
            }
            if (rooms.isNotEmpty()) {
                addView(tile("Clear all rooms") {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Clear room map?")
                        .setMessage("Removes all room readings for \"${link.ssid}\".")
                        .setPositiveButton("Clear") { _, _ -> store.clearRooms(link.ssid); showRooms() }
                        .setNegativeButton("Cancel", null)
                        .show()
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(14) })
            }
        })
        val advice = Heatmap.advice(rooms, names)
        if (advice.isNotEmpty()) {
            addCard(card().apply {
                addView(text("What to do", 16f, bold = true))
                for (a in advice) addView(text(a, 14f), lp(top = 6))
            })
        }
    }

    private fun shareReport() {
        val (snap, verdict) = last ?: run {
            status.text = "Run a diagnosis first, then share the report."
            return
        }
        val roomText = snap.link?.let { Heatmap.text(store.rooms(it.ssid), store.nodeNames()) } ?: ""
        val text = Report.build(snap, verdict, store.planDown()) + (if (roomText.isNotEmpty()) "\n$roomText" else "")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Network test report")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share report"))
    }
}
