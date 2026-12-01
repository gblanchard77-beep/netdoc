package com.netdoc.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.netdoc.core.GaugeScale
import kotlin.math.min

/** A speedometer-style dial that shows live Mbps during the download and upload tests. */
class SpeedGauge(context: Context) : View(context) {

    private var label = "Download"
    private var value = 0.0
    private var scale = 50.0
    private var done = false

    private val density = resources.displayMetrics.density

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E0E3E8")
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = Color.parseColor("#212121")
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.parseColor("#546E7A")
    }

    /** Begin a new test phase: resets the needle and the dial scale. */
    fun start(newLabel: String) {
        label = newLabel
        value = 0.0
        scale = 50.0
        done = false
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
        val h = min((w * 0.72f).toInt(), (230 * density).toInt())
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val stroke = 16 * density
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        arc.color = if (done) Color.parseColor("#2E7D32") else Color.parseColor("#1565C0")

        // The dial is a 240-degree arc; its lowest points sit half a radius below center.
        val r = min((height - 2 * stroke) / 1.5f, width / 2f - stroke)
        val cx = width / 2f
        val cy = stroke + r
        val box = RectF(cx - r, cy - r, cx + r, cy + r)

        canvas.drawArc(box, 150f, 240f, false, track)
        val frac = (value / scale).coerceIn(0.0, 1.0).toFloat()
        if (frac > 0f) canvas.drawArc(box, 150f, 240f * frac, false, arc)

        number.textSize = r * 0.6f
        small.textSize = r * 0.2f
        canvas.drawText(label, cx, cy - r * 0.35f, small)
        val shown = if (value >= 100) "%.0f".format(value) else "%.1f".format(value)
        canvas.drawText(shown, cx, cy + r * 0.2f, number)
        canvas.drawText("Mbps", cx, cy + r * 0.52f, small)
    }
}
