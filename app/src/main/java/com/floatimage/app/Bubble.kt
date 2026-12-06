package com.floatimage.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.abs

/** Small draggable bubble that floats over any app and expands into quick controls. */
object Bubble {
    private var root: LinearLayout? = null
    private var handle: FrameLayout? = null
    private var panel: LinearLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var wm: WindowManager? = null
    private var expanded = false
    private var up = false
    private var panelH = 0

    fun show(c: Context) {
        if (root != null) return
        val ctx = c.applicationContext
        val dm = ctx.resources.displayMetrics
        fun dp(x: Int) = (x * dm.density).toInt()
        val w = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = w

        val pn = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(4), dp(3), dp(4))
            background = GradientDrawable().apply { setColor(Color.parseColor("#F0101B2F")); cornerRadius = dp(26).toFloat() }
            visibility = View.GONE
        }
        fun addBtn(icon: Int, f: () -> Unit) {
            val iv = ImageView(ctx).apply {
                setImageResource(icon); setColorFilter(Color.WHITE)
                setPadding(dp(11), dp(11), dp(11), dp(11))
                setOnClickListener { f() }
            }
            pn.addView(iv, LinearLayout.LayoutParams(dp(46), dp(46)))
        }
        addBtn(R.drawable.ic_eye) { Overlays.setHidden(!Overlays.hidden) }
        addBtn(R.drawable.ic_play) { Overlays.playAll(ctx) }
        addBtn(R.drawable.ic_next) { Scenes.next(ctx) }
        addBtn(R.drawable.ic_chat) {
            if (!ChatWindow.shown()) LiveMonitor.connectChat(ctx) else ChatWindow.setHiddenForMe(!ChatWindow.hiddenForMe)
        }
        addBtn(R.drawable.ic_party) { Particles.rain(ctx, Particles.KINDS.random()) }
        addBtn(R.drawable.ic_home) { ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        addBtn(R.drawable.ic_close) { ctx.stopService(Intent(ctx, OverlayService::class.java)) }
        panelH = 7 * dp(46) + dp(8)
        pn.layoutParams = LinearLayout.LayoutParams(dp(52), panelH)

        val hd = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#2F80FF"), Color.parseColor("#18B4FF"))).apply { shape = GradientDrawable.OVAL }
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_image); setColorFilter(Color.WHITE) },
                FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }

        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(hd); addView(pn)
        }
        val l = WindowManager.LayoutParams(
            -2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dm.widthPixels - dp(66); y = (dm.heightPixels * 0.28f).toInt() }

        var lx = 0f; var ly = 0f; var sx = 0f; var sy = 0f; var moved = false
        hd.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.rawX; ly = e.rawY; sx = lx; sy = ly; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > dp(8) || abs(e.rawY - sy) > dp(8)) moved = true
                    if (moved) {
                        l.x += (e.rawX - lx).toInt(); l.y += (e.rawY - ly).toInt()
                        try { w.updateViewLayout(r, l) } catch (x: Exception) { }
                    }
                    lx = e.rawX; ly = e.rawY
                }
                MotionEvent.ACTION_UP -> if (!moved) toggle()
            }
            true
        }
        root = r; handle = hd; panel = pn; lp = l
        try { w.addView(r, l) } catch (e: Exception) { root = null }
    }

    private fun toggle() {
        val r = root ?: return
        val l = lp ?: return
        val hd = handle ?: return
        val pn = panel ?: return
        val dm = r.resources.displayMetrics
        expanded = !expanded
        r.removeAllViews()
        if (expanded) {
            up = l.y > dm.heightPixels * 0.55f
            pn.visibility = View.VISIBLE
            if (up) { r.addView(pn); r.addView(hd); l.y -= panelH } else { r.addView(hd); r.addView(pn) }
        } else {
            if (up) l.y += panelH
            pn.visibility = View.GONE
            r.addView(hd); r.addView(pn)
        }
        try { wm?.updateViewLayout(r, l) } catch (e: Exception) { }
    }

    fun hide() {
        try { root?.let { wm?.removeView(it) } } catch (e: Exception) { }
        root = null; expanded = false; up = false
    }
}
