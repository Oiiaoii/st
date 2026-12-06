package com.floatimage.app

import android.animation.*
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.*
import android.view.animation.*
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import kotlin.math.*

object Overlays {
    class Item(val id: Int, val file: File, val dens: Float, val kind: String) {
        lateinit var root: FrameLayout
        lateinit var holder: FrameLayout
        lateinit var content: View
        lateinit var lp: WindowManager.LayoutParams
        var anim = "none"; var inFx = "fade"; var outFx = "fade"; var tap = "none"
        var alpha = 1f; var locked = false; var flip = 1f; var speed = 1f
        var delay = 0; var showSec = 0; var hideSec = 0
        var loop: ValueAnimator? = null
        var fx: ValueAnimator? = null
        var removing = false
        var waiting = false
        var tight = false          // locked: the window is shrunk to the visible picture (no transparent border)
        var layoutPending = false  // one window update per screen frame while dragging
        var hx = 0; var hy = 0
        var mp: MediaPlayer? = null
        var vw = 0; var vh = 0
        var sched: Runnable? = null
        var slotP: IntArray? = null
        var slotL: IntArray? = null
        val clear = Runnable { root.background = null }
        fun px() = if (fx?.isRunning == true) hx else lp.x
        fun py() = if (fx?.isRunning == true) hy else lp.y
    }

    class Preset(val name: String, val anim: String, val inFx: String, val outFx: String, val speed: Float, val tap: String)

    val ANIMS = listOf("none", "float", "pulse", "spin", "shake", "bounce", "wobble", "heartbeat", "flash",
        "orbit", "rainbow", "jelly", "swing", "tada", "breathe", "glitch", "sparkle", "wave",
        "levitate", "tilt3d", "flip3d", "rubber", "neon", "disco", "flicker", "dizzy")
    val INS = listOf("pop", "elastic", "zoom", "flip", "unfold", "stretch", "rise", "spin", "slide", "drop", "glitch", "fade")
    val OUTS = listOf("fade", "pop", "zoom", "flip", "unfold", "sink", "spin", "slide", "fall", "glitch")
    val TAPS = listOf("none", "pop", "shake", "spin", "hearts", "confetti", "stars", "fire", "money", "snow", "party")
    val PRESETS = listOf(
        Preset("Hype", "tada", "elastic", "zoom", 1.4f, "confetti"),
        Preset("Chill", "breathe", "fade", "fade", .7f, "hearts"),
        Preset("Neon", "rainbow", "flip", "flip", 1.2f, "stars"),
        Preset("Cute", "jelly", "pop", "pop", 1f, "hearts"),
        Preset("Chaos", "shake", "spin", "spin", 1.8f, "pop"),
        Preset("Elegant", "swing", "zoom", "fade", .8f, "stars"),
        Preset("Glitch", "glitch", "slide", "slide", 1.3f, "shake"),
        Preset("Fire", "heartbeat", "drop", "fall", 1.2f, "fire"),
        Preset("Disco", "disco", "stretch", "spin", 1.2f, "party"),
        Preset("Dream", "levitate", "unfold", "fade", .8f, "snow"),
        Preset("Retro", "flicker", "glitch", "glitch", 1f, "money"),
        Preset("3D", "tilt3d", "unfold", "unfold", 1f, "stars")
    )

    val items = mutableListOf<Item>()
    var sel: Item? = null
    var hidden = false
        private set
    var snap = false
    var landscape = false
    var autoLayout = true
    var onChange: (() -> Unit)? = null
    private var next = 1
    private val h = Handler(Looper.getMainLooper())

