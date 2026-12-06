package com.floatimage.app

import android.app.Activity
import android.app.Dialog
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.concurrent.Executors

/**
 * The phone's own gallery inside the app (not the Files browser): every photo, GIF and video from the media library,
 * newest first, with folder filters. Tap to select, many at once.
 */
object GalleryPicker {
    private class Media(val uri: Uri, val id: Long, val video: Boolean, val gif: Boolean, val folder: String, val dur: Long)

    private val io = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private class Square(ctx: Context) : FrameLayout(ctx) {
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
    }

    private fun load(ctx: Context): List<Media> {
        val out = ArrayList<Media>()
        fun query(base: Uri, video: Boolean) {
            val proj = if (video) arrayOf("_id", "bucket_display_name", "mime_type", "date_added", "duration")
            else arrayOf("_id", "bucket_display_name", "mime_type", "date_added")
            try {
                ctx.contentResolver.query(base, proj, null, null, "date_added DESC")?.use { c ->
                    val iId = c.getColumnIndexOrThrow("_id")
                    val iBk = c.getColumnIndexOrThrow("bucket_display_name")
                    val iMt = c.getColumnIndexOrThrow("mime_type")
                    val iDa = c.getColumnIndexOrThrow("date_added")
                    val iDu = if (video) c.getColumnIndexOrThrow("duration") else -1
                    var n = 0
                    while (c.moveToNext() && n < 2500) {
                        val id = c.getLong(iId)
                        out.add(Media(ContentUris.withAppendedId(base, id), id, video, (c.getString(iMt) ?: "").contains("gif"),
                            c.getString(iBk) ?: "Other", if (iDu >= 0) c.getLong(iDu) else 0L))
                        n++
                    }
                }
            } catch (e: Exception) { }
        }
        query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false)
        query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
        // both lists are already newest first inside themselves; merge by id order is not possible, keep photos first then videos
        return out
    }

    private fun thumb(ctx: Context, m: Media): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(m.uri, Size(320, 320), null)
        else if (m.video) MediaStore.Video.Thumbnails.getThumbnail(ctx.contentResolver, m.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        else MediaStore.Images.Thumbnails.getThumbnail(ctx.contentResolver, m.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    } catch (e: Exception) { null }

    fun show(act: Activity, onPicked: (List<Uri>) -> Unit) {
        val dens = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * dens).toInt()
        val bg = Color.parseColor("#070B14"); val surf = Color.parseColor("#111A2E"); val acc = Color.parseColor("#2F80FF")
        val muted = Color.parseColor("#8FA6CC")
        fun pill(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

        val d = Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val chosen = ArrayList<Media>()
        var all: List<Media> = emptyList()
        var shown: List<Media> = emptyList()

        val title = TextView(act).apply { text = "Gallery"; textSize = 22f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD }
        val sub = TextView(act).apply { textSize = 12f; setTextColor(muted); text = "Tap photos, GIFs or videos to select" }
        val close = TextView(act).apply {
            text = "\u2715"; textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = pill(surf, 20); setOnClickListener { d.dismiss() }
        }
        val header = LinearLayout(act).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(6), dp(16), dp(10))
            addView(LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; addView(title); addView(sub) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        }

        val chipRow = LinearLayout(act)
        val chipScroll = HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; setPadding(dp(16), 0, dp(16), dp(10)); addView(chipRow) }

        val empty = TextView(act).apply { text = "Loading..."; textSize = 15f; setTextColor(muted); gravity = Gravity.CENTER }
        val grid = GridView(act).apply {
            numColumns = 3; horizontalSpacing = dp(3); verticalSpacing = dp(3); stretchMode = GridView.STRETCH_COLUMN_WIDTH
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); setPadding(dp(3), 0, dp(3), dp(8)); clipToPadding = false
        }

        val addBtn = TextView(act).apply {
            textSize = 16f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(0, dp(15), 0, dp(15))
        }
        val clearBtn = TextView(act).apply {
            text = "Clear"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = pill(surf, 18); setPadding(dp(18), dp(15), dp(18), dp(15))
        }
        fun refreshBar() {
            val n = chosen.size
            addBtn.text = if (n == 0) "Select photos to add" else "Add $n to screen"
            addBtn.background = if (n == 0) pill(surf, 18) else GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(acc, Color.parseColor("#18B4FF"))).apply { cornerRadius = dp(18).toFloat() }
            addBtn.alpha = if (n == 0) 0.6f else 1f
            sub.text = if (n == 0) "Tap photos, GIFs or videos to select" else "$n selected"
            clearBtn.visibility = if (n == 0) View.GONE else View.VISIBLE
        }

        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int) = shown[p]
            override fun getItemId(p: Int) = shown[p].id
            override fun getView(p: Int, cv: View?, parent: ViewGroup): View {
                val m = shown[p]
                val cell = (cv as? FrameLayout) ?: Square(act).apply {
                    setBackgroundColor(surf)
                    addView(ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP; id = 1001 }, FrameLayout.LayoutParams(-1, -1))
                    addView(TextView(act).apply {
                        id = 1002; textSize = 11f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                        setPadding(dp(7), dp(2), dp(7), dp(2)); background = pill(Color.parseColor("#99000000"), 10)
                    }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
                    addView(TextView(act).apply { id = 1003; textSize = 12f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER },
                        FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
                }
                val iv = cell.findViewById<ImageView>(1001)
                val tag = cell.findViewById<TextView>(1002)
                val chk = cell.findViewById<TextView>(1003)
                tag.visibility = if (m.video || m.gif) View.VISIBLE else View.GONE
                tag.text = if (m.video) "\u25B6 " + (m.dur / 1000L).let { "%d:%02d".format(it / 60, it % 60) } else "GIF"
                val idx = chosen.indexOf(m)
                if (idx >= 0) {
                    chk.text = "${idx + 1}"; chk.background = pill(acc, 12)
                    cell.foreground = GradientDrawable().apply { setColor(Color.parseColor("#332F80FF")); setStroke(dp(3), acc) }
                } else {
                    chk.text = ""; chk.background = GradientDrawable().apply { setColor(Color.parseColor("#44000000")); setStroke(dp(2), Color.WHITE); cornerRadius = dp(12).toFloat() }
                    cell.foreground = null
                }
                val key = (if (m.video) "v" else "i") + m.id
                iv.tag = key
                val hit = cache.get(key)
                if (hit != null) iv.setImageBitmap(hit) else {
                    iv.setImageDrawable(null)
                    io.execute {
                        val b = thumb(act, m)
                        if (b != null) { cache.put(key, b); ui.post { if (iv.tag == key) iv.setImageBitmap(b) } }
                    }
                }
                cell.setOnClickListener { if (chosen.contains(m)) chosen.remove(m) else chosen.add(m); notifyDataSetChanged(); refreshBar() }
                return cell
            }
        }
        grid.adapter = adapter

        fun mark(sel: String, chips: List<TextView>) {
            chips.forEach { c ->
                val on = c.tag == sel
                c.background = if (on) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(acc, Color.parseColor("#18B4FF"))).apply { cornerRadius = dp(20).toFloat() } else pill(surf, 20)
                c.setTextColor(if (on) Color.WHITE else muted)
            }
        }
        fun showFolder(folder: String) {
            shown = if (folder == "All") all else all.filter { it.folder == folder }
            adapter.notifyDataSetChanged()
            empty.text = if (all.isEmpty()) "No photos or videos found" else ""
            empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
            grid.setSelection(0)
        }

        addBtn.setOnClickListener {
            if (chosen.isNotEmpty()) { val u = chosen.map { it.uri }; d.dismiss(); onPicked(u) }
        }
        clearBtn.setOnClickListener { chosen.clear(); adapter.notifyDataSetChanged(); refreshBar() }
        refreshBar()

        val bottom = LinearLayout(act).apply {
            setPadding(dp(14), dp(10), dp(14), dp(16)); setBackgroundColor(bg)
            addView(clearBtn, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(10) })
            addView(addBtn, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val gridHost = FrameLayout(act).apply {
            addView(grid, FrameLayout.LayoutParams(-1, -1))
            addView(empty, FrameLayout.LayoutParams(-1, -1))
        }
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(0, dp(30), 0, 0)
            addView(header); addView(chipScroll)
            addView(gridHost, LinearLayout.LayoutParams(-1, 0, 1f)); addView(bottom)
        }
        d.setContentView(root)
        d.show()

        io.execute {
            val list = load(act)
            val folders = list.groupingBy { it.folder }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
            ui.post {
                all = list
                val names = listOf("All") + folders
                val chips = ArrayList<TextView>()
                names.forEach { n ->
                    val c = TextView(act).apply {
                        text = n; textSize = 13f; tag = n; setPadding(dp(14), dp(8), dp(14), dp(8))
                        setOnClickListener { mark(n, chips); showFolder(n) }
                    }
                    chips.add(c); chipRow.addView(c, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
                }
                mark("All", chips); showFolder("All")
            }
        }
    }
}
