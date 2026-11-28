package com.vovafes.water_app_mobile.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/**
 * The progress ring, drawn once per update. RemoteViews cannot draw an arc, so
 * it goes in as a small bitmap: a track and the progress on top of it. The
 * percentage is plain text laid over it by the layout, so it follows the theme.
 * No glow and no gradient, like the rest of the app.
 */
object RingBitmap {
    private const val SKY = 0xFF0EA5E9.toInt()
    private const val EMERALD = 0xFF10B981.toInt()

    fun draw(c: Context, percent: Int): Bitmap {
        val density = c.resources.displayMetrics.density
        val size = (64 * density).toInt()
        val stroke = 6f * density

        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val box = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)

        // A translucent slate reads on both the light and the dark card; the
        // bitmap is drawn once and cannot know which one is showing later.
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = 0x4D94A3B8
        }
        canvas.drawOval(box, track)

        if (percent > 0) {
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                color = if (percent >= 100) EMERALD else SKY
            }
            canvas.drawArc(box, -90f, 360f * percent / 100f, false, arc)
        }
        return bmp
    }
}
