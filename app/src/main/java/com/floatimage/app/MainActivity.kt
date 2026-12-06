package com.floatimage.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import java.io.File

/**
 * Main menu. Five tabs: Home (add things), Edit (position/size), Animate (motion + timing),
 * Scenes (save/load/share) and Tools (live helpers).
 */
class MainActivity : Activity() {
    // ---- theme ----
    private val BG = Color.parseColor("#070B14")
    private val CARD = Color.parseColor("#0F1729")
    private val CARD2 = Color.parseColor("#17233B")
    private val BORDER = Color.parseColor("#1E2C4B")
    private val ACCENT = Color.parseColor("#2F80FF")
    private val ACCENT2 = Color.parseColor("#18B4FF")
    private val MUTED = Color.parseColor("#8FA6CC")

    private val DELAYS = listOf(0, 1, 2, 3, 5, 10, 30)
    private val SHOWS = listOf(0, 3, 5, 10, 30)
    private val HIDES = listOf(0, 5, 10, 30, 60, 120)

    private val prefs by lazy { getSharedPreferences("fi", MODE_PRIVATE) }

    // ---- views we need to refresh ----
    private lateinit var status: TextView
    private lateinit var thumbs: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var pageHost: FrameLayout
    private lateinit var sizeBar: SeekBar
    private lateinit var opBar: SeekBar
    private lateinit var rotBar: SeekBar
    private lateinit var speedBar: SeekBar
    private lateinit var lockTile: Tile
    private lateinit var hideTile: Tile
    private lateinit var snapTile: Tile
    private lateinit var animChips: Chips
    private lateinit var inChips: Chips
    private lateinit var outChips: Chips
    private lateinit var tapChips: Chips
    private lateinit var delayChips: Chips
    private lateinit var showChips: Chips
    private lateinit var hideChips: Chips
    private lateinit var presetChips: Chips
    private lateinit var sceneHolder: LinearLayout
    private lateinit var ytStatus: TextView
    private lateinit var watchStatus: TextView
    private lateinit var layoutLabel: TextView
    private lateinit var watchTile: Tile
    private lateinit var autoChatTile: Tile
    private lateinit var autoLayoutTile: Tile
    private lateinit var chatTile: Tile
    private lateinit var hideChatTile: Tile
    private lateinit var lockChatTile: Tile
    private lateinit var chatOpBar: SeekBar
    private lateinit var chatTsBar: SeekBar
    private lateinit var chatStyleChips: Chips
    private lateinit var chatLinesChips: Chips
    private var sceneChips: Chips? = null
    private lateinit var makerBar: LinearLayout
    private lateinit var makerText: TextView
    private var selScene: String? = null
    private var pendingExport: String? = null
    private val pages = mutableListOf<View>()
    private val navIcons = mutableListOf<ImageView>()
    private val navLabels = mutableListOf<TextView>()
    private val navItems = mutableListOf<View>()
    private val cache = HashMap<Int, Bitmap>()

