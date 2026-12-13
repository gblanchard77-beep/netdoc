package com.netdoc.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.View
import com.netdoc.core.GaugeScale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** A dark speedometer dial that shows live Mbps during the download and upload tests. */
class SpeedGauge(context: Context) : View(context) {

    private var label = "Download"
    private var value = 0.0
    private var shown = 0f      // smoothed value actually drawn, so the needle glides
    private var scale = 50.0
    private var done = false
    private var idleMode = true

    private val density = resources.displayMetrics.density
    private val cyan = Color.parseColor("#22D3EE")
    private val blue = Color.parseColor("#3B82F6")
    private val violet = Color.parseColor("#A78BFA")
    private val green = Color.parseColor("#34D399")
    private val grey = Color.parseColor("#8FA1C2")

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1E2A46")
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        color = Color.WHITE
    }
    private val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        letterSpacing = 0.18f
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = grey
    }

    /** Begin a new test phase: resets the needle and the dial scale. */
    fun start(newLabel: String) {
        label = newLabel
        value = 0.0
        shown = 0f
        scale = 50.0
        done = false
        idleMode = false
        invalidate()
    }

    /** Resting state before any test has run. */
    fun idle() {
        label = "Ready"
        value = 0.0
        shown = 0f
        scale = 100.0
        done = false
        idleMode = true
        invalidate()
    }

    /** Live reading while the test runs. */
    fun setValue(mbps: Double) {
        value = mbps.coerceAtLeast(0.0)
        scale = GaugeScale.scaleFor(value, scale)
        invalidate()
    }

    /** Final figure for this phase; the dial turns green. */
    fun finish(mbps: Double?) {
        if (mbps != null) setValue(mbps)
        done = true
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = min((w * 0.78f).toInt(), (250 * density).toInt())
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        // Glide toward the latest reading instead of jumping.
        val target = value.toFloat()
        if (abs(target - shown) > 0.05f) {
            shown += (target - shown) * 0.2f
            postInvalidateOnAnimation()
        } else {
            shown = target
        }

        val stroke = 18 * density
        track.strokeWidth = stroke
        arc.strokeWidth = stroke

        // The dial is a 240-degree arc; its lowest points sit half a radius below center.
        val r = min((height - 2.3f * stroke - 2 * density) / 1.5f, width / 2f - stroke)
        val cx = width / 2f
        val cy = stroke + r
        val box = RectF(cx - r, cy - r, cx + r, cy + r)

        // Gradient along the arc: cyan to blue for download, violet-leaning for upload, green once finished.
        val c1 = if (done) green else if (label == "Upload") violet else cyan
        val c2 = if (done) green else if (label == "Upload") Color.parseColor("#7C3AED") else blue
        val shader = SweepGradient(cx, cy, intArrayOf(c1, c2, c2), floatArrayOf(0f, 0.66f, 1f))
        shader.setLocalMatrix(Matrix().apply { postRotate(150f, cx, cy) })
        arc.shader = shader

        canvas.drawArc(box, 150f, 240f, false, track)
        val frac = (shown / scale).coerceIn(0.0, 1.0).toFloat()
        val sweep = 240f * frac
        if (sweep > 0.5f) canvas.drawArc(box, 150f, sweep, false, arc)

        // Glowing knob at the tip of the arc.
        val ang = Math.toRadians((150f + sweep).toDouble())
        val kx = cx + r * cos(ang).toFloat()
        val ky = cy + r * sin(ang).toFloat()
        glow.color = (c1 and 0x00FFFFFF) or 0x66000000
        canvas.drawCircle(kx, ky, stroke * 0.95f, glow)
        canvas.drawCircle(kx, ky, stroke * 0.42f, knob)

        number.textSize = r * 0.62f
        caption.textSize = r * 0.17f
        caption.color = c1
        small.textSize = r * 0.2f
        canvas.drawText(label.uppercase(), cx, cy - r * 0.38f, caption)
        val txt = if (idleMode) "—" else if (shown >= 100) "%.0f".format(shown) else "%.1f".format(shown)
        canvas.drawText(txt, cx, cy + r * 0.22f, number)
        canvas.drawText("Mbps", cx, cy + r * 0.55f, small)

        // Scale ends under the arc's two tips.
        small.textSize = r * 0.14f
        val ty = cy + r * 0.5f + stroke * 1.3f
        canvas.drawText("0", cx - r * 0.866f, ty, small)
        canvas.drawText("%.0f".format(scale), cx + r * 0.866f, ty, small)
    }
}
