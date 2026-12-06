package com.floatimage.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast

/** Checks every 30 seconds whether you are live, offers the chat window, and feeds YouTube chat into it. */
object LiveMonitor {
    @Volatile private var watching = false
    @Volatile private var feeding = false
    @Volatile private var chatId: String? = null
    @Volatile private var platform = ""
    private var wasLive = false
    var status = "Not watching"
    var onStatus: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private var watcher: Thread? = null
    private var feedThread: Thread? = null

    fun ping() { main.post { onStatus?.invoke() } }

    fun start(c: Context) {
        if (watching) return
        watching = true
        val ctx = c.applicationContext
        status = "Watching for a live stream..."
        ping()
        val t = Thread {
            while (watching) {
                probe(ctx, 0)
                try { Thread.sleep(30000) } catch (e: InterruptedException) { }
            }
        }
        t.isDaemon = true
        t.start()
        watcher = t
    }

    fun stop() {
        watching = false
        watcher?.interrupt(); watcher = null
        stopFeed()
        wasLive = false
        status = "Not watching"
        ping()
    }

    /** One manual check, with a toast. */
    fun checkNow(c: Context) {
        val ctx = c.applicationContext
        Thread { probe(ctx, 1) }.start()
    }

    /** Open the chat window now and start feeding it if you are live. */
    fun connectChat(c: Context) {
        val ctx = c.applicationContext
        ChatWindow.show(ctx)
        Thread { probe(ctx, 2) }.start()
    }

    fun openChat(c: Context) {
        val ctx = c.applicationContext
        ChatWindow.show(ctx)
        startFeed(ctx)
    }

    /** mode 0 = background watcher, 1 = manual check, 2 = connect chat. */
    private fun probe(ctx: Context, mode: Int) {
        var live = false
        var plat = ""
        var title = ""
        var err: String? = null
        var id: String? = null
        if (YouTube.loggedIn(ctx)) {
            val r = YouTube.liveNow(ctx)
            val l = r.live
            if (l != null) { live = true; plat = "YouTube"; title = l.title; id = l.chatId } else err = r.error
        }
        if (!live && TikTok.user(ctx).isNotEmpty()) {
            if (TikTok.isLive(ctx) == true) { live = true; plat = "TikTok" }
        }
        val fLive = live; val fPlat = plat; val fTitle = title; val fErr = err; val fId = id
        main.post {
            platform = fPlat
            chatId = fId
            status = if (fLive) {
                "LIVE on $fPlat" + (if (fTitle.isNotEmpty()) ": $fTitle" else "")
            } else if (fErr != null) "Offline ($fErr)" else "Offline"
            if (mode == 0) {
                if (fLive && !wasLive) { wasLive = true; onWentLive(ctx, fPlat, fTitle) }
                else if (!fLive && wasLive) { wasLive = false; stopFeed() }
            } else {
                wasLive = fLive
            }
            if (mode == 1) Toast.makeText(ctx, status, Toast.LENGTH_SHORT).show()
            if (mode == 2) {
                if (fLive) startFeed(ctx)
                else Toast.makeText(ctx, "You are not live right now. Chat fills in once you go live.", Toast.LENGTH_LONG).show()
            }
            onStatus?.invoke()
        }
    }

    private fun onWentLive(ctx: Context, plat: String, title: String) {
        if (ChatWindow.shown()) { startFeed(ctx); return }
        val auto = ctx.getSharedPreferences("fi", Context.MODE_PRIVATE).getBoolean("chat_auto", false)
        if (auto) openChat(ctx)
        else if (Settings.canDrawOverlays(ctx)) LivePrompt.show(ctx, plat, title)
    }

    fun startFeed(c: Context) {
        val ctx = c.applicationContext
        if (feeding) return
        if (platform == "TikTok") {
            ChatWindow.add("Float Image", "TikTok does not let apps read its chat, so only YouTube chat can show here.")
            return
        }
        val id = chatId
        if (id.isNullOrEmpty()) return
        feeding = true
        val t = Thread {
            var page: String? = null
            var first = true
            var fails = 0
            while (feeding) {
                val m = YouTube.messages(ctx, id, page)
                var wait = 7000L
                if (m == null) {
                    fails++
                    if (fails > 6) feeding = false
                } else {
                    fails = 0
                    page = m.next
                    val list = if (first) m.list.takeLast(5) else m.list
                    first = false
                    list.forEach { ChatWindow.add(it.first, it.second) }
                    wait = maxOf(m.wait, 6000L)
                }
                try { Thread.sleep(wait) } catch (e: InterruptedException) { }
            }
        }
        t.isDaemon = true
        t.start()
        feedThread = t
    }

    fun stopFeed() {
        feeding = false
        feedThread?.interrupt(); feedThread = null
    }
}
