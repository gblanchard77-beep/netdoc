package com.netdoc.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

enum class Ic { GAUGE, WIFI, HOME, CLOCK, SHARE, BOLT, PLUS, DOWNLOAD, CHECK, WARN, BAD, INFO, SCAN, TRASH }

/** A small line icon drawn on a 24x24 grid, tinted with one color. No image assets needed. */
class IconView(context: Context, private val kind: Ic, private var tint: Int, sizeDp: Int) : View(context) {

    private val px = (sizeDp * resources.displayMetrics.density).toInt()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2f
    }

    fun setTint(c: Int) {
        tint = c
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(px, px)

    private fun poly(c: Canvas, close: Boolean, vararg pts: Float) {
        val path = Path()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            path.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        if (close) path.close()
        c.drawPath(path, p)
    }

    private fun dot(c: Canvas, x: Float, y: Float, r: Float) {
        p.style = Paint.Style.FILL
        c.drawCircle(x, y, r, p)
        p.style = Paint.Style.STROKE
    }

    override fun onDraw(c: Canvas) {
        val s = width / 24f
        c.save()
        c.scale(s, s)
        p.color = tint
        p.style = Paint.Style.STROKE
        when (kind) {
            Ic.GAUGE -> {
                c.drawArc(RectF(3f, 3f, 21f, 21f), 150f, 240f, false, p)
                c.drawLine(12f, 12f, 16.5f, 7.5f, p)
                dot(c, 12f, 12f, 1.6f)
            }
            Ic.WIFI -> {
                for (r in floatArrayOf(4.5f, 9f, 13.5f)) {
                    c.drawArc(RectF(12f - r, 19f - r, 12f + r, 19f + r), 225f, 90f, false, p)
                }
                dot(c, 12f, 19f, 1.6f)
            }
            Ic.HOME -> {
                poly(c, false, 3f, 11f, 12f, 3f, 21f, 11f)
                poly(c, false, 5.5f, 9.5f, 5.5f, 20f, 18.5f, 20f, 18.5f, 9.5f)
                poly(c, false, 10f, 20f, 10f, 14f, 14f, 14f, 14f, 20f)
            }
            Ic.CLOCK -> {
                c.drawCircle(12f, 12f, 9f, p)
                poly(c, false, 12f, 7f, 12f, 12f, 15.5f, 14f)
            }
            Ic.SHARE -> {
                c.drawCircle(18f, 5f, 2.6f, p)
                c.drawCircle(6f, 12f, 2.6f, p)
                c.drawCircle(18f, 19f, 2.6f, p)
                c.drawLine(8.3f, 10.8f, 15.7f, 6.2f, p)
                c.drawLine(8.3f, 13.2f, 15.7f, 17.8f, p)
            }
            Ic.BOLT -> poly(c, true, 13f, 2f, 5f, 13.5f, 11.5f, 13.5f, 10.5f, 22f, 19f, 10f, 12.5f, 10f)
            Ic.PLUS -> {
                c.drawLine(12f, 5f, 12f, 19f, p)
                c.drawLine(5f, 12f, 19f, 12f, p)
            }
            Ic.DOWNLOAD -> {
                c.drawLine(12f, 4f, 12f, 15f, p)
                poly(c, false, 7f, 10.5f, 12f, 15.5f, 17f, 10.5f)
                c.drawLine(5f, 20f, 19f, 20f, p)
            }
            Ic.CHECK -> {
                c.drawCircle(12f, 12f, 9f, p)
                poly(c, false, 7.5f, 12.5f, 10.7f, 15.5f, 16.5f, 9f)
            }
            Ic.WARN -> {
                poly(c, true, 12f, 3.5f, 21.5f, 20f, 2.5f, 20f)
                c.drawLine(12f, 9.5f, 12f, 14.5f, p)
                dot(c, 12f, 17.2f, 1.2f)
            }
            Ic.BAD -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawLine(8.5f, 8.5f, 15.5f, 15.5f, p)
                c.drawLine(15.5f, 8.5f, 8.5f, 15.5f, p)
            }
            Ic.INFO -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawLine(12f, 11f, 12f, 16.5f, p)
                dot(c, 12f, 7.8f, 1.2f)
            }
            Ic.SCAN -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawCircle(12f, 12f, 4f, p)
                c.drawLine(12f, 12f, 18.4f, 5.6f, p)
            }
            Ic.TRASH -> {
                poly(c, true, 6f, 7f, 18f, 7f, 17f, 20f, 7f, 20f)
                c.drawLine(4f, 7f, 20f, 7f, p)
                c.drawLine(9.5f, 4f, 14.5f, 4f, p)
            }
        }
        c.restore()
    }
}
