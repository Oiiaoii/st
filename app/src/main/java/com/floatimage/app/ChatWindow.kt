package com.floatimage.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.min

/** Floating live-chat window. Drag the header to move it, drag the corner to resize it. */
object ChatWindow {
    private var root: FrameLayout? = null
    private var list: LinearLayout? = null
    private var head: LinearLayout? = null
    private var grip: TextView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var wm: WindowManager? = null
    private var land = false
    var hiddenForMe = false
        private set
    private val main = Handler(Looper.getMainLooper())
    private val palette = intArrayOf(
        Color.parseColor("#60A5FA"), Color.parseColor("#38BDF8"), Color.parseColor("#7DD3FC"),
        Color.parseColor("#A5B4FC"), Color.parseColor("#67E8F9"), Color.parseColor("#93C5FD")
    )


    private fun prefs(c: Context) = c.getSharedPreferences("fi", Context.MODE_PRIVATE)
    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun shown() = root != null

    private fun box(c: Context, color: String, r: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(c, r).toFloat()
    }

    private fun styleMsg(tv: TextView, st: Int, c: Context) {
        tv.background = when (st) { 0 -> box(c, "#66000000", 10); 1 -> box(c, "#33000000", 10); else -> null }
        tv.setShadowLayer(if (st == 2) 6f else 0f, 0f, 0f, Color.BLACK)
    }

    private fun saveSlot(c: Context) {
        val l = lp ?: return
        val k = if (land) "l" else "p"
        prefs(c).edit().putInt("chat_x_$k", l.x).putInt("chat_y_$k", l.y)
            .putInt("chat_w_$k", l.width).putInt("chat_h_$k", l.height).apply()
    }

    fun show(c: Context) {
        if (root != null) return
        val ctx = c.applicationContext
        val dm = ctx.resources.displayMetrics
        val pr = prefs(ctx)
        land = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val k = if (land) "l" else "p"
        val w = WindowManager.LayoutParams(
            pr.getInt("chat_w_$k", (dm.widthPixels * (if (land) 0.4f else 0.72f)).toInt()),
            pr.getInt("chat_h_$k", (dm.heightPixels * (if (land) 0.5f else 0.34f)).toInt()),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = pr.getInt("chat_x_$k", dp(ctx, 8))
            y = pr.getInt("chat_y_$k", (dm.heightPixels * (if (land) 0.25f else 0.5f)).toInt())
        }
        val manager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val l = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM
            setPadding(dp(ctx, 6), dp(ctx, 4), dp(ctx, 6), dp(ctx, 6))
        }
        val title = TextView(ctx).apply {
            text = "Chat"; setTextColor(Color.WHITE); textSize = 12f; typeface = Typeface.DEFAULT_BOLD
        }
        val close = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close); setColorFilter(Color.WHITE)
            setPadding(dp(ctx, 5), dp(ctx, 5), dp(ctx, 5), dp(ctx, 5))
            setOnClickListener { hide() }
        }
        val hd = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 10), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
            setBackgroundColor(Color.parseColor("#CC1A2A47"))
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(close, LinearLayout.LayoutParams(dp(ctx, 28), dp(ctx, 28)))
        }
        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(hd, LinearLayout.LayoutParams(-1, -2))
            addView(l, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val gp = TextView(ctx).apply {
            text = "◢"; setTextColor(Color.WHITE); textSize = 16f; gravity = Gravity.CENTER
        }
        val r = FrameLayout(ctx).apply {
            addView(inner, FrameLayout.LayoutParams(-1, -1))
            addView(gp, FrameLayout.LayoutParams(dp(ctx, 34), dp(ctx, 34), Gravity.BOTTOM or Gravity.END))
            clipToOutline = true
        }

        var lx = 0f; var ly = 0f
        hd.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.rawX; ly = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    w.x += (e.rawX - lx).toInt(); w.y += (e.rawY - ly).toInt()
                    lx = e.rawX; ly = e.rawY
                    try { manager.updateViewLayout(r, w) } catch (x: Exception) { }
                }
                MotionEvent.ACTION_UP -> saveSlot(ctx)
            }
            true
        }
        gp.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.rawX; ly = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    w.width = (w.width + (e.rawX - lx).toInt()).coerceIn(dp(ctx, 150), dm.widthPixels)
                    w.height = (w.height + (e.rawY - ly).toInt()).coerceIn(dp(ctx, 110), dm.heightPixels)
                    lx = e.rawX; ly = e.rawY
                    try { manager.updateViewLayout(r, w) } catch (x: Exception) { }
                }
                MotionEvent.ACTION_UP -> saveSlot(ctx)
            }
            true
        }
        root = r; list = l; head = hd; grip = gp; lp = w; wm = manager
        try { manager.addView(r, w) } catch (e: Exception) { root = null; return }
        r.visibility = if (hiddenForMe) View.INVISIBLE else View.VISIBLE
        restyle(ctx)
        LiveMonitor.ping()
    }

    fun hide() {
        LiveMonitor.stopFeed()
        try { root?.let { wm?.removeView(it) } } catch (e: Exception) { }
        root = null; list = null; head = null; grip = null; lp = null
        LiveMonitor.ping()
    }

    fun setHiddenForMe(b: Boolean) {
        hiddenForMe = b
        root?.visibility = if (b) View.INVISIBLE else View.VISIBLE
        LiveMonitor.ping()
    }

    fun applyLock(c: Context) {
        val r = root ?: return
        val l = lp ?: return
        val lock = prefs(c).getBoolean("chat_lock", false)
        l.flags = if (lock) l.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else l.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        head?.visibility = if (lock) View.GONE else View.VISIBLE
        grip?.visibility = if (lock) View.GONE else View.VISIBLE
        try { wm?.updateViewLayout(r, l) } catch (e: Exception) { }
    }

    fun restyle(c: Context) {
        val r = root ?: return
        val pr = prefs(c)
        val st = pr.getInt("chat_style", 0)
        r.alpha = pr.getInt("chat_op", 90) / 100f
        r.background = when (st) { 0 -> box(c, "#B30A1220", 16); 1 -> box(c, "#40FFFFFF", 16); else -> null }
        val ts = pr.getInt("chat_ts", 14).toFloat()
        val l = list
        if (l != null) {
            for (i in 0 until l.childCount) {
                val tv = l.getChildAt(i) as TextView
                tv.textSize = ts
                styleMsg(tv, st, c)
            }
        }
        applyLock(c)
    }

    /** Called from the service when the phone rotates. */
    fun onOrientation(c: Context, nowLand: Boolean) {
        val r = root ?: return
        val l = lp ?: return
        if (nowLand == land) return
        val ctx = c.applicationContext
        val dm = ctx.resources.displayMetrics
        saveSlot(ctx)
        val oldW = dm.heightPixels; val oldH = dm.widthPixels
        land = nowLand
        val k = if (land) "l" else "p"
        val pr = prefs(ctx)
        if (pr.contains("chat_x_$k")) {
            l.x = pr.getInt("chat_x_$k", l.x); l.y = pr.getInt("chat_y_$k", l.y)
            l.width = pr.getInt("chat_w_$k", l.width); l.height = pr.getInt("chat_h_$k", l.height)
        } else {
            l.x = l.x * dm.widthPixels / oldW; l.y = l.y * dm.heightPixels / oldH
            l.width = min(l.width, dm.widthPixels - dp(ctx, 16)); l.height = min(l.height, dm.heightPixels - dp(ctx, 40))
        }
        try { wm?.updateViewLayout(r, l) } catch (e: Exception) { }
    }

    private fun colorFor(name: String) = palette[abs(name.hashCode()) % palette.size]

    /** Safe to call from any thread. */
    fun add(name: String, text: String) {
        main.post {
            val l = list ?: return@post
            val c = l.context
            val pr = prefs(c)
            val sb = SpannableStringBuilder()
            sb.append(name)
            if (name.isNotEmpty()) {
                sb.setSpan(ForegroundColorSpan(colorFor(name)), 0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(Typeface.BOLD), 0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append("  ")
            }
            sb.append(text)
            val tv = TextView(c).apply {
                this.text = sb
                textSize = pr.getInt("chat_ts", 14).toFloat()
                setTextColor(Color.WHITE)
                setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4))
            }
            styleMsg(tv, pr.getInt("chat_style", 0), c)
            l.addView(tv, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(c, 3) })
            tv.alpha = 0f; tv.translationY = dp(c, 14).toFloat()
            tv.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start()
            val max = pr.getInt("chat_max", 8)
            while (l.childCount > max) l.removeViewAt(0)
        }
    }
}

