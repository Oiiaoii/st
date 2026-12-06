package com.floatimage.app

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.max

/** Turns typed text into a transparent PNG bitmap so it floats like any other image. */
object TextRender {
    val FONTS = listOf("Bold", "Black", "Serif", "Mono", "Script")

    private fun tf(i: Int): Typeface = when (i) {
        0 -> Typeface.create("sans-serif", Typeface.BOLD)
        1 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
        2 -> Typeface.create("serif", Typeface.BOLD)
        3 -> Typeface.create("monospace", Typeface.BOLD)
        else -> Typeface.create("cursive", Typeface.BOLD)
    }

    fun render(text: String, font: Int, color: Int, outline: Boolean, glow: Boolean): Bitmap {
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.textSize = 150f
        tp.typeface = tf(font)
        val probe = StaticLayout.Builder.obtain(text, 0, text.length, tp, 1400)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        var wMax = 0f
        for (i in 0 until probe.lineCount) wMax = max(wMax, probe.getLineWidth(i))
        val tw = ceil(wMax).toInt() + 2
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, tw)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        val pad = 70
        val bmp = Bitmap.createBitmap(tw + pad * 2, layout.height + pad * 2, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.translate(pad.toFloat(), pad.toFloat())
        if (outline) {
            tp.style = Paint.Style.STROKE
            tp.strokeWidth = 24f
            tp.strokeJoin = Paint.Join.ROUND
            tp.color = if (Color.luminance(color) > 0.5f) Color.BLACK else Color.WHITE
            layout.draw(cv)
        }
        tp.style = Paint.Style.FILL
        tp.color = color
        if (glow) tp.setShadowLayer(40f, 0f, 0f, color)
        layout.draw(cv)
        return bmp
    }
}