    private fun wm(c: Context) = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    /* ---------- create ---------- */
    fun add(c: Context, src: File, from: Item? = null, kind: String = from?.kind ?: "image", cfg: JSONObject? = null): Item {
        val ctx = c.applicationContext
        val dm = ctx.resources.displayMetrics
        val dir = File(ctx.filesDir, "stickers").apply { mkdirs() }
        val id = next++
        val f = File(dir, "s$id" + if (kind == "video") ".mp4" else "")
        src.copyTo(f, true)
        val item = Item(id, f, dm.density, kind)
        landscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val nOn = items.count { !it.removing }
        val sh = min(dm.widthPixels, dm.heightPixels)
        var size = cfg?.optInt("w", 0)?.takeIf { it > 0 } ?: from?.lp?.width ?: ((if (nOn == 0) 0.45f else 0.36f) * sh).toInt()
        var px: Int
        var py: Int
        var slotP: IntArray? = null
        var slotL: IntArray? = null
        if (cfg != null) {
            px = cfg.optInt("x", 60); py = cfg.optInt("y", 300)
            slotP = cfg.optJSONArray("p")?.let { a -> intArrayOf(a.optInt(0), a.optInt(1), a.optInt(2)) }
            slotL = cfg.optJSONArray("l")?.let { a -> intArrayOf(a.optInt(0), a.optInt(1), a.optInt(2)) }
            val cur = if (landscape) slotL else slotP
            if (cur != null) { px = cur[0]; py = cur[1]; size = cur[2] }
            else {
                val oth = if (landscape) slotP else slotL
                if (oth != null) {
                    px = oth[0] * dm.widthPixels / dm.heightPixels
                    py = oth[1] * dm.heightPixels / dm.widthPixels
                    size = oth[2]
                }
            }
        }
        else if (from != null) { px = from.px() + 50; py = from.py() + 50 }
        else {
            // every new image gets its own spot (3 columns, rows going down), so many images never hide each other
            px = 20 + (nOn % 3) * (sh * 0.30f).toInt()
            py = (dm.heightPixels * 0.18f).toInt() + ((nOn / 3) % 4) * (dm.heightPixels * 0.17f).toInt()
        }

        item.root = FrameLayout(ctx)
        item.holder = FrameLayout(ctx)
        item.content = if (kind == "video") TextureView(ctx) else ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        item.holder.addView(item.content, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        item.root.addView(item.holder, FrameLayout.LayoutParams(-1, -1))

        if (from != null) {
            item.anim = from.anim; item.inFx = from.inFx; item.outFx = from.outFx; item.tap = from.tap
            item.alpha = from.alpha; item.flip = from.flip; item.speed = from.speed
            item.delay = from.delay; item.showSec = from.showSec; item.hideSec = from.hideSec
            item.holder.rotation = from.holder.rotation
        }
        if (cfg != null) {
            item.anim = cfg.optString("anim", "none"); item.inFx = cfg.optString("in", "fade"); item.outFx = cfg.optString("out", "fade")
            item.tap = cfg.optString("tap", "none")
            item.alpha = cfg.optDouble("alpha", 1.0).toFloat(); item.flip = cfg.optDouble("flip", 1.0).toFloat()
            item.speed = cfg.optDouble("speed", 1.0).toFloat()
            item.delay = cfg.optInt("delay", 0); item.showSec = cfg.optInt("show", 0); item.hideSec = cfg.optInt("hide", 0)
            item.locked = cfg.optBoolean("locked", false)
            item.holder.rotation = cfg.optDouble("rot", 0.0).toFloat()
        }
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        item.lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = px; y = py
        }
        item.slotP = slotP; item.slotL = slotL
        item.holder.scaleX = item.flip
        if (kind == "video") setupVideo(item) else loadImage(item)
        pad(item)
        attachTouch(ctx, item)
        item.root.alpha = 0f
        wm(ctx).addView(item.root, item.lp)
        if (item.locked) setTight(ctx, item, true, false)
        items.add(item)
        setAnim(item, item.anim)
        select(item)
        play(ctx, item)
        return item
    }

