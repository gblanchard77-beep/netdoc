package com.netdoc.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.view.WindowInsets
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.netdoc.core.Brand
import com.netdoc.core.Channels
import com.netdoc.core.Culprit
import com.netdoc.core.Diagnose
import com.netdoc.core.DnsTime
import com.netdoc.core.Grade
import com.netdoc.core.Heatmap
import com.netdoc.core.Latency
import com.netdoc.core.Probes
import com.netdoc.core.ReleaseInfo
import com.netdoc.core.Report
import com.netdoc.core.RoomReading
import com.netdoc.core.Severity
import com.netdoc.core.Snapshot
import com.netdoc.core.Verdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : Activity() {

    private lateinit var reader: WifiReader
    private lateinit var store: Store
    private val ui = Handler(Looper.getMainLooper())

    // Containers that get filled while the app runs.
    private lateinit var results: LinearLayout      // Test tab: verdict, numbers, findings
    private lateinit var nodesBox: LinearLayout     // Nodes tab
    private lateinit var roomsBox: LinearLayout     // Rooms tab
    private lateinit var historyBox: LinearLayout   // History tab
    private lateinit var banner: LinearLayout       // update banner
    private val statusViews = mutableListOf<TextView>()

    private lateinit var runBtn: LinearLayout
    private lateinit var runLabel: TextView
    private lateinit var scanBtn: LinearLayout
    private lateinit var addRoomBtn: LinearLayout

    private val screens = mutableListOf<View>()
    private val navPills = mutableListOf<FrameLayout>()
    private val navIcons = mutableListOf<IconView>()
    private val navLabels = mutableListOf<TextView>()

    @Volatile private var running = false
    @Volatile private var updating = false
    private var pendingScanOnly = false
    private var pendingRoom: String? = null
    private var last: Pair<Snapshot, Verdict>? = null
    private var gauge: SpeedGauge? = null

    // Atlas Operator AI palette (matches atlasoperator.ai): near-black background, card #121826, accent #6EA8FF.
    private val bg = Color.parseColor("#07090E")
    private val surface = Color.parseColor("#121826")
    private val surface2 = Color.parseColor("#1A2236")
    private val line = Color.parseColor("#222B3D")
    private val textPri = Color.parseColor("#EEF1F7")
    private val cyan = Color.parseColor("#6EA8FF") // Atlas accent blue (name kept to limit the diff)
    private val violet = Color.parseColor("#A78BFA")
    private val red = Color.parseColor("#F87171")
    private val amber = Color.parseColor("#FBBF24")
    private val blue = Color.parseColor("#60A5FA")
    private val green = Color.parseColor("#34D399")
    private val grey = Color.parseColor("#9AA4B8")
    private val darkInk = Color.parseColor("#06101F")

    // ---------------------------------------------------------------- scaffolding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reader = WifiReader(this)
        store = Store(this)

        window.statusBarColor = bg
        window.navigationBarColor = surface

        val content = FrameLayout(this)
        buildTestScreen(content)
        buildNodesScreen(content)
        buildRoomsScreen(content)
        buildHistoryScreen(content)
        buildAboutScreen(content)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        // Targeting Android 15+ makes the app draw edge to edge, so keep content clear of the system bars.
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(MATCH, dp(1)))
        root.addView(buildNav(), LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)

        select(0)
        if (Updater.enabled) checkUpdate(silent = true)
    }

    private fun screen(title: String, subtitle: String, host: FrameLayout): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(24))
        }
        col.addView(text(title, 30f, bold = true).apply { letterSpacing = -0.02f })
        col.addView(text(subtitle, 14f, color = grey), lp(top = 2))
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
            addView(col)
        }
        host.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        screens += scroll
        return col
    }

    private fun buildTestScreen(host: FrameLayout) {
        val col = screen(Brand.NAME, "Find out what's really wrong with your Wi-Fi.", host)

        // Hero: the ring gauge and one status line.
        val g = SpeedGauge(this).also { it.idle() }
        gauge = g
        val hero = card().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(g, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(newStatus("Stand where the problem happens, then tap Start."), lp(top = 4))
        }
        col.addView(hero, lp(top = 18))

        val (btn, label) = heroButton("Start test", Ic.BOLT) { start(scanOnly = false) }
        runBtn = btn
        runLabel = label
        col.addView(btn, LinearLayout.LayoutParams(MATCH, dp(60)).apply { topMargin = dp(14) })

        val actions = row()
        actions.addView(tile("Share report", Ic.SHARE) { shareReport() }, tileLp())
        actions.addView(tile("Plan speed", Ic.BOLT) { planDialog() }, tileLp())
        col.addView(actions, lp(top = 8))

        banner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        col.addView(banner, lp(top = 8))

        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(results, lp(top = 4))

        val foot = row().apply { gravity = Gravity.CENTER }
        foot.addView(text("Build ${installedBuild()}", 12f, color = grey))
        if (Updater.enabled) {
            foot.addView(
                text("  ·  Check for update", 12f, bold = true, color = cyan).apply {
                    setOnClickListener { checkUpdate(silent = false) }
                    setPadding(0, dp(8), 0, dp(8))
                },
            )
        }
        col.addView(foot, lp(top = 16))
        col.addView(
            text("by Atlas Operator AI", 12f, color = grey).apply { gravity = Gravity.CENTER_HORIZONTAL },
            lp(top = 2),
        )
    }

    private fun buildNodesScreen(host: FrameLayout) {
        val col = screen("Nodes", "Which one you're on, and who's crowding you.", host)
        val (btn, _) = heroButton("Scan nodes", Ic.SCAN) { start(scanOnly = true) }
        scanBtn = btn
        col.addView(btn, LinearLayout.LayoutParams(MATCH, dp(56)).apply { topMargin = dp(18) })
        col.addView(newStatus("Walk to another spot and scan again to see which node you land on."), lp(top = 10))
        nodesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(nodesBox, lp(top = 4))
        nodesBox.addView(
            emptyCard(Ic.WIFI, "No scan yet", "Tap Scan nodes to see which mesh node your phone is connected to and what's crowding your channel."),
            lp(top = 8),
        )
    }

    private fun buildRoomsScreen(host: FrameLayout) {
        val col = screen("Rooms", "Check signal room by room.", host)
        val (btn, _) = heroButton("Add room reading", Ic.PLUS) { addRoomPrompt() }
        addRoomBtn = btn
        col.addView(btn, LinearLayout.LayoutParams(MATCH, dp(56)).apply { topMargin = dp(18) })
        col.addView(newStatus("Stand in a room, name it, and measure. Repeat for each room you care about."), lp(top = 10))
        roomsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(roomsBox, lp(top = 4))
    }

    private fun buildHistoryScreen(host: FrameLayout) {
        val col = screen("History", "Your recent tests.", host)
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(historyBox, lp(top = 8))
    }

    private fun buildAboutScreen(host: FrameLayout) {
        val col = screen("About", "${Brand.FULL_NAME}. Free, no ads, no account.", host)

        val what = card().apply {
            addView(text("What it does", 16f, bold = true))
            addView(
                text(
                    "Tells you whether slow Wi-Fi is the signal, the mesh node you are on, crowded channels, your router link, " +
                        "DNS, or your internet provider, then lists plain-language fixes.",
                    14f,
                ),
                lp(top = 6),
            )
        }
        addCard(what, col)

        val privacy = card().apply {
            addView(text("Your privacy", 16f, bold = true))
            addView(
                text(
                    "Android asks for Location only because it hides Wi-Fi names and signal details without it. " +
                        "${Brand.NAME} does not read, store or send where you are. Network names, node names, room readings " +
                        "and test history stay on this phone. There is no account, no ads and no tracking. " +
                        "The speed test downloads and uploads test data with Cloudflare, so Cloudflare sees your IP address, " +
                        "like any website would, and the app sends small connection-timing checks to your router and to " +
                        "public DNS servers 1.1.1.1 and 8.8.8.8. A report is shared only when you tap Share report.",
                    14f,
                ),
                lp(top = 6),
            )
        }
        addCard(privacy, col)

        val seller = card().apply {
            addView(text("Published by", 16f, bold = true))
            addView(text(Brand.SELLER, 14f), lp(top = 6))
            addView(text(Brand.ADDRESS, 13f, color = grey), lp(top = 2))
            addView(text(Brand.EMAIL, 13f, color = grey), lp(top = 2))
            addView(text("Version ${installedVersionName()} (build ${installedBuild()})", 12f, color = grey), lp(top = 8))
        }
        addCard(seller, col)

        val links = row()
        links.addView(tile("Website", Ic.HOME) { openLink(Brand.SITE) }, tileLp())
        links.addView(tile("Privacy policy", Ic.INFO) { openLink(Brand.PRIVACY) }, tileLp())
        col.addView(links, lp(top = 12))
        val contact = row()
        contact.addView(tile("Email us", Ic.SHARE) { openLink("mailto:${Brand.EMAIL}") }, tileLp())
        col.addView(contact, lp(top = 0))
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            setStatusNow("No app on this phone can open that link.")
        }
    }

    @Suppress("DEPRECATION")
    private fun installedVersionName(): String =
        try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }

    private fun buildNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surface)
            setPadding(0, dp(8), 0, dp(8))
        }
        val items = listOf(Ic.GAUGE to "Test", Ic.WIFI to "Nodes", Ic.HOME to "Rooms", Ic.CLOCK to "History", Ic.INFO to "About")
        for ((i, navItem) in items.withIndex()) {
            val icon = IconView(this, navItem.first, grey, 22)
            val pill = FrameLayout(this).apply {
                addView(icon, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
            }
            val label = text(navItem.second, 11f, bold = true, color = grey)
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                setOnClickListener { select(i) }
                addView(pill, LinearLayout.LayoutParams(dp(60), dp(30)))
                addView(label, lp(top = 2).apply { width = WRAP })
            }
            navPills += pill
            navIcons += icon
            navLabels += label
            bar.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        return bar
    }

    private fun select(index: Int) {
        for ((i, s) in screens.withIndex()) s.visibility = if (i == index) View.VISIBLE else View.GONE
        for (i in navPills.indices) {
            val on = i == index
            navPills[i].background = if (on) shape(Color.argb(46, 110, 168, 255), 15) else null
            navIcons[i].setTint(if (on) cyan else grey)
            navLabels[i].setTextColor(if (on) cyan else grey)
        }
        if (index == 2) showRooms()
        if (index == 3) renderHistory()
    }

    // ---------------------------------------------------------------- view helpers

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }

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

    @SuppressLint("ClickableViewAccessibility")
    private fun View.press() {
        setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> v.alpha = 0.7f
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.alpha = if (v.isEnabled) 1f else 0.5f
            }
            false
        }
    }

    /** Big gradient call-to-action with an icon. Returns the button and its label so the label can change. */
    private fun heroButton(label: String, ic: Ic, onClick: () -> Unit): Pair<LinearLayout, TextView> {
        val t = text(label, 17f, bold = true, color = darkInk)
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = gradient(cyan, Color.parseColor("#A78BFA"), 20)
            isClickable = true
            setOnClickListener { onClick() }
        }
        b.addView(IconView(this, ic, darkInk, 22))
        b.addView(t, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(10) })
        b.press()
        return b to t
    }

    /** Secondary action: dark rounded tile with a small cyan icon. */
    private fun tile(label: String, ic: Ic, onClick: () -> Unit): LinearLayout {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = shape(surface2, 16, line)
            isClickable = true
            setOnClickListener { onClick() }
        }
        b.addView(IconView(this, ic, cyan, 20))
        b.addView(text(label, 14f, bold = true), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) })
        b.press()
        return b
    }

    private fun tileLp() = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
        setMargins(dp(4), dp(4), dp(4), dp(4))
    }

    private fun card(fill: Int = surface) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = shape(fill, 20, line)
    }

    private fun iconCircle(ic: Ic, color: Int, sizeDp: Int = 40): FrameLayout {
        val f = FrameLayout(this)
        f.background = GradientDrawable().apply {
            setShape(GradientDrawable.OVAL)
            setColor((color and 0x00FFFFFF) or 0x26000000)
        }
        f.addView(IconView(this, ic, color, sizeDp / 2 + 2), FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        f.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        return f
    }

    private fun pill(label: String, color: Int) = text(label, 11f, bold = true, color = color).apply {
        letterSpacing = 0.08f
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = shape((color and 0x00FFFFFF) or 0x26000000, 12)
    }

    private fun emptyCard(ic: Ic, title: String, body: String) = card().apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(iconCircle(ic, grey))
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 15f, bold = true))
            addView(text(body, 13f, color = grey), lp(top = 2))
        }
        addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14) })
    }

    private fun addCard(c: View, box: LinearLayout = results) = box.addView(c, lp(top = 10))

    private fun newStatus(initial: String): TextView {
        val t = text(initial, 13f, color = grey).apply { gravity = Gravity.CENTER_HORIZONTAL }
        statusViews += t
        return t
    }

    private fun setStatusNow(s: String) = statusViews.forEach { it.text = s }

    private fun setStatus(s: String) = ui.post { setStatusNow(s) }

    private fun setBusy(busy: Boolean) {
        for (v in listOf(runBtn, scanBtn, addRoomBtn)) {
            v.isEnabled = !busy
            v.alpha = if (busy) 0.5f else 1f
        }
        runLabel.text = if (busy) "Working…" else "Start test"
    }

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
            val room = pendingRoom
            pendingRoom = null
            if (room != null) measureRoom(room) else start(pendingScanOnly)
        } else {
            pendingRoom = null
            setStatusNow(
                "${Brand.NAME} needs Location permission only because Android requires it to read Wi-Fi details. " +
                    "Nothing about your location is stored or sent. You can allow it later from the Start test button.",
            )
        }
    }

    /**
     * Prominent disclosure. Shown before Android's own Location prompt until the user has agreed once;
     * the system prompt is never shown without it.
     */
    private fun askForLocation() {
        val ask = { requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1) }
        if (store.disclosureAccepted()) {
            ask()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Why ${Brand.NAME} asks for Location")
            .setMessage(
                "${Brand.NAME} needs access to your device's precise location permission so Android will let it see " +
                    "the Wi-Fi network you are connected to and the nearby Wi-Fi networks and mesh nodes (their names, " +
                    "signal strength and channel).\n\n" +
                    "It uses this only while the app is open and only when you tap Start test, Scan nodes or Add room reading, " +
                    "to find out whether your slow Wi-Fi is the signal, a mesh node, a crowded channel or your provider.\n\n" +
                    "It does not read, collect, store or send where you are. Network names and test history stay on your phone. " +
                    "Nothing is shared unless you tap Share report.\n\n" +
                    "Privacy policy: ${Brand.PRIVACY}",
            )
            .setPositiveButton("Agree and continue") { _, _ ->
                store.setDisclosureAccepted()
                ask()
            }
            .setNegativeButton("No thanks") { _, _ ->
                pendingRoom = null
                setStatusNow("No problem. Tests that read Wi-Fi details need Location, so nothing was started.")
            }
            .setCancelable(false)
            .show()
    }

    private fun start(scanOnly: Boolean) {
        if (running) return
        if (!hasPerm()) {
            pendingScanOnly = scanOnly
            askForLocation()
            return
        }
        if (!locationOn()) {
            setStatusNow(
                "Turn on Location from your quick settings (swipe down), then tap again. " +
                    "Android hides Wi-Fi details while Location is off.",
            )
            return
        }
        running = true
        setBusy(true)
        Thread {
            try {
                work(scanOnly)
            } catch (e: Exception) {
                setStatus("Something failed: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                ui.post {
                    running = false
                    setBusy(false)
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
                renderNetworks(snap)
                setStatusNow(
                    if (link == null) "Scan done, but you're not on Wi-Fi (or Android is hiding it)."
                    else "Scan done. Walk to another node and scan again to see which one you're on.",
                )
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

        // The hero gauge goes live while the speed tests run.
        onUiSync {
            results.removeAllViews()
            gauge?.start("Download")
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
            setStatusNow("Done. Tap Share report to send this to your provider or installer.")
        }
    }

    // ---------------------------------------------------------------- Test tab rendering

    private fun sevColor(s: Severity) = when (s) {
        Severity.BAD -> red
        Severity.WARN -> amber
        Severity.INFO -> blue
        Severity.GOOD -> green
    }

    private fun sevIcon(s: Severity) = when (s) {
        Severity.BAD -> Ic.BAD
        Severity.WARN -> Ic.WARN
        Severity.INFO -> Ic.INFO
        Severity.GOOD -> Ic.CHECK
    }

    private fun renderVerdict(s: Snapshot, v: Verdict) {
        val hasIssues = v.findings.any { it.severity == Severity.BAD || it.severity == Severity.WARN }
        val parts = when {
            v.culprit == Culprit.NO_DATA ->
                arrayOf(Color.parseColor("#475569"), Color.parseColor("#64748B"), "NO DATA", Ic.INFO)
            v.culprit == Culprit.NONE && !hasIssues ->
                arrayOf(Color.parseColor("#059669"), Color.parseColor("#10B981"), "ALL CLEAR", Ic.CHECK)
            v.culprit == Culprit.NONE ->
                arrayOf(Color.parseColor("#D97706"), Color.parseColor("#F59E0B"), "WORTH A LOOK", Ic.WARN)
            else ->
                arrayOf(Color.parseColor("#DC2626"), Color.parseColor("#F97316"), "PROBLEM FOUND", Ic.BAD)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = gradient(parts[0] as Int, parts[1] as Int, 22)
        }
        val badge = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setShape(GradientDrawable.OVAL)
                setColor(Color.argb(60, 255, 255, 255))
            }
            addView(IconView(this@MainActivity, parts[3] as Ic, Color.WHITE, 26), FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        }
        head.addView(badge, LinearLayout.LayoutParams(dp(48), dp(48)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(parts[2] as String, 12f, bold = true, color = Color.parseColor("#CCFFFFFF")).apply { letterSpacing = 0.16f })
            addView(text(v.headline, 19f, bold = true, color = Color.WHITE), lp(top = 4))
        }
        head.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14) })
        addCard(head)

        // Four stat tiles.
        val r1 = row()
        r1.addView(stat("DOWNLOAD", s.downMbps?.let { "%.0f".format(it) } ?: "—", "Mbps", cyan), statLp())
        r1.addView(stat("UPLOAD", s.upMbps?.let { "%.0f".format(it) } ?: "—", "Mbps", violet), statLp())
        val r2 = row()
        r2.addView(stat("TO ROUTER", ms(s.gateway), "ms", textPri), statLp())
        r2.addView(stat("TO INTERNET", ms(s.internet), "ms", textPri), statLp())
        results.addView(r1, lp(top = 6))
        results.addView(r2, lp(top = 0))

        for (f in v.findings) {
            val c = sevColor(f.severity)
            val box = card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            box.addView(iconCircle(sevIcon(f.severity), c))
            val col2 = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(f.title, 15f, bold = true, color = c))
                if (f.detail.isNotBlank()) addView(text(f.detail, 14f), lp(top = 3))
                if (f.fix.isNotBlank()) addView(text("What to do: " + f.fix, 14f, color = grey), lp(top = 5))
            }
            box.addView(col2, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14) })
            addCard(box)
        }
    }

    private fun ms(l: Latency?) = l?.avgMs?.let { if (it >= 100) "%.0f".format(it) else "%.1f".format(it) } ?: "—"

    private fun statLp() = LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }

    private fun stat(label: String, value: String, unit: String, valueColor: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(8), dp(14), dp(8), dp(12))
        background = shape(surface, 18, line)
        addView(text(label, 11f, color = grey).apply { letterSpacing = 0.14f })
        addView(text(value, 30f, bold = true, color = valueColor))
        addView(text(unit, 12f, color = grey))
    }

    // ---------------------------------------------------------------- Nodes tab rendering

    private fun renderNetworks(s: Snapshot) {
        nodesBox.removeAllViews()
        val link = s.link
        if (link == null) {
            addCard(emptyCard(Ic.WIFI, "Not on Wi-Fi", "Connect to your Wi-Fi to see which node you're on."), nodesBox)
        } else {
            addCard(text("Nodes of \"${link.ssid}\"", 16f, bold = true), nodesBox)
            nodesBox.addView(text("Tap a node to name it (Kitchen, Patio…).", 13f, color = grey), lp(top = 2))
            val mine = s.aps.filter { it.ssid == link.ssid }.sortedByDescending { it.rssi }
            // Show the connected BSSID even if the scan missed it.
            val shown = if (mine.none { it.bssid == link.bssid })
                listOf(com.netdoc.core.Ap(link.ssid, link.bssid, link.rssi, link.freqMhz)) + mine else mine
            for (a in shown) {
                val here = a.bssid == link.bssid
                val name = s.nodeNames[a.bssid]
                val gc = gradeColor(Heatmap.grade(a.rssi))
                val box = card(if (here) Color.parseColor("#0F2A2A") else surface).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    if (here) background = shape(Color.parseColor("#0F2A2A"), 20, green)
                    isClickable = true
                    setOnClickListener { nameDialog(a.bssid, name) }
                }
                box.addView(iconCircle(Ic.WIFI, gc))
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(name ?: "Unnamed (…${a.bssid.takeLast(5)})", 15f, bold = true))
                    addView(
                        text("${a.rssi} dBm · ${Channels.band(a.freqMhz)} · ch ${Channels.channel(a.freqMhz)}", 13f, color = grey),
                        lp(top = 2),
                    )
                }
                box.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14) })
                if (here) box.addView(pill("YOU", green))
                box.press()
                addCard(box, nodesBox)
            }
        }

        // Neighbors and channel crowding.
        val others = if (link != null) s.aps.filter { it.ssid != link.ssid } else s.aps
        val neighbors = card().apply {
            addView(text("Other networks you can hear", 16f, bold = true))
            if (link != null) {
                val band = Channels.band(link.freqMhz)
                val ch = Channels.channel(link.freqMhz)
                val lvl = Channels.level(Channels.congestionAt(band, ch, others))
                val n = Channels.neighborCount(band, ch, others)
                addView(
                    text("Your channel $ch ($band): $lvl crowding, $n nearby networks overlap it.", 14f,
                        color = when (lvl) { "high" -> red; "moderate" -> amber; else -> green }),
                    lp(top = 6),
                )
                if (band == Channels.B24) {
                    val ps = listOf(1, 6, 11).joinToString("   ") {
                        "ch $it: " + Channels.level(Channels.congestionAt(Channels.B24, it, others))
                    }
                    addView(text("2.4 GHz channels → $ps", 13f, color = grey), lp(top = 2))
                }
            }
            val bySsid = others.groupBy { it.ssid }
                .map { (ssid, list) -> ssid to list.maxByOrNull { it.rssi }!! }
                .sortedByDescending { it.second.rssi }
                .take(15)
            if (bySsid.isEmpty()) {
                addView(text("None found. Android may have throttled the scan; wait a minute and retry.", 13f, color = grey), lp(top = 8))
            }
            for ((ssid, a) in bySsid) {
                val r = row().apply { gravity = Gravity.CENTER_VERTICAL }
                r.addView(text(ssid.ifBlank { "(hidden)" }, 14f), LinearLayout.LayoutParams(0, WRAP, 1f))
                r.addView(text("${a.rssi} dBm · ${Channels.band(a.freqMhz)} ch ${Channels.channel(a.freqMhz)}", 12f, color = grey))
                addView(r, lp(top = 8))
            }
        }
        addCard(neighbors, nodesBox)
    }

    // ---------------------------------------------------------------- History tab

    private fun renderHistory() {
        historyBox.removeAllViews()
        val items = store.history()
        if (items.isEmpty()) {
            addCard(emptyCard(Ic.CLOCK, "No tests yet", "Run a test from the Test tab and it will show up here."), historyBox)
            return
        }
        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
        for (e in items.take(30)) {
            val c = card()
            c.addView(text("${fmt.format(Date(e.time))} · ${e.node}", 12f, color = grey))
            val nums = row().apply { gravity = Gravity.CENTER_VERTICAL }
            nums.addView(text("↓ " + (e.down?.let { "%.0f".format(it) } ?: "—"), 22f, bold = true, color = cyan))
            nums.addView(
                text("↑ " + (e.up?.let { "%.0f".format(it) } ?: "—"), 22f, bold = true, color = violet),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(18) },
            )
            nums.addView(
                text("Mbps", 12f, color = grey),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) },
            )
            c.addView(nums, lp(top = 4))
            val router = e.gwMs?.let { "router %.0f ms".format(it) } ?: "router —"
            c.addView(text("${e.headline}  ·  $router", 13f), lp(top = 4))
            addCard(c, historyBox)
        }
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
            .setMessage("From your internet bill. ${Brand.NAME} uses it to tell you if you're getting what you pay for. Leave empty to clear.")
            .setView(input)
            .setPositiveButton("Save") { _, _ -> store.setPlanDown(input.text.toString().toDoubleOrNull()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- self-update (sideload builds only)

    @Suppress("DEPRECATION")
    private fun installedBuild(): Int =
        try { packageManager.getPackageInfo(packageName, 0).versionCode } catch (e: Exception) { 0 }

    /** Looks at the latest GitHub release. Silent checks only show the banner; manual checks also report in the status line. */
    private fun checkUpdate(silent: Boolean) {
        if (!silent) setStatusNow("Checking for updates…")
        Thread {
            val info = try { Updater.fetchLatest() } catch (e: Exception) { null }
            val mine = installedBuild()
            ui.post {
                if (info == null) {
                    if (!silent) setStatusNow("Couldn't check for updates. Are you online?")
                } else if (info.versionCode > mine) {
                    showUpdateBanner(info, mine)
                    if (!silent) setStatusNow("Update available: build ${info.versionCode}.")
                } else if (!silent) {
                    setStatusNow("You're on the latest version (build $mine).")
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
            background = shape(Color.parseColor("#12203A"), 20, cyan)
        }
        val top = row().apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(iconCircle(Ic.DOWNLOAD, cyan))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Update available", 16f, bold = true, color = cyan))
            addView(text("Build ${info.versionCode} is ready. You have build $mine.", 13f), lp(top = 2))
        }
        top.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14) })
        c.addView(top)
        val (btn, _) = heroButton("Update now", Ic.DOWNLOAD) { startUpdate(info) }
        c.addView(btn, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(12) })
        banner.addView(c)
    }

    private fun startUpdate(info: ReleaseInfo) {
        if (updating) return
        if (!packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(this)
                .setTitle("Allow ${Brand.NAME} to update itself")
                .setMessage("Android needs your OK once. On the next screen, turn on the switch for ${Brand.NAME}, then come back and tap Update now.")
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
            pendingRoom = room
            askForLocation()
            return
        }
        if (!locationOn()) {
            setStatusNow("Turn on Location from your quick settings, then try again.")
            return
        }
        running = true
        setBusy(true)
        setStatusNow("Measuring $room…")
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
                    setBusy(false)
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
        roomsBox.removeAllViews()
        val link = reader.link()
        if (link == null) {
            addCard(emptyCard(Ic.WIFI, "Not on Wi-Fi", "Connect to Wi-Fi to see your room map."), roomsBox)
            return
        }
        val rooms = store.rooms(link.ssid)
        val names = store.nodeNames()
        if (rooms.isEmpty()) {
            addCard(
                emptyCard(Ic.HOME, "No rooms yet", "Walk to a room, tap Add room reading, and name it. Repeat for each room you care about."),
                roomsBox,
            )
        }
        for (r in rooms) {
            val g = Heatmap.grade(r.rssi)
            val gc = gradeColor(g)
            val node = names[r.bssid] ?: "node …${r.bssid.takeLast(5)}"
            val c = card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            c.addView(iconCircle(Ic.HOME, gc))
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(r.room, 16f, bold = true))
                addView(text(Heatmap.label(g), 14f, bold = true, color = gc), lp(top = 1))
                val barWidth = dp(((r.rssi + 95).coerceIn(4, 55)) * 4)
                addView(
                    View(this@MainActivity).apply { background = shape(gc, 5) },
                    LinearLayout.LayoutParams(barWidth, dp(8)).apply { topMargin = dp(6) },
                )
                addView(text("${r.rssi} dBm on $node", 12f, color = grey), lp(top = 4))
            }
            c.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(14) })
            addCard(c, roomsBox)
        }
        val advice = Heatmap.advice(rooms, names)
        if (advice.isNotEmpty()) {
            val a = card().apply {
                addView(text("What to do", 16f, bold = true))
                for (line in advice) addView(text(line, 14f), lp(top = 6))
            }
            addCard(a, roomsBox)
        }
        if (rooms.isNotEmpty()) {
            val clear = tile("Clear all rooms", Ic.TRASH) {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Clear room map?")
                    .setMessage("Removes all room readings for \"${link.ssid}\".")
                    .setPositiveButton("Clear") { _, _ -> store.clearRooms(link.ssid); showRooms() }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            roomsBox.addView(clear, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(10) })
        }
    }

    private fun shareReport() {
        val (snap, verdict) = last ?: run {
            setStatusNow("Run a test first, then share the report.")
            return
        }
        val roomText = snap.link?.let { Heatmap.text(store.rooms(it.ssid), store.nodeNames()) } ?: ""
        val body = Report.build(snap, verdict, store.planDown()) + (if (roomText.isNotEmpty()) "\n$roomText" else "")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Network test report")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(send, "Share report"))
    }
}
