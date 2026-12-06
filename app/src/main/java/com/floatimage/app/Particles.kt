package com.floatimage.app

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import java.util.Random
import kotlin.math.*

/** Full-screen, touch-through overlay that draws bursts and rain of emoji / confetti. */
object Particles {
    private class P(
        var x: Float, var y: Float, var vx: Float, var vy: Float, var rot: Float, var vr: Float,
        var life: Float, val size: Float, val bmp: Bitmap?, val color: Int, val g: Float
    )

    val KINDS = listOf("confetti", "hearts", "stars", "money", "party", "snow")

    private val list = ArrayList<P>()
    private val cache = HashMap<String, Bitmap>()
    private val rnd = Random()
    private val h = Handler(Looper.getMainLooper())
    private var view: PView? = null
    private var wm: WindowManager? = null
    private var spawning = false
    private var sw = 1080
    private var sh = 1920
    private var dens = 3f
    private val colors = intArrayOf(
        Color.parseColor("#2F80FF"), Color.parseColor("#18B4FF"), Color.parseColor("#7DD3FC"),
        Color.parseColor("#FFFFFF"), Color.parseColor("#A5B4FC")
    )


    private fun emoji(e: String): Bitmap = cache.getOrPut(e) {
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 72f; textAlign = Paint.Align.CENTER }
        Canvas(b).drawText(e, 48f, 48f - (p.descent() + p.ascent()) / 2f, p)
        b
    }

    private fun make(kind: String, x: Float, y: Float, vx: Float, vy: Float, g: Float, life: Float) {
        val bmp: Bitmap?
        val col: Int
        when (kind) {
            "hearts" -> { bmp = emoji(listOf("❤️", "💖", "💗", "💕").random()); col = 0 }
            "stars" -> { bmp = emoji(listOf("⭐", "✨", "🌟").random()); col = 0 }
            "fire" -> { bmp = emoji(listOf("🔥", "✨").random()); col = 0 }
            "money" -> { bmp = emoji(listOf("💸", "💰", "🤑").random()); col = 0 }
            "snow" -> { bmp = emoji(listOf("❄️", "✨").random()); col = 0 }
            "party" -> { bmp = emoji(listOf("🎉", "🎊", "🥳").random()); col = 0 }
            else -> { bmp = null; col = colors[rnd.nextInt(colors.size)] }
        }
        val s = (16f + rnd.nextFloat() * 22f) * dens
        list.add(P(x, y, vx, vy, rnd.nextFloat() * 360f, (rnd.nextFloat() - .5f) * 500f, life, s, bmp, col, g))
    }

    fun burst(c: Context, x: Float, y: Float, kind: String) {
        ensure(c)
        val k = dens / 3f
        repeat(34) {
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val sp = (260f + rnd.nextFloat() * 620f) * k
            make(kind, x, y, cos(a) * sp, sin(a) * sp - 260f * k, 900f * k, 1.1f + rnd.nextFloat() * .8f)
        }
        view?.invalidate()
    }

    fun rain(c: Context, kind: String, ms: Long = 3500L) {
        ensure(c)
        spawning = true
        val end = SystemClock.uptimeMillis() + ms
        val k = dens / 3f
        val r = object : Runnable {
            override fun run() {
                if (SystemClock.uptimeMillis() < end) {
                    repeat(3) {
                        make(kind, rnd.nextFloat() * sw, -40f, (rnd.nextFloat() - .5f) * 140f,
                            (300f + rnd.nextFloat() * 500f) * k, 260f * k, 5f)
                    }
                    view?.invalidate()
                    h.postDelayed(this, 70)
                } else spawning = false
            }
        }
        h.post(r)
    }

    private fun ensure(c: Context) {
        if (view != null) return
        val ctx = c.applicationContext
        val dm = ctx.resources.displayMetrics
        sw = dm.widthPixels; sh = dm.heightPixels; dens = dm.density
        wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val v = PView(ctx)
        val lp = WindowManager.LayoutParams(
            -1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try { wm?.addView(v, lp); view = v } catch (e: Exception) { }
    }

    private fun detach() {
        try { view?.let { wm?.removeView(it) } } catch (e: Exception) { }
        view = null
    }

    fun clear() { list.clear(); spawning = false; detach() }

    private class PView(ctx: Context) : View(ctx) {
        private var last = 0L
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dst = RectF()

        override fun onDraw(c: Canvas) {
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.016f else min(0.05f, (now - last) / 1e9f)
            last = now
            val iter = Particles.list.iterator()
            while (iter.hasNext()) {
                val p = iter.next()
                p.vy += p.g * dt; p.x += p.vx * dt; p.y += p.vy * dt; p.rot += p.vr * dt; p.life -= dt
                if (p.life <= 0f || p.y > Particles.sh + 120f) { iter.remove(); continue }
                val a = if (p.life > .35f) 1f else p.life / .35f
                val s = p.size
                val bm = p.bmp
                c.save(); c.translate(p.x, p.y); c.rotate(p.rot)
                if (bm != null) {
                    paint.alpha = (a * 255).toInt()
                    dst.set(-s / 2f, -s / 2f, s / 2f, s / 2f)
                    c.drawBitmap(bm, null, dst, paint)
                } else {
                    paint.color = p.color; paint.alpha = (a * 255).toInt()
                    c.drawRect(-s / 2f, -s / 4f, s / 2f, s / 4f, paint)
                }
                c.restore()
            }
            if (Particles.list.isNotEmpty() || Particles.spawning) postInvalidateOnAnimation()
            else { last = 0L; post { Particles.detach() } }
        }
    }
}