    private fun loadImage(item: Item) {
        try {
            val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(item.file)) { dec, info, _ ->
                val m = max(info.size.width, info.size.height)
                if (m > 1200) dec.setTargetSampleSize(m / 1200 + 1)
            }
            (item.content as ImageView).setImageDrawable(d)
            if (d is AnimatedImageDrawable) { d.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; d.start() }
        } catch (e: Exception) { }
    }

    private fun setupVideo(item: Item) {
        val tv = item.content as TextureView
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                try {
                    val m = MediaPlayer()
                    m.setDataSource(item.file.path)
                    m.setSurface(Surface(st))
                    m.isLooping = true
                    m.setVolume(0f, 0f)
                    m.setOnPreparedListener { p -> item.vw = p.videoWidth; item.vh = p.videoHeight; fitVideo(item); p.start() }
                    m.prepareAsync()
                    item.mp = m
                } catch (e: Exception) { }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                try { item.mp?.release() } catch (e: Exception) { }
                item.mp = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    private fun fitVideo(item: Item) {
        if (item.kind != "video" || item.vw <= 0 || item.vh <= 0) return
        val side = item.lp.width - 2 * inset(item)
        val w: Int; val hh: Int
        if (item.vw >= item.vh) { w = side; hh = side * item.vh / item.vw } else { hh = side; w = side * item.vw / item.vh }
        item.content.layoutParams = FrameLayout.LayoutParams(w, hh, Gravity.CENTER)
    }

    /** Transparent border around the picture. A locked image has none: its window is exactly the picture. */
    private fun inset(item: Item) = if (item.tight) 0 else (item.lp.width * 0.16f).toInt()

    private fun pad(item: Item) {
        val q = inset(item)
        item.root.setPadding(q, q, q, q)
    }

    /** Position and size as if the image had its normal border, so saved layouts do not depend on the lock. */
    fun full(item: Item): IntArray {
        if (!item.tight) return intArrayOf(item.px(), item.py(), item.lp.width)
        val w = (item.lp.width / 0.68f).toInt()
        val q = (w * 0.16f).toInt()
        return intArrayOf(item.px() - q, item.py() - q, w)
    }

    /** Shrinks the window to the picture (lock) or gives the normal border back (unlock). The picture never moves. */
    fun setTight(ctx: Context, item: Item, on: Boolean, animate: Boolean = true) {
        if (item.tight == on || item.removing) return
        val l = item.lp
        val w0 = l.width; val x0 = l.x; val y0 = l.y
        val q0 = inset(item)
        val w1: Int; val q1: Int; val x1: Int; val y1: Int
        if (on) { q1 = 0; w1 = w0 - 2 * (w0 * 0.16f).toInt(); val k = (w0 * 0.16f).toInt(); x1 = x0 + k; y1 = y0 + k }
        else { w1 = (w0 / 0.68f).toInt(); q1 = (w1 * 0.16f).toInt(); x1 = x0 - q1; y1 = y0 - q1 }
        fun step(f: Float) {
            val w = (w0 + (w1 - w0) * f).toInt()
            val p = (q0 + (q1 - q0) * f).toInt()
            l.width = w; l.height = w
            l.x = (x0 + (x1 - x0) * f).toInt(); l.y = (y0 + (y1 - y0) * f).toInt()
            item.root.setPadding(p, p, p, p)
            try { wm(ctx).updateViewLayout(item.root, l) } catch (e: Exception) { }
        }
        fun finish() {
            item.tight = on
            step(1f)
            item.hx = l.x; item.hy = l.y
            pad(item); fitVideo(item)
            try { wm(ctx).updateViewLayout(item.root, l) } catch (e: Exception) { }
        }
        if (!animate || item.fx?.isRunning == true) { finish(); return }
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { step(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(an: Animator) { finish() } })
            start()
        }
    }

    fun select(item: Item?) {
        if (sel === item) return          // touching the same image again must not rebuild the whole menu
        sel = item
        onChange?.invoke()
    }

    fun resize(ctx: Context, item: Item, ns: Int) {
        val l = item.lp
        val s = ns.coerceIn(240, 2400)
        l.x -= (s - l.width) / 2
        l.y -= (s - l.height) / 2
        l.width = s; l.height = s
        pad(item); fitVideo(item)
        try { wm(ctx).updateViewLayout(item.root, l) } catch (e: Exception) { }
    }

    /* ---------- touch: drag, pinch, twist, tap, snap ---------- */
    private fun angle(e: MotionEvent) =
        Math.toDegrees(atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())).toFloat()

    private fun snapPos(ctx: Context, item: Item): Boolean {
        val dm = ctx.resources.displayMetrics
        val l = item.lp
        val pad = inset(item)
        val vis = l.width - 2 * pad
        val thr = (14 * dm.density).toInt()
        val m = (12 * dm.density).toInt()
        var hit = false
        val xs = intArrayOf(m, (dm.widthPixels - vis) / 2, dm.widthPixels - m - vis)
        for (t in xs) if (abs(l.x + pad - t) < thr) { l.x = t - pad; hit = true; break }
        val ys = intArrayOf(m, (dm.heightPixels - vis) / 2, dm.heightPixels - m - vis)
        for (t in ys) if (abs(l.y + pad - t) < thr) { l.y = t - pad; hit = true; break }
        return hit
    }

    private fun attachTouch(ctx: Context, item: Item) {
        val sd = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                resize(ctx, item, (item.lp.width * d.scaleFactor).toInt()); return true
            }
        })
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var taps = 0
        var downX = 0f; var downY = 0f
        var moved = false; var multi = false
        // a short pause after the last tap decides what the taps were: 1 = tap effect, 2 = close, 3 = lock
        val resolve = Runnable {
            val n = taps; taps = 0
            if (!item.removing) when {
                n >= 3 -> if (item.locked) unlockInPlace(ctx, item) else lockInPlace(ctx, item)
                n == 2 -> remove(ctx, item)
                n == 1 -> fireTap(ctx, item)
                else -> {}
            }
        }
        var lx = 0f; var ly = 0f; var fxp = 0f; var fyp = 0f
        var skip = false; var prev = Float.NaN; var wasSnap = false
        item.root.setOnTouchListener { _, e ->
            if (item.removing) return@setOnTouchListener true
            if (!item.locked) sd.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    h.removeCallbacks(resolve)
                    downX = e.rawX; downY = e.rawY; moved = false; multi = false
                    select(item); lx = e.rawX; ly = e.rawY; skip = false; prev = Float.NaN
                    fxp = item.lp.x.toFloat(); fyp = item.lp.y.toFloat()
                }
                MotionEvent.ACTION_POINTER_DOWN -> { multi = true; skip = true; prev = if (e.pointerCount == 2) angle(e) else Float.NaN }
                MotionEvent.ACTION_POINTER_UP -> { skip = true; prev = Float.NaN }
                MotionEvent.ACTION_UP -> {
                    if (!moved && !multi && e.eventTime - e.downTime < 450L) {
                        taps++
                        h.postDelayed(resolve, 250L)
                    } else taps = 0
                }
                MotionEvent.ACTION_CANCEL -> taps = 0
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop) moved = true
                    if (item.locked) {
                        // locked: no dragging, pinching or twisting
                    } else if (e.pointerCount == 2) {
                        val a = angle(e)
                        if (!prev.isNaN()) {
                            var d = a - prev
                            if (d > 180f) d -= 360f
                            if (d < -180f) d += 360f
                            item.holder.rotation += d
                        }
                        prev = a
                    } else if (e.pointerCount == 1 && !sd.isInProgress) {
                        if (skip) {
                            skip = false; fxp = item.lp.x.toFloat(); fyp = item.lp.y.toFloat()
                        } else {
                            fxp += e.rawX - lx; fyp += e.rawY - ly
                            item.lp.x = fxp.toInt(); item.lp.y = fyp.toInt()
                            val hit = if (snap) snapPos(ctx, item) else false
                            if (hit && !wasSnap) item.root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            wasSnap = hit
                            queueLayout(ctx, item)
                        }
                        lx = e.rawX; ly = e.rawY
                    }
                }
            }
            true
        }
    }

    /** At most one window update per screen frame: dragging stays smooth even when the finger reports faster than the screen. */
    private fun queueLayout(ctx: Context, item: Item) {
        if (item.layoutPending) return
        item.layoutPending = true
        Choreographer.getInstance().postFrameCallback {
            item.layoutPending = false
            if (!item.removing) try { wm(ctx).updateViewLayout(item.root, item.lp) } catch (x: Exception) { }
        }
    }

    fun place(ctx: Context, item: Item, gx: Int, gy: Int) {
        val dm = ctx.resources.displayMetrics
        val l = item.lp
        val pad = inset(item)
        val vis = l.width - 2 * pad
        val m = (16 * dm.density).toInt()
        val top = m + (24 * dm.density).toInt()
        val bottom = m + (40 * dm.density).toInt()
        val tx = (when (gx) { 0 -> m; 1 -> (dm.widthPixels - vis) / 2; else -> dm.widthPixels - m - vis }) - pad
        val ty = (when (gy) { 0 -> top; 1 -> (dm.heightPixels - vis) / 2; else -> dm.heightPixels - bottom - vis }) - pad
        val ax = l.x; val ay = l.y
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { an ->
                val f = an.animatedValue as Float
                l.x = (ax + (tx - ax) * f).toInt(); l.y = (ay + (ty - ay) * f).toInt()
                item.hx = l.x; item.hy = l.y
                try { wm(ctx).updateViewLayout(item.root, l) } catch (x: Exception) { }
            }
            start()
        }
    }

    fun fireTap(ctx: Context, item: Item) {
        val cx = item.lp.x + item.lp.width / 2f
        val cy = item.lp.y + item.lp.height / 2f
        when (item.tap) {
            "pop" -> item.root.animate().scaleX(1.3f).scaleY(1.3f).setDuration(110).withEndAction {
                item.root.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(4f)).start()
            }.start()
            "shake" -> ObjectAnimator.ofFloat(item.root, "rotation", 0f, -14f, 14f, -10f, 10f, 0f).setDuration(450).start()
            "spin" -> ObjectAnimator.ofFloat(item.root, "rotation", 0f, 360f).setDuration(650).start()
            "hearts", "confetti", "stars", "fire", "money", "snow", "party" -> Particles.burst(ctx, cx, cy, item.tap)
        }
    }

    /* ---------- enter / exit effects ---------- */
    private fun runFx(ctx: Context, item: Item, kind: String, enter: Boolean, end: () -> Unit) {
        val dm = ctx.resources.displayMetrics
        val l = item.lp
        val w = wm(ctx)
        val old = item.fx
        if (old != null && old.isRunning) { old.removeAllListeners(); old.cancel(); l.x = item.hx; l.y = item.hy }
        else { item.hx = l.x; item.hy = l.y }
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = when (kind) {
            "drop", "fall", "rise", "sink" -> 800L
            "elastic" -> 1000L
            "glitch" -> 520L
            else -> 600L
        }
        a.interpolator = when (kind) {
            "pop" -> if (enter) OvershootInterpolator(2f) else AccelerateInterpolator()
            "rise" -> if (enter) OvershootInterpolator(1.6f) else AccelerateInterpolator()
            "stretch" -> if (enter) OvershootInterpolator(3f) else AccelerateInterpolator()
            "drop" -> BounceInterpolator()
            "fall", "sink" -> AccelerateInterpolator()
            "glitch" -> LinearInterpolator()
            "elastic" -> TimeInterpolator { t ->
                if (t <= 0f) 0f else if (t >= 1f) 1f
                else (2.0.pow(-10.0 * t) * sin((t - 0.075) * (2.0 * PI) / 0.3) + 1.0).toFloat()
            }
            else -> DecelerateInterpolator()
        }
        fun step(p: Float) {
            val v = if (enter) p else 1f - p
            val r = item.root
            r.scaleX = 1f; r.scaleY = 1f; r.rotation = 0f; r.rotationY = 0f; r.rotationX = 0f; r.alpha = item.alpha; r.cameraDistance = 9000f * item.dens
            l.x = item.hx; l.y = item.hy
            when (kind) {
                "pop", "elastic" -> { r.scaleX = v; r.scaleY = v }
                "zoom" -> { val z = 1f + .8f * (1f - v); r.scaleX = z; r.scaleY = z; r.alpha = item.alpha * v.coerceIn(0f, 1f) }
                "flip" -> { r.rotationY = 90f * (1f - v); r.alpha = item.alpha * v.coerceIn(0f, 1f) }
                "fade" -> r.alpha = item.alpha * v.coerceIn(0f, 1f)
                "unfold" -> { r.rotationX = 90f * (1f - v); r.alpha = item.alpha * v.coerceIn(0f, 1f) }
                "stretch" -> { r.scaleX = v; r.scaleY = 1f + .4f * (1f - v) }
                "rise", "sink" -> l.y = (item.hy + (dm.heightPixels - item.hy) * (1f - v)).toInt()
                "glitch" -> {
                    val k = (p * 14f).toInt()
                    val vv = v.coerceIn(0f, 1f)
                    r.alpha = item.alpha * (if (k % 2 == 0) .15f + .85f * vv else .05f)
                    r.scaleX = 1f + (if (k % 3 == 0) .12f else 0f) * (1f - vv)
                }
                "spin" -> { r.rotation = -540f * (1f - v); r.scaleX = v; r.scaleY = v }
                "slide" -> l.x = if (enter) (dm.widthPixels + (item.hx - dm.widthPixels) * v).toInt()
                           else (item.hx + (-l.width - item.hx) * (1f - v)).toInt()
                "drop", "fall" -> l.y = if (enter) (-l.height + (item.hy + l.height) * v).toInt()
                           else (item.hy + (dm.heightPixels - item.hy) * (1f - v)).toInt()
            }
            try { w.updateViewLayout(r, l) } catch (x: Exception) { }
        }
        a.addUpdateListener { step(it.animatedValue as Float) }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(an: Animator) {
                if (enter) step(1f)
                else { l.x = item.hx; l.y = item.hy; try { w.updateViewLayout(item.root, l) } catch (x: Exception) { } }
                end()
            }
        })
        item.fx = a
        step(0f)
        a.start()
    }

    /* ---------- timing: delay, show for, repeat ---------- */
    private fun postTo(item: Item, ms: Long, f: () -> Unit) {
        val r = Runnable { item.sched = null; f() }
        item.sched = r
        h.postDelayed(r, ms)
    }

    fun cancelSchedule(item: Item) { item.sched?.let { h.removeCallbacks(it) }; item.sched = null }

    private fun enterNow(ctx: Context, item: Item) {
        if (item.removing) return
        item.waiting = false
        item.root.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        runFx(ctx, item, item.inFx, true) {
            if (item.showSec > 0) postTo(item, item.showSec * 1000L) { exitNow(ctx, item) }
        }
    }

    private fun exitNow(ctx: Context, item: Item) {
        if (item.removing) return
        runFx(ctx, item, item.outFx, false) {
            item.waiting = true
            item.root.visibility = View.INVISIBLE
            if (item.hideSec > 0) postTo(item, item.hideSec * 1000L) { enterNow(ctx, item) }
        }
    }

    fun play(ctx: Context, item: Item) {
        cancelSchedule(item)
        if (item.removing) return
        if (item.delay > 0) {
            item.waiting = true
            item.root.visibility = View.INVISIBLE
            postTo(item, item.delay * 1000L) { enterNow(ctx, item) }
        } else enterNow(ctx, item)
    }

    fun replay(ctx: Context, item: Item) = play(ctx, item)
    fun playAll(ctx: Context) { items.toList().forEach { play(ctx, it) } }
    fun stagger(ctx: Context, sec: Int) { items.forEachIndexed { i, item -> item.delay = i * sec }; playAll(ctx) }

    /* ---------- remove ---------- */
    private fun release(item: Item) {
        cancelSchedule(item); item.loop?.cancel()
        try { item.mp?.release() } catch (e: Exception) { }
        item.mp = null
    }

    fun remove(ctx: Context, item: Item) {
        if (item.removing) return
        item.removing = true
        release(item)
        item.root.visibility = View.VISIBLE
        runFx(ctx, item, item.outFx, false) {
            try { wm(ctx).removeView(item.root) } catch (e: Exception) { }
            items.remove(item); item.file.delete()
            if (sel === item) sel = items.lastOrNull()
            onChange?.invoke()
        }
    }

    fun removeAll(c: Context) {
        val w = wm(c.applicationContext)
        items.toList().forEach {
            release(it); it.fx?.removeAllListeners(); it.fx?.cancel()
            try { w.removeView(it.root) } catch (e: Exception) { }
            it.file.delete()
        }
        items.clear(); sel = null
        onChange?.invoke()
    }

    /* ---------- portrait / landscape layouts ---------- */
    fun saveSlot(item: Item) {
        val a = full(item)
        if (landscape) item.slotL = a else item.slotP = a
    }

    fun saveSlots() { items.forEach { saveSlot(it) } }

    private fun animateTo(ctx: Context, item: Item, tx: Int, ty: Int, tw: Int) {
        val dm = ctx.resources.displayMetrics
        val l = item.lp
        val ax = l.x; val ay = l.y; val aw = l.width
        val w2 = tw.coerceIn(240, 2400)
        val x2 = tx.coerceIn(-w2 / 3, dm.widthPixels - w2 * 2 / 3)
        val y2 = ty.coerceIn(-w2 / 3, dm.heightPixels - w2 * 2 / 3)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450; interpolator = DecelerateInterpolator(2f)
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(an: Animator) { if (item.locked && !item.removing) setTight(ctx, item, true, false) }
            })
            addUpdateListener { an ->
                val f = an.animatedValue as Float
                val w = (aw + (w2 - aw) * f).toInt()
                l.width = w; l.height = w
                l.x = (ax + (x2 - ax) * f).toInt(); l.y = (ay + (y2 - ay) * f).toInt()
                item.hx = l.x; item.hy = l.y
                pad(item); fitVideo(item)
                try { wm(ctx).updateViewLayout(item.root, l) } catch (x: Exception) { }
            }
            start()
        }
    }

    /** The phone rotated: remember where everything was and move it to where it belongs in the new orientation. */
    fun onOrientation(ctx: Context, land: Boolean) {
        if (land == landscape) return
        val dm = ctx.resources.displayMetrics
        val oldW = dm.heightPixels
        val oldH = dm.widthPixels
        items.forEach { saveSlot(it) }
        landscape = land
        if (!autoLayout) return
        items.toList().forEach { item ->
            if (item.tight) setTight(ctx, item, false, false)
            val slot = if (land) item.slotL else item.slotP
            if (slot != null) animateTo(ctx, item, slot[0], slot[1], slot[2])
            else animateTo(ctx, item, item.px() * dm.widthPixels / oldW, item.py() * dm.heightPixels / oldH, item.lp.width)
        }
    }

    /** Use the other orientation's layout here, scaled to this screen. */
    fun copyFromOther(ctx: Context) {
        val dm = ctx.resources.displayMetrics
        items.toList().forEach { item ->
            val src = if (landscape) item.slotP else item.slotL
            if (src != null) {
                if (item.tight) setTight(ctx, item, false, false)
                val tx = src[0] * dm.widthPixels / dm.heightPixels
                val ty = src[1] * dm.heightPixels / dm.widthPixels
                animateTo(ctx, item, tx, ty, src[2])
                if (landscape) item.slotL = intArrayOf(tx, ty, src[2]) else item.slotP = intArrayOf(tx, ty, src[2])
            }
        }
    }

    /** Triple tap: the image stays where it is. Its touch area becomes exactly the picture; it can no longer be dragged,
     *  pinched or twisted. Double tap still closes it and a triple tap unlocks it. Nothing is drawn over the picture. */
    fun lockInPlace(ctx: Context, item: Item) {
        if (item.removing || item.locked) return
        val pad = inset(item)
        val left = item.lp.x + pad; val top = item.lp.y + pad; val size = item.lp.width - 2 * pad
        setLock(ctx, item, true)
        item.root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        lockBadge(ctx, left, top, size, "\uD83D\uDD12  Locked")
    }

    fun unlockInPlace(ctx: Context, item: Item) {
        if (item.removing || !item.locked) return
        val left = item.lp.x; val top = item.lp.y; val size = item.lp.width
        setLock(ctx, item, false)
        item.root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        lockBadge(ctx, left, top, size, "\uD83D\uDD13  Unlocked")
    }

    /** Small "Locked" pill above (or below) the picture that fades in and out by itself. */
    private fun lockBadge(ctx: Context, left: Int, top: Int, size: Int, label: String) {
        val dm = ctx.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        val tv = TextView(ctx).apply {
            text = label
            setTextColor(Color.WHITE); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101B2F")); cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#552F80FF"))
            }
            alpha = 0f
        }
        tv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val bw = tv.measuredWidth; val bh = tv.measuredHeight
        val bx = (left + size / 2 - bw / 2).coerceIn(dp(8), max(dp(8), dm.widthPixels - bw - dp(8)))
        val above = top - bh - dp(10)
        val by = if (above >= dp(24)) above else (top + size + dp(10)).coerceAtMost(dm.heightPixels - bh - dp(24))
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = bx; y = by }
        val w = wm(ctx)
        try { w.addView(tv, lp) } catch (e: Exception) { return }
        tv.translationY = dp(6).toFloat()
        tv.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(DecelerateInterpolator(2f)).withEndAction {
            tv.animate().alpha(0f).setStartDelay(1100).setDuration(260).withEndAction {
                try { w.removeView(tv) } catch (e: Exception) { }
            }.start()
        }.start()
    }

    /* ---------- misc controls ---------- */
    fun setLock(ctx: Context, item: Item, on: Boolean) {
        item.locked = on
        setTight(ctx, item, on, false)      // at once, no resizing animation: the picture is never scaled or redrawn soft
        select(item)
    }

    fun front(ctx: Context, item: Item) {
        try { wm(ctx).removeView(item.root); wm(ctx).addView(item.root, item.lp) } catch (e: Exception) { }
        items.remove(item); items.add(item)
    }

    fun setHidden(b: Boolean) {
        hidden = b
        items.forEach { it.root.visibility = if (b || it.waiting) View.INVISIBLE else View.VISIBLE }
        onChange?.invoke()
    }

    fun applyPreset(ctx: Context, item: Item, p: Preset) {
        item.inFx = p.inFx; item.outFx = p.outFx; item.speed = p.speed; item.tap = p.tap
        setAnim(item, p.anim)
        play(ctx, item)
    }

    fun randomize(ctx: Context, item: Item) {
        item.inFx = INS.random(); item.outFx = OUTS.random()
        item.speed = (0.6f + kotlin.random.Random.nextFloat() * 1.4f)
        item.tap = TAPS.random()
        setAnim(item, ANIMS.filter { it != "none" }.random())
        play(ctx, item)
    }

    /* ---------- looping animations ---------- */
    private fun hue(deg: Float): ColorMatrixColorFilter {
        val r = Math.toRadians(deg.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
        return ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            .213f + c * .787f - s * .213f, .715f - c * .715f - s * .715f, .072f - c * .072f + s * .928f, 0f, 0f,
            .213f - c * .213f + s * .143f, .715f + c * .285f + s * .140f, .072f - c * .072f - s * .283f, 0f, 0f,
            .213f - c * .213f - s * .787f, .715f - c * .715f + s * .715f, .072f + c * .928f + s * .072f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f)))
    }

    private fun bright(s: Float) = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
        s, 0f, 0f, 0f, 0f,  0f, s, 0f, 0f, 0f,  0f, 0f, s, 0f, 0f,  0f, 0f, 0f, 1f, 0f)))

    private fun filter(item: Item, cf: ColorFilter?) {
        val v = item.content
        if (v is ImageView) { if (cf == null) v.clearColorFilter() else v.setColorFilter(cf) }
        else if (v is TextureView) { v.setLayerPaint(if (cf == null) null else Paint().apply { colorFilter = cf }) }
    }

    fun setAnim(item: Item, name: String) {
        item.anim = name
        item.loop?.cancel()
        val v = item.content
        v.translationX = 0f; v.translationY = 0f; v.rotation = 0f; v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
        v.rotationX = 0f; v.rotationY = 0f; v.cameraDistance = 9000f * item.dens
        filter(item, null)
        if (name == "none") return
        val dur = when (name) {
            "float" -> 2600L; "pulse" -> 1200L; "spin" -> 4000L; "shake" -> 600L; "bounce" -> 900L
            "wobble" -> 1600L; "heartbeat" -> 1200L; "flash" -> 1000L; "orbit" -> 3000L
            "rainbow" -> 3500L; "swing" -> 2200L; "tada" -> 1800L; "breathe" -> 3200L
            "glitch" -> 1500L; "sparkle" -> 1400L; "wave" -> 2400L; "levitate" -> 4200L; "tilt3d" -> 3000L
            "flip3d" -> 3200L; "rubber" -> 1500L; "neon" -> 1600L; "disco" -> 1400L; "flicker" -> 900L
            "dizzy" -> 2600L; else -> 800L
        }
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = (dur / item.speed).toLong().coerceAtLeast(150L)
        a.repeatCount = ValueAnimator.INFINITE
        a.repeatMode = ValueAnimator.RESTART
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            val t = it.animatedValue as Float
            val ph = (2.0 * PI * t).toFloat()
            val d = min(14f * item.dens, item.lp.width * 0.12f)
            when (name) {
                "float" -> { v.translationY = -d * sin(ph); v.rotation = 2.5f * sin(ph + 1f) }
                "pulse" -> { val s = 1f + .12f * (1f - cos(ph)) / 2f; v.scaleX = s; v.scaleY = s }
                "spin" -> v.rotation = 360f * t
                "shake" -> v.translationX = d * .5f * sin(ph * 6f)
                "bounce" -> {
                    val b = abs(sin(ph / 2f)); val q = (1f - b).pow(6)
                    v.translationY = -d * 1.2f * b; v.scaleY = 1f - .15f * q; v.scaleX = 1f + .15f * q
                }
                "wobble" -> v.rotation = 10f * sin(ph)
                "heartbeat" -> { val k = max(0f, sin(ph * 2f)); val s = 1f + .18f * k * k; v.scaleX = s; v.scaleY = s }
                "flash" -> v.alpha = .6f + .4f * cos(ph)
                "orbit" -> { v.translationX = d * cos(ph); v.translationY = d * sin(ph) }
                "rainbow" -> filter(item, hue(360f * t))
                "swing" -> { v.rotation = 12f * sin(ph); v.translationX = d * .7f * sin(ph) }
                "tada" -> if (t < .5f) {
                    val k = t / .5f; val s = 1f + .12f * sin(PI.toFloat() * k)
                    v.scaleX = s; v.scaleY = s; v.rotation = 6f * sin(PI.toFloat() * 6f * k) * (1f - k)
                } else { v.scaleX = 1f; v.scaleY = 1f; v.rotation = 0f }
                "breathe" -> { val s = 1f + .06f * (1f - cos(ph)); v.scaleX = s; v.scaleY = s; v.alpha = .8f + .1f * (1f - cos(ph)) }
                "glitch" -> if (t % .25f < .04f) {
                    v.translationX = (kotlin.random.Random.nextFloat() - .5f) * d * 1.2f
                    filter(item, hue(kotlin.random.Random.nextFloat() * 70f))
                } else { v.translationX = 0f; filter(item, null) }
                "sparkle" -> { val s = 1f + .08f * sin(ph * 2f); v.scaleX = s; v.scaleY = s; v.alpha = .75f + .25f * abs(sin(ph * 3f)); v.rotation = 6f * sin(ph) }
                "wave" -> { v.rotation = 7f * sin(ph); v.translationY = -d * .5f * sin(ph * 2f); v.translationX = d * .4f * sin(ph) }
                "levitate" -> {
                    v.translationY = -d * .8f * sin(ph)
                    val q = 1f + .03f * sin(ph * 2f); v.scaleX = q; v.scaleY = q
                    v.rotation = 1.5f * sin(ph * .5f + 1f)
                }
                "tilt3d" -> { v.rotationY = 28f * sin(ph); v.rotationX = 16f * sin(ph + 1.6f) }
                "flip3d" -> v.rotationY = 360f * t
                "rubber" -> if (t < .6f) {
                    val k = t / .6f; val o = sin(k * 6f * PI.toFloat()) * (1f - k)
                    v.scaleX = 1f + .3f * o; v.scaleY = 1f - .3f * o
                } else { v.scaleX = 1f; v.scaleY = 1f }
                "neon" -> {
                    val b = 1f + .55f * (1f - cos(ph)) / 2f
                    filter(item, bright(b)); v.alpha = .88f + .12f * (1f - cos(ph)) / 2f
                    val q = 1f + .04f * (1f - cos(ph)) / 2f; v.scaleX = q; v.scaleY = q
                }
                "disco" -> {
                    filter(item, hue(720f * t))
                    val q = 1f + .1f * max(0f, sin(ph * 4f)); v.scaleX = q; v.scaleY = q
                    v.rotation = 5f * sin(ph * 2f)
                }
                "flicker" -> {
                    v.alpha = if (t % .2f < .03f) .25f else if (t % .5f < .06f) .6f else 1f
                    v.scaleX = 1f + .02f * sin(ph * 9f); v.scaleY = v.scaleX
                }
                "dizzy" -> {
                    v.translationX = d * .6f * cos(ph); v.translationY = d * .6f * sin(ph)
                    v.rotation = 18f * sin(ph * 2f)
                }
                "jelly" -> { v.scaleX = 1f + .1f * sin(ph); v.scaleY = 1f - .1f * sin(ph) }
            }
        }
        item.loop = a
        a.start()
    }
}