    // ---- small helpers ----
    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    private fun rr(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    private fun surface(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); setStroke(dp(1), BORDER)
    }
    private fun grad(r: Int) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(ACCENT, ACCENT2))
        .apply { cornerRadius = dp(r).toFloat() }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun pressFx(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(.93f).scaleY(.93f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(OvershootInterpolator(3f)).start()
            }
            false
        }
    }

    private inner class Tile(icon: Int, label: String, f: () -> Unit) {
        val iv = ImageView(this@MainActivity).apply { setImageResource(icon); setColorFilter(Color.WHITE); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        val tv = TextView(this@MainActivity).apply { text = label; textSize = 11.5f; setTextColor(Color.parseColor("#DCE7FF")); gravity = Gravity.CENTER }
        val view = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = surface(CARD2, 18); setPadding(dp(4), dp(12), dp(4), dp(11))
            addView(FrameLayout(this@MainActivity).apply {
                background = GradientDrawable().apply { setColor(Color.parseColor("#262F80FF")); shape = GradientDrawable.OVAL }
                addView(iv, FrameLayout.LayoutParams(dp(40), dp(40)))
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(tv, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            setOnClickListener { f() }
        }
        init { pressFx(view) }
        fun set(icon: Int, label: String) { iv.setImageResource(icon); tv.text = label }
    }

    private inner class Chips(labels: List<String>, onPick: (Int) -> Unit) {
        val views = mutableListOf<TextView>()
        val scroll = HorizontalScrollView(this@MainActivity).apply { isHorizontalScrollBarEnabled = false }
        private var shown = -1
        init {
            val row = LinearLayout(this@MainActivity)
            labels.forEachIndexed { i, l ->
                val tv = TextView(this@MainActivity).apply {
                    text = l.replaceFirstChar { it.uppercase() }; textSize = 13f
                    setPadding(dp(14), dp(8), dp(14), dp(8))
                    setOnClickListener { onPick(i) }
                }
                pressFx(tv); views.add(tv)
                row.addView(tv, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            }
            scroll.addView(row); mark(-1)
        }
        fun mark(sel: Int) {
            views.forEachIndexed { i, tv ->
                if (i == sel) { tv.background = grad(20); tv.setTextColor(Color.WHITE) }
                else { tv.background = surface(CARD2, 20); tv.setTextColor(MUTED) }
            }
            if (sel >= 0 && sel < views.size && sel != shown) {
                val tv = views[sel]
                tv.animate().scaleX(1.14f).scaleY(1.14f).setDuration(110).withEndAction {
                    tv.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(OvershootInterpolator(3f)).start()
                }.start()
            }
            shown = sel
        }
    }

    private fun label(t: String, sz: Float = 13f, c: Int = MUTED, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sz; setTextColor(c); setPadding(0, dp(8), 0, dp(6))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun card(title: String, vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = surface(CARD, 24); setPadding(dp(18), dp(14), dp(18), dp(18))
        elevation = dp(2).toFloat()
        // small accent bar in front of every section title
        addView(LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(View(this@MainActivity).apply { background = grad(3) }, LinearLayout.LayoutParams(dp(4), dp(16)).apply { marginEnd = dp(10) })
            addView(label(title, 15f, Color.WHITE, true))
        })
        v.forEach { addView(it) }
    }

    private fun tileRow(vararg t: Tile) = LinearLayout(this).apply {
        t.forEach { addView(it.view, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }) }
    }

    private fun seek(max: Int, onUser: (Int) -> Unit, onStop: () -> Unit = {}) = SeekBar(this).apply {
        this.max = max
        progressTintList = ColorStateList.valueOf(ACCENT)
        thumbTintList = ColorStateList.valueOf(ACCENT)
        progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#2A3F63"))
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) onUser(p) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { onStop() }
        })
    }

    private fun newPage() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(4), dp(12), dp(24))
    }

    private fun LinearLayout.put(v: View) {
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }

    private fun cur(): Overlays.Item? {
        val s = Overlays.sel
        if (s == null) toast("Add or tap a floating item first")
        return s
    }

    // ---- build the screen ----
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = BG
        window.navigationBarColor = CARD
        window.statusBarColor = BG
        Overlays.snap = prefs.getBoolean("snap", false)
        val ctx = applicationContext

        // top bar
        status = TextView(this).apply { textSize = 12.5f; setTextColor(MUTED) }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = surface(CARD, 24); setPadding(dp(12), dp(10), dp(16), dp(10))
            addView(FrameLayout(this@MainActivity).apply {
                background = grad(16)
                addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.ic_launcher_fg) }, FrameLayout.LayoutParams(dp(46), dp(46)))
            }, LinearLayout.LayoutParams(dp(46), dp(46)))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                addView(TextView(this@MainActivity).apply { text = "Float Image"; textSize = 20f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD })
                addView(status)
            })
        }

        // scene maker bar (only shows while making or editing a scene)
        makerText = TextView(this).apply { textSize = 12f; setTextColor(Color.WHITE) }
        fun mbtn(t: String, f: () -> Unit): TextView {
            val b = TextView(this).apply {
                text = t; textSize = 13f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                background = rr(Color.parseColor("#33FFFFFF"), 12); setPadding(dp(8), dp(10), dp(8), dp(10))
                setOnClickListener { f() }
            }
            pressFx(b)
            return b
        }
        makerBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = grad(18)
            setPadding(dp(14), dp(10), dp(14), dp(10)); visibility = View.GONE
            addView(makerText)
            addView(LinearLayout(this@MainActivity).apply {
                addView(mbtn("Add photo") { pickMedia() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
                addView(mbtn("Save") { finishMake() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
                addView(mbtn("Cancel") { cancelMake() }, LinearLayout.LayoutParams(0, -2, 1f))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        // selector strip (always visible)
        thumbs = LinearLayout(this)
        val strip = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; setPadding(dp(12), dp(4), dp(12), dp(4)); addView(thumbs)
        }

        // ===== Home =====
        val home = newPage()
        val addBtn = LinearLayout(this).apply {
            gravity = Gravity.CENTER; background = grad(22); setPadding(0, dp(18), 0, dp(18)); elevation = dp(4).toFloat()
            addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.ic_image); setColorFilter(Color.WHITE) }, LinearLayout.LayoutParams(dp(24), dp(24)))
            addView(TextView(this@MainActivity).apply {
                text = "Add image, GIF or video"; textSize = 17f; setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD; setPadding(dp(10), 0, 0, 0)
            })
            setOnClickListener { pickMedia() }
        }
        pressFx(addBtn)
        home.put(addBtn)
        home.put(tileRow(
            Tile(R.drawable.ic_text, "Add text") { textDialog() },
            Tile(R.drawable.ic_shield, "Allow overlay") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            Tile(R.drawable.ic_home, "Go live") { moveTaskToBack(true) },
            Tile(R.drawable.ic_close, "Stop all") {
                Overlays.removeAll(ctx); Particles.clear(); stopService(Intent(this, OverlayService::class.java))
            }
        ))
        val em = LinearLayout(this)
        listOf("❤️", "🔥", "💙", "😂", "👑", "💎", "🎉", "👀", "✨", "🚀").forEach { e ->
            val tv = TextView(this).apply {
                text = e; textSize = 26f; gravity = Gravity.CENTER; background = rr(CARD2, 26)
                setOnClickListener { if (ready()) addEmoji(e) }
            }
            pressFx(tv)
            em.addView(tv, LinearLayout.LayoutParams(dp(54), dp(54)).apply { marginEnd = dp(8) })
        }
        home.put(card("Quick stickers", HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(em) }))
        home.put(label("Step 1: Allow overlay. Step 2: add things. Step 3: tap Go live and open your streaming app.", 12f))

        // ===== Edit =====
        val edit = newPage()
        lockTile = Tile(R.drawable.ic_lock, "Lock") { cur()?.let { Overlays.setLock(ctx, it, !it.locked); refresh() } }
        edit.put(card("Edit selected",
            tileRow(
                Tile(R.drawable.ic_flip, "Flip") { cur()?.let { it.flip *= -1f; it.holder.animate().scaleX(it.flip).setDuration(220).start() } },
                Tile(R.drawable.ic_copy, "Copy") { cur()?.let { Overlays.add(ctx, it.file, it) } },
                Tile(R.drawable.ic_front, "Front") { cur()?.let { Overlays.front(ctx, it) } },
                lockTile
            ),
            tileRow(
                Tile(R.drawable.ic_play, "Replay") { cur()?.let { Overlays.replay(ctx, it) } },
                Tile(R.drawable.ic_reset, "Reset") {
                    cur()?.let {
                        it.holder.rotation = 0f; it.flip = 1f; it.holder.scaleX = 1f
                        it.alpha = 1f; it.root.alpha = 1f; it.speed = 1f
                        Overlays.resize(ctx, it, (resources.displayMetrics.widthPixels * 0.45f).toInt())
                        Overlays.setAnim(it, it.anim); refresh()
                    }
                },
                Tile(R.drawable.ic_trash, "Delete") { cur()?.let { Overlays.remove(ctx, it) } }
            ).apply { setPadding(0, dp(6), 0, 0) }
        ))
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val arrows = listOf("↖", "↑", "↗", "←", "●", "→", "↙", "↓", "↘")
        for (r in 0..2) {
            val row = LinearLayout(this)
            for (cc in 0..2) {
                val tv = TextView(this).apply {
                    text = arrows[r * 3 + cc]; textSize = 20f; gravity = Gravity.CENTER
                    setTextColor(Color.WHITE); background = rr(CARD2, 14)
                    setOnClickListener { cur()?.let { Overlays.place(ctx, it, cc, r) } }
                }
                pressFx(tv)
                row.addView(tv, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6); bottomMargin = dp(6) })
            }
            grid.addView(row)
        }
        edit.put(card("Place on screen", grid))
        sizeBar = seek(100, { p -> Overlays.sel?.let { Overlays.resize(ctx, it, 240 + (p * 17.6f).toInt()) } })
        opBar = seek(90, { p -> Overlays.sel?.let { it.alpha = (p + 10) / 100f; it.root.alpha = it.alpha } })
        rotBar = seek(360, { p -> Overlays.sel?.let { it.holder.rotation = (p - 180).toFloat() } })
        edit.put(card("Look", label("Size"), sizeBar, label("Opacity"), opBar, label("Rotation"), rotBar))

        // ===== Animate =====
        val anim = newPage()
        presetChips = Chips(Overlays.PRESETS.map { it.name }) { i ->
            cur()?.let { Overlays.applyPreset(ctx, it, Overlays.PRESETS[i]); refresh() }
        }
        anim.put(card("Presets", presetChips.scroll,
            tileRow(
                Tile(R.drawable.ic_shuffle, "Random") { cur()?.let { Overlays.randomize(ctx, it); refresh() } },
                Tile(R.drawable.ic_shuffle, "Random all") { Overlays.items.toList().forEach { Overlays.randomize(ctx, it) }; refresh() }
            ).apply { setPadding(0, dp(10), 0, 0) }
        ))
        animChips = Chips(Overlays.ANIMS) { i -> cur()?.let { Overlays.setAnim(it, Overlays.ANIMS[i]); refresh() } }
        speedBar = seek(30, { p -> Overlays.sel?.let { it.speed = .25f + p * .075f } }, { Overlays.sel?.let { Overlays.setAnim(it, it.anim) } })
        anim.put(card("Looping animation", animChips.scroll, label("Speed"), speedBar))
        inChips = Chips(Overlays.INS) { i -> cur()?.let { it.inFx = Overlays.INS[i]; Overlays.replay(ctx, it); refresh() } }
        outChips = Chips(Overlays.OUTS) { i -> cur()?.let { it.outFx = Overlays.OUTS[i]; refresh(); toast("Plays when it leaves") } }
        anim.put(card("Enter and exit effects", label("Enter"), inChips.scroll, label("Exit"), outChips.scroll))
        tapChips = Chips(Overlays.TAPS) { i ->
            cur()?.let { it.tap = Overlays.TAPS[i]; if (it.tap != "none") Overlays.fireTap(ctx, it); refresh() }
        }
        anim.put(card("When you tap it", tapChips.scroll))
        delayChips = Chips(DELAYS.map { if (it == 0) "None" else "${it}s" }) { i -> cur()?.let { it.delay = DELAYS[i]; Overlays.play(ctx, it); refresh() } }
        showChips = Chips(SHOWS.map { if (it == 0) "Stay" else "${it}s" }) { i -> cur()?.let { it.showSec = SHOWS[i]; Overlays.play(ctx, it); refresh() } }
        hideChips = Chips(HIDES.map { if (it == 0) "Never" else "${it}s" }) { i -> cur()?.let { it.hideSec = HIDES[i]; Overlays.play(ctx, it); refresh() } }
        anim.put(card("Timing", label("Start after"), delayChips.scroll, label("Stay on screen for"), showChips.scroll,
            label("Come back after"), hideChips.scroll))

        // ===== Scenes =====
        val scn = newPage()
        sceneHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scn.put(bigBtn("Want to make your scene?", R.drawable.ic_add) { askMake() })
        scn.put(card("Saved scenes", sceneHolder,
            LinearLayout(this).apply {
                setPadding(0, dp(10), 0, 0)
                addView(bigBtn("Summon Scene", R.drawable.ic_play) { summon() }, LinearLayout.LayoutParams(0, -2, 2f).apply { marginEnd = dp(8) })
                addView(bigBtn("Edit", R.drawable.ic_edit, false) { editScene() }, LinearLayout.LayoutParams(0, -2, 1f))
            },
            tileRow(
                Tile(R.drawable.ic_save, "Save current") { saveDialog() },
                Tile(R.drawable.ic_trash, "Delete") {
                    val n = selScene
                    if (n != null) { Scenes.delete(ctx, n); selScene = null; rebuildScenes(); toast("Deleted $n") }
                },
                Tile(R.drawable.ic_export, "Export file") {
                    val n = selScene
                    if (n == null) toast("Pick a scene first") else {
                        pendingExport = n
                        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "$n.zip"), 11)
                    }
                },
                Tile(R.drawable.ic_import, "Import file") {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 12)
                }
            ).apply { setPadding(0, dp(10), 0, 0) }
        ))
        scn.put(label("A scene remembers every image, position, size, animation and timer. Use Summon Scene to bring one back.", 12f))
        layoutLabel = label("", 12f)
        autoLayoutTile = Tile(R.drawable.ic_flip, "Auto") {
            val on = !prefs.getBoolean("auto_layout", true)
            prefs.edit().putBoolean("auto_layout", on).apply()
            Overlays.autoLayout = on
            refresh()
        }
        scn.put(card("Portrait and landscape layouts", layoutLabel,
            tileRow(
                Tile(R.drawable.ic_save, "Save layout") {
                    Overlays.saveSlots()
                    toast("Saved for " + (if (isLand()) "landscape" else "portrait"))
                },
                Tile(R.drawable.ic_reset, "Copy from other") { Overlays.copyFromOther(ctx); toast("Copied") },
                autoLayoutTile
            )
        ))


        // ===== Live =====
        val live = newPage()
        ytStatus = label("", 12f)
        live.put(card("YouTube", ytStatus,
            tileRow(
                Tile(R.drawable.ic_login, "Log in") { ytLogin() },
                Tile(R.drawable.ic_close, "Log out") { YouTube.logout(ctx); toast("Logged out"); refresh() },
                Tile(R.drawable.ic_edit, "API keys") { ytSetupDialog() }
            )
        ))
        live.put(card("TikTok (experimental)",
            label("TikTok has no official way for apps to log in or read chat. Enter your username and the app will try to tell when you are live. TikTok chat cannot be shown.", 12f),
            tileRow(
                Tile(R.drawable.ic_edit, "Username") { ttDialog() },
                Tile(R.drawable.ic_play, "Check now") { LiveMonitor.checkNow(ctx) }
            )
        ))
        watchStatus = label("", 12f)
        watchTile = Tile(R.drawable.ic_eye, "Watch live") {
            val on = !prefs.getBoolean("watch", false)
            prefs.edit().putBoolean("watch", on).apply()
            if (on) { if (ready()) LiveMonitor.start(ctx) } else LiveMonitor.stop()
            refresh()
        }
        autoChatTile = Tile(R.drawable.ic_chat, "Auto chat") {
            prefs.edit().putBoolean("chat_auto", !prefs.getBoolean("chat_auto", false)).apply()
            refresh()
        }
        live.put(card("Live watcher", watchStatus,
            tileRow(watchTile, autoChatTile, Tile(R.drawable.ic_play, "Check now") { LiveMonitor.checkNow(ctx) })
        ))
        chatTile = Tile(R.drawable.ic_chat, "Show chat") {
            if (ChatWindow.shown()) ChatWindow.hide() else if (ready()) LiveMonitor.connectChat(ctx)
        }
        hideChatTile = Tile(R.drawable.ic_eye, "Hide from me") { ChatWindow.setHiddenForMe(!ChatWindow.hiddenForMe) }
        lockChatTile = Tile(R.drawable.ic_lock, "Lock") {
            prefs.edit().putBoolean("chat_lock", !prefs.getBoolean("chat_lock", false)).apply()
            ChatWindow.applyLock(ctx); refresh()
        }
        chatOpBar = seek(80, { p -> prefs.edit().putInt("chat_op", p + 20).apply(); ChatWindow.restyle(ctx) })
        chatTsBar = seek(14, { p -> prefs.edit().putInt("chat_ts", p + 10).apply(); ChatWindow.restyle(ctx) })
        chatStyleChips = Chips(listOf("Dark", "Glass", "Clear")) { i ->
            prefs.edit().putInt("chat_style", i).apply(); ChatWindow.restyle(ctx); refresh()
        }
        chatLinesChips = Chips(listOf("4", "6", "8", "12")) { i ->
            prefs.edit().putInt("chat_max", listOf(4, 6, 8, 12)[i]).apply(); refresh()
        }
        live.put(card("Chat window",
            tileRow(
                chatTile, hideChatTile, lockChatTile,
                Tile(R.drawable.ic_play, "Test") {
                    if (ready()) {
                        if (!ChatWindow.shown()) ChatWindow.show(ctx)
                        ChatWindow.add("Viewer", "Hello from the chat!")
                    }
                }
            ),
            label("Opacity"), chatOpBar, label("Text size"), chatTsBar,
            label("Style"), chatStyleChips.scroll, label("Messages shown"), chatLinesChips.scroll
        ))
        live.put(label("Drag the chat header to move it and the corner to resize it. Viewers only see it if your stream captures your screen, and anything hidden from you is hidden from that capture too, because you and the stream see the same screen.", 12f))

        // ===== Tools =====
        val tools = newPage()
        hideTile = Tile(R.drawable.ic_eye, "Hide all") { Overlays.setHidden(!Overlays.hidden) }
        snapTile = Tile(R.drawable.ic_snap, "Snap") {
            Overlays.snap = !Overlays.snap
            prefs.edit().putBoolean("snap", Overlays.snap).apply()
            refresh()
        }
        tools.put(card("Live tools",
            tileRow(hideTile, snapTile,
                Tile(R.drawable.ic_party, "Party") { if (ready()) Particles.rain(ctx, Particles.KINDS.random()) }),
            tileRow(
                Tile(R.drawable.ic_play, "Play all") { Overlays.playAll(ctx) },
                Tile(R.drawable.ic_stagger, "Stagger") { Overlays.stagger(ctx, 1); refresh() }
            ).apply { setPadding(0, dp(6), 0, 0) }
        ))
        tools.put(label("Images: drag to move, pinch to resize, twist with two fingers to rotate, DOUBLE TAP to close, TRIPLE TAP to lock it in place (triple tap again to unlock). Snap: images click to screen edges and the center while you drag. Stagger: makes images appear one after another.", 12f))

        pages.addAll(listOf(home, edit, anim, scn, live, tools))

        // bottom navigation
        val nav = LinearLayout(this).apply { background = GradientDrawable().apply { setColor(CARD); setStroke(dp(1), BORDER) }; setPadding(dp(6), dp(8), dp(6), dp(8)) }
        listOf(R.drawable.ic_home to "Home", R.drawable.ic_edit to "Edit", R.drawable.ic_shuffle to "Animate",
            R.drawable.ic_folder to "Scenes", R.drawable.ic_chat to "Live", R.drawable.ic_snap to "Tools").forEachIndexed { i, d ->
            val iv = ImageView(this).apply { setImageResource(d.first) }
            val tv = TextView(this).apply { text = d.second; textSize = 11f; gravity = Gravity.CENTER }
            navIcons.add(iv); navLabels.add(tv)
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(7), 0, dp(6))
                addView(iv, LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(tv)
                setOnClickListener { showPage(i) }
            }
            pressFx(item); navItems.add(item)
            nav.addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(2); marginEnd = dp(2) })
        }

        pageHost = FrameLayout(this)
        scroll = ScrollView(this).apply { addView(pageHost) }
        val rootV = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(0, dp(26), 0, 0)
            addView(topBar, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(8), dp(12), dp(4)) })
            addView(makerBar, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), 0, dp(12), dp(6)) })
            addView(strip)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(nav, LinearLayout.LayoutParams(-1, -2))
        }
        setContentView(rootV)
        rebuildScenes()
        showPage(0)
    }

    private fun showPage(i: Int) {
        pageHost.removeAllViews()
        val p = pages[i]
        pageHost.addView(p)
        p.alpha = 0f; p.translationY = dp(18).toFloat()
        p.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start()
        scroll.scrollTo(0, 0)
        navIcons.forEachIndexed { k, iv -> iv.setColorFilter(if (k == i) ACCENT else MUTED) }
        navLabels.forEachIndexed { k, tv -> tv.setTextColor(if (k == i) Color.WHITE else MUTED) }
        navItems.forEachIndexed { k, v -> v.background = if (k == i) rr(Color.parseColor("#1B2E55"), 16) else null }
    }

    // ---- permission + service ----
    private fun ready(): Boolean {
        if (!Settings.canDrawOverlays(this)) {
            toast("Allow display over other apps first")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return false
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        startForegroundService(Intent(this, OverlayService::class.java))
        return true
    }

    // ---- adding things ----
    private fun addEmoji(e: String) {
        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 380f; textAlign = Paint.Align.CENTER }
        Canvas(bmp).drawText(e, 256f, 256f - (paint.descent() + paint.ascent()) / 2f, paint)
        val f = File(cacheDir, "emoji.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Overlays.add(applicationContext, f)
    }

    private fun textDialog() {
        if (!ready()) return
        var font = 1
        var color = Color.WHITE
        var outline = true
        var glow = false
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val et = EditText(this).apply {
            setText("LIVE NOW"); setTextColor(Color.WHITE); hint = "Type your text"; setHintTextColor(MUTED)
        }
        box.addView(et)
        box.addView(label("Font"))
        lateinit var fc: Chips
        fc = Chips(TextRender.FONTS) { i -> font = i; fc.mark(i) }
        fc.mark(font)
        box.addView(fc.scroll)
        box.addView(label("Color"))
        val cols = listOf("#FFFFFF", "#2F80FF", "#5FD4FF", "#FFD84D", "#7CFF8B", "#FF3B30", "#111111").map { Color.parseColor(it) }
        val dots = mutableListOf<View>()
        val dotRow = LinearLayout(this)
        cols.forEachIndexed { i, cc ->
            val v = View(this)
            v.setOnClickListener {
                color = cc
                dots.forEachIndexed { j, dv ->
                    dv.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(cols[j])
                        setStroke(if (j == i) dp(3) else dp(1), if (j == i) ACCENT else MUTED)
                    }
                }
            }
            dots.add(v)
            dotRow.addView(v, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        }
        dots[0].performClick()
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(dotRow) })
        box.addView(CheckBox(this).apply {
            text = "Outline"; isChecked = true; setTextColor(Color.WHITE)
            setOnCheckedChangeListener { _, c -> outline = c }
        })
        box.addView(CheckBox(this).apply {
            text = "Glow"; setTextColor(Color.WHITE)
            setOnCheckedChangeListener { _, c -> glow = c }
        })
        AlertDialog.Builder(this).setTitle("Add text").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Add") { _, _ ->
                val t = et.text.toString().ifBlank { "Hello" }
                val bmp = TextRender.render(t, font, color, outline, glow)
                val f = File(cacheDir, "text.png")
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Overlays.add(applicationContext, f)
            }.setNegativeButton("Cancel", null).show()
    }

    // ---- scenes ----
    private fun rebuildScenes() {
        sceneHolder.removeAllViews()
        val names = Scenes.names(this)
        if (names.isEmpty()) {
            sceneChips = null
            sceneHolder.addView(label("No saved scenes yet. Set things up, then tap Save.", 12f))
            return
        }
        val s = selScene
        if (s == null || !names.contains(s)) selScene = names.first()
        val labels = names.map { n ->
            val t = Scenes.tag(this, n)
            if (t.isEmpty()) n else "$n  ($t)"
        }
        val c = Chips(labels) { i -> selScene = names[i]; sceneChips?.mark(i) }
        c.mark(names.indexOf(selScene))
        sceneChips = c
        sceneHolder.addView(c.scroll)
    }

    private fun saveDialog() {
        if (Overlays.items.isEmpty()) { toast("Add something first"); return }
        val et = EditText(this).apply {
            setText(selScene ?: "Scene ${Scenes.names(this@MainActivity).size + 1}")
            setTextColor(Color.WHITE); setSingleLine()
        }
        AlertDialog.Builder(this).setTitle("Save scene").setView(et)
            .setPositiveButton("Save") { _, _ ->
                selScene = Scenes.save(this, et.text.toString())
                rebuildScenes(); toast("Saved")
            }.setNegativeButton("Cancel", null).show()
    }

    private fun addPicked(uris: List<Uri>) {
        var added = 0
        for (u in uris) {
            try {
                val kind = if ((contentResolver.getType(u) ?: "").startsWith("video")) "video" else "image"
                val tmp = File(cacheDir, "pick.tmp")
                contentResolver.openInputStream(u)?.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
                Overlays.add(applicationContext, tmp, null, kind, null)
                added++
            } catch (e: Exception) { toast("Could not read one of the files") }
        }
        if (added > 1) toast("Added $added")
    }

    private fun mediaPerms(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO")
        else arrayOf("android.permission.READ_EXTERNAL_STORAGE")

    private fun hasMedia(): Boolean {
        if (mediaPerms().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) return true
        // Android 14: the user may have allowed only some photos, the gallery then shows those
        return Build.VERSION.SDK_INT >= 34 && checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 31) {
            if (hasMedia()) GalleryPicker.show(this) { addPicked(it) }
            else { toast("Allow photo access to use the gallery"); systemPicker() }
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (res != RESULT_OK || data == null) return
        when (req) {
            7 -> {
                val uris = data.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(data.data)
                addPicked(uris)
            }
            11 -> {
                val n = pendingExport
                val u = data.data
                if (n != null && u != null) {
                    try { contentResolver.openOutputStream(u)?.use { Scenes.exportZip(this, n, it) }; toast("Exported") }
                    catch (e: Exception) { toast("Export failed") }
                }
            }
            12 -> {
                val u = data.data
                if (u != null) {
                    try {
                        val n = contentResolver.openInputStream(u)?.use { Scenes.importZip(this, it) }
                        if (n != null) { selScene = n; rebuildScenes(); toast("Imported $n") } else toast("Not a scene file")
                    } catch (e: Exception) { toast("Import failed") }
                }
            }
        }
    }

    // ---- scene maker, summon and edit ----
    private fun bigBtn(title: String, icon: Int, filled: Boolean = true, f: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        background = if (filled) grad(16) else rr(CARD2, 16)
        setPadding(dp(8), dp(14), dp(8), dp(14))
        addView(ImageView(this@MainActivity).apply { setImageResource(icon); setColorFilter(Color.WHITE) }, LinearLayout.LayoutParams(dp(22), dp(22)))
        addView(TextView(this@MainActivity).apply {
            this.text = title; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD; setPadding(dp(8), 0, 0, 0)
        })
        setOnClickListener { f() }
        pressFx(this)
    }

    /** Opens the phone's GALLERY (the system photo picker, or the Gallery / Photos app), never the Files browser. */
    private fun pickMedia() {
        if (!ready()) return
        if (hasMedia()) GalleryPicker.show(this) { addPicked(it) }
        else requestPermissions(mediaPerms(), 31)
    }

    /** Only used when photo access is refused: the system picker. */
    private fun systemPicker() {
        val tries = ArrayList<Intent>()
        // Android's own gallery picker: photos, GIFs and videos, many at once
        if (Build.VERSION.SDK_INT >= 33) {
            tries.add(Intent(android.provider.MediaStore.ACTION_PICK_IMAGES)
                .putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, android.provider.MediaStore.getPickImagesMaxLimit()))
        } else {
            tries.add(Intent("android.provider.action.PICK_IMAGES").putExtra("android.provider.extra.PICK_IMAGES_MAX", 50))
        }
        // older phones: the Gallery / Photos app
        tries.add(Intent(Intent.ACTION_PICK).setType("image/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true))
        for (i in tries) {
            try { startActivityForResult(i, 7); return } catch (e: Exception) { }
        }
        toast("No gallery app found on this phone")
    }

    private fun lockOrientation(land: Boolean) {
        requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    private fun updateMaker() {
        val m = SceneMaker.mode
        makerBar.visibility = if (m == 0) View.GONE else View.VISIBLE
        if (m == 1) makerText.text = "Making a " + (if (SceneMaker.land) "landscape" else "portrait") +
            " scene. Tap Add photo, drag each one to its spot, then tap Save."
        if (m == 2) makerText.text = "Editing \"" + SceneMaker.name + "\". Move, add or remove photos, then tap Save."
    }

    private fun askMake() {
        AlertDialog.Builder(this).setTitle("Want to make your scene?")
            .setMessage("I will walk you through it: pick portrait or landscape, choose your photos, drag each one to its spot, then save. Anything floating right now will be cleared.")
            .setPositiveButton("Yes") { _, _ -> askOrientation() }
            .setNegativeButton("No", null).show()
    }

    private fun askOrientation() {
        AlertDialog.Builder(this).setTitle("Portrait or landscape?")
            .setItems(arrayOf("Portrait (phone upright)", "Landscape (phone sideways)")) { _, which -> startMake(which == 1) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun startMake(land: Boolean) {
        if (!ready()) return
        Overlays.removeAll(applicationContext)
        SceneMaker.mode = 1; SceneMaker.land = land; SceneMaker.name = ""
        lockOrientation(land)
        updateMaker()
        toast("Tap Add photo, then drag each one where you want it")
    }

    private fun finishMake() {
        if (Overlays.items.isEmpty()) { toast("Add at least one photo first"); return }
        if (SceneMaker.mode == 2) { commitMake(SceneMaker.name); return }
        val et = EditText(this).apply {
            setText("Scene ${Scenes.names(this@MainActivity).size + 1}")
            setTextColor(Color.WHITE); setSingleLine()
        }
        AlertDialog.Builder(this).setTitle("Name your scene").setView(et)
            .setPositiveButton("Save") { _, _ -> commitMake(et.text.toString()) }
            .setNegativeButton("Back", null).show()
    }

    /** Saves every spot, stores the scene, then lets all photos leave the screen. */
    private fun commitMake(name: String) {
        val ctx = applicationContext
        val saved = Scenes.save(ctx, name)
        Overlays.items.toList().forEach { Overlays.remove(ctx, it) }
        SceneMaker.mode = 0
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        selScene = saved
        rebuildScenes(); updateMaker()
        toast("Scene saved. Tap Summon Scene to bring it back.")
    }

    private fun cancelMake() {
        Overlays.items.toList().forEach { Overlays.remove(applicationContext, it) }
        SceneMaker.mode = 0
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        updateMaker()
        toast("Cancelled")
    }

    private fun summon() {
        val n = selScene
        if (n == null) { toast("Pick a scene first"); return }
        if (!ready()) return
        if (Scenes.load(applicationContext, n)) toast("Summoned $n") else toast("Could not open that scene")
    }

    private fun editScene() {
        val n = selScene
        if (n == null) { toast("Pick a scene first"); return }
        if (!ready()) return
        if (!Scenes.load(applicationContext, n)) { toast("Could not open that scene"); return }
        SceneMaker.mode = 2; SceneMaker.name = n; SceneMaker.land = isLand()
        updateMaker()
        toast("Move things where you want them, then tap Save")
    }

    // ---- live accounts ----
    private fun isLand() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun ytSetupDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        box.addView(label("In Google Cloud Console: turn on YouTube Data API v3, then create an OAuth client of type \"TVs and Limited Input devices\". Paste its Client ID and Client secret here. Full steps are in the README.", 12f))
        val id = EditText(this).apply {
            hint = "Client ID"; setText(YouTube.clientId(this@MainActivity)); setTextColor(Color.WHITE); setHintTextColor(MUTED); setSingleLine()
        }
        val sec = EditText(this).apply {
            hint = "Client secret"; setText(YouTube.clientSecret(this@MainActivity)); setTextColor(Color.WHITE); setHintTextColor(MUTED); setSingleLine()
        }
        box.addView(id); box.addView(sec)
        AlertDialog.Builder(this).setTitle("YouTube API keys").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                YouTube.setClient(this, id.text.toString(), sec.text.toString()); refresh()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun ttDialog() {
        val et = EditText(this).apply {
            hint = "TikTok username"; setText(TikTok.user(this@MainActivity)); setTextColor(Color.WHITE); setHintTextColor(MUTED); setSingleLine()
        }
        AlertDialog.Builder(this).setTitle("TikTok username").setView(et)
            .setPositiveButton("Save") { _, _ -> TikTok.setUser(this, et.text.toString()); toast("Saved"); refresh() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun ytLogin() {
        if (YouTube.clientId(this).isEmpty() || YouTube.clientSecret(this).isEmpty()) { ytSetupDialog(); return }
        toast("Contacting Google...")
        val app = applicationContext
        Thread {
            val d = YouTube.startDevice(app)
            runOnUiThread {
                if (d == null) toast("Could not start login. Check your Client ID and internet.") else showCodeDialog(d)
            }
        }.start()
    }

    private fun showCodeDialog(d: YouTube.DeviceCode) {
        var active = true
        val app = applicationContext
        val dlg = AlertDialog.Builder(this).setTitle("Log in with Google")
            .setMessage("1. Tap Open page\n2. Enter this code:\n\n${d.user}\n\n3. Approve access, then come back here.")
            .setPositiveButton("Open page", null)
            .setNeutralButton("Copy code", null)
            .setNegativeButton("Cancel") { _, _ -> active = false }
            .setOnCancelListener { active = false }
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)))
        }
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", d.user))
            toast("Code copied")
        }
        Thread {
            var wait = d.interval * 1000L
            val end = System.currentTimeMillis() + d.expires * 1000L
            while (active && System.currentTimeMillis() < end) {
                try { Thread.sleep(wait) } catch (e: InterruptedException) { }
                if (!active) break
                when (YouTube.pollDevice(app, d)) {
                    "ok" -> {
                        runOnUiThread { dlg.dismiss(); toast("Connected to YouTube"); refresh() }
                        return@Thread
                    }
                    "slow" -> wait += 5000L
                    "denied", "expired" -> {
                        runOnUiThread { dlg.dismiss(); toast("Login was not completed") }
                        return@Thread
                    }
                }
            }
        }.start()
    }

    // ---- refresh everything from the selected item ----
    private fun thumb(f: File): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 220) })
    } catch (e: Exception) { null }

    private fun refresh() {
        val n = Overlays.items.size
        status.text = if (n == 0) "Nothing floating yet" else "$n floating. Tap one below to edit it"
        thumbs.removeAllViews()
        Overlays.items.forEach { it0 ->
            val bmp = cache.getOrPut(it0.id) {
                (if (it0.kind == "image") thumb(it0.file) else null) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }
            val iv = ImageView(this).apply {
                setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP
                background = if (Overlays.sel === it0) grad(16) else surface(CARD2, 16)
                setPadding(dp(3), dp(3), dp(3), dp(3))
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(16).toFloat()) }
                }
                clipToOutline = true
                setOnClickListener { Overlays.select(it0) }
            }
            pressFx(iv)
            thumbs.addView(iv, LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginEnd = dp(8) })
        }
        val s = Overlays.sel
        animChips.mark(if (s == null) -1 else Overlays.ANIMS.indexOf(s.anim))
        inChips.mark(if (s == null) -1 else Overlays.INS.indexOf(s.inFx))
        outChips.mark(if (s == null) -1 else Overlays.OUTS.indexOf(s.outFx))
        tapChips.mark(if (s == null) -1 else Overlays.TAPS.indexOf(s.tap))
        delayChips.mark(if (s == null) -1 else DELAYS.indexOf(s.delay))
        showChips.mark(if (s == null) -1 else SHOWS.indexOf(s.showSec))
        hideChips.mark(if (s == null) -1 else HIDES.indexOf(s.hideSec))
        presetChips.mark(-1)
        if (s != null) {
            sizeBar.progress = ((s.lp.width - 240) / 17.6f).toInt().coerceIn(0, 100)
            opBar.progress = (s.alpha * 100f - 10f).toInt().coerceIn(0, 90)
            var r = ((s.holder.rotation % 360f) + 360f) % 360f
            if (r > 180f) r -= 360f
            rotBar.progress = (r + 180f).toInt().coerceIn(0, 360)
            speedBar.progress = ((s.speed - .25f) / .075f).toInt().coerceIn(0, 30)
            if (s.locked) lockTile.set(R.drawable.ic_unlock, "Unlock") else lockTile.set(R.drawable.ic_lock, "Lock")
        }
        hideTile.tv.text = if (Overlays.hidden) "Show all" else "Hide all"
        snapTile.tv.text = if (Overlays.snap) "Snap on" else "Snap off"
        ytStatus.text = if (YouTube.loggedIn(this)) "Connected as " + YouTube.name(this).ifEmpty { "your channel" }
            else if (YouTube.clientId(this).isEmpty()) "Not connected. Tap API keys first (see the README)."
            else "Not connected. Tap Log in."
        watchStatus.text = LiveMonitor.status
        watchTile.tv.text = if (prefs.getBoolean("watch", false)) "Watching" else "Watch live"
        autoChatTile.tv.text = if (prefs.getBoolean("chat_auto", false)) "Auto chat on" else "Auto chat off"
        chatTile.tv.text = if (ChatWindow.shown()) "Close chat" else "Show chat"
        hideChatTile.tv.text = if (ChatWindow.hiddenForMe) "Show for me" else "Hide from me"
        if (prefs.getBoolean("chat_lock", false)) lockChatTile.set(R.drawable.ic_unlock, "Unlock") else lockChatTile.set(R.drawable.ic_lock, "Lock")
        chatStyleChips.mark(prefs.getInt("chat_style", 0))
        chatLinesChips.mark(listOf(4, 6, 8, 12).indexOf(prefs.getInt("chat_max", 8)))
        chatOpBar.progress = (prefs.getInt("chat_op", 90) - 20).coerceIn(0, 80)
        chatTsBar.progress = (prefs.getInt("chat_ts", 14) - 10).coerceIn(0, 14)
        layoutLabel.text = "Now: " + (if (isLand()) "landscape" else "portrait") +
            ". Every image remembers where it sits in portrait and in landscape and moves there when you rotate your phone."
        autoLayoutTile.tv.text = if (Overlays.autoLayout) "Auto on" else "Auto off"
    }

    override fun onResume() {
        super.onResume()
        Overlays.autoLayout = prefs.getBoolean("auto_layout", true)
        Overlays.onChange = { refresh() }
        LiveMonitor.onStatus = { refresh() }
        if (SceneMaker.mode == 1) lockOrientation(SceneMaker.land)
        updateMaker()
        refresh()
    }

    override fun onPause() {
        super.onPause()
        Overlays.onChange = null
        LiveMonitor.onStatus = null
    }
}