/** A small card that pops up over any app when you go live. */
object LivePrompt {
    private var card: LinearLayout? = null
    private var wm: WindowManager? = null
    private val h = Handler(Looper.getMainLooper())

    fun dismiss() {
        h.removeCallbacksAndMessages(null)
        try { card?.let { wm?.removeView(it) } } catch (e: Exception) { }
        card = null
    }

    fun show(c: Context, platform: String, title: String) {
        dismiss()
        val ctx = c.applicationContext
        val dm = ctx.resources.displayMetrics
        fun dp(x: Int) = (x * dm.density).toInt()
        fun bg(color: String, r: Int) = GradientDrawable().apply { setColor(Color.parseColor(color)); cornerRadius = dp(r).toFloat() }
        fun btn(text: String, color: String, f: () -> Unit) = TextView(ctx).apply {
            this.text = text; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD; background = bg(color, 14)
            setPadding(dp(14), dp(10), dp(14), dp(10)); setOnClickListener { f() }
        }
        val row = LinearLayout(ctx).apply {
            addView(btn("Show chat", "#2F80FF") { dismiss(); LiveMonitor.openChat(ctx) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            addView(btn("Not now", "#1A2A47") { dismiss() }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val v = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; background = bg("#F0101B2F", 20)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(TextView(ctx).apply { text = "You are live on $platform"; setTextColor(Color.WHITE); textSize = 16f; typeface = Typeface.DEFAULT_BOLD })
            if (title.isNotEmpty()) addView(TextView(ctx).apply { text = title; setTextColor(Color.parseColor("#8FA6CC")); textSize = 12f })
            addView(TextView(ctx).apply {
                text = "Show a chat window over your screen?"; setTextColor(Color.parseColor("#8FA6CC")); textSize = 13f
                setPadding(0, dp(6), 0, dp(10))
            })
            addView(row)
        }
        val lp = WindowManager.LayoutParams(
            (dm.widthPixels * 0.9f).toInt(), -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(60) }
        val manager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try { manager.addView(v, lp) } catch (e: Exception) { return }
        wm = manager; card = v
        v.alpha = 0f; v.translationY = -dp(80).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator(2f)).start()
        h.postDelayed({ dismiss() }, 30000)
    }
}
