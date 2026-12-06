package com.floatimage.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Save, load, export and import whole setups (images, positions, animations, timing). */
object Scenes {
    var last: String? = null

    private fun dir(c: Context) = File(c.filesDir, "scenes").apply { mkdirs() }

    fun clean(n: String): String = n.trim().replace(Regex("[^A-Za-z0-9 _-]"), "").take(30).ifBlank { "Scene" }

    fun names(c: Context): List<String> =
        (dir(c).listFiles { f -> f.isDirectory } ?: emptyArray<File>()).map { it.name }.filter { !it.startsWith("_") }.sorted()

    /** Short tag showing which layouts a scene holds: P, L or P+L. */
    fun tag(c: Context, name: String): String {
        return try {
            val arr = JSONArray(File(File(dir(c), name), "scene.json").readText())
            var p = false
            var l = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.has("p")) p = true
                if (o.has("l")) l = true
            }
            if (p && l) "P+L" else if (p) "P" else if (l) "L" else ""
        } catch (e: Exception) { "" }
    }

    fun save(c: Context, name: String): String {
        Overlays.saveSlots()
        val n = clean(name)
        val d = File(dir(c), n)
        d.deleteRecursively(); d.mkdirs()
        val arr = JSONArray()
        Overlays.items.filter { !it.removing }.forEachIndexed { i, item ->
            val fl = Overlays.full(item)
            val fn = "f$i" + if (item.kind == "video") ".mp4" else ""
            item.file.copyTo(File(d, fn), true)
            arr.put(JSONObject().apply {
                put("file", fn); put("kind", item.kind)
                put("x", fl[0]); put("y", fl[1]); put("w", fl[2])
                put("rot", item.holder.rotation.toDouble()); put("flip", item.flip.toDouble()); put("alpha", item.alpha.toDouble())
                put("anim", item.anim); put("in", item.inFx); put("out", item.outFx); put("tap", item.tap)
                put("speed", item.speed.toDouble()); put("delay", item.delay); put("show", item.showSec); put("hide", item.hideSec)
                put("locked", item.locked)
                item.slotP?.let { put("p", JSONArray(it.toList())) }
                item.slotL?.let { put("l", JSONArray(it.toList())) }
            })
        }
        File(d, "scene.json").writeText(arr.toString())
        File(d, "name.txt").writeText(n)
        last = n
        return n
    }

    fun load(c: Context, name: String): Boolean {
        val d = File(dir(c), name)
        val f = File(d, "scene.json")
        if (!f.exists()) return false
        val arr = try { JSONArray(f.readText()) } catch (e: Exception) { return false }
        Overlays.removeAll(c)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val src = File(d, o.getString("file"))
            if (src.exists()) Overlays.add(c, src, null, o.optString("kind", "image"), o)
        }
        last = name
        return true
    }

    fun next(c: Context) {
        val n = names(c)
        if (n.isEmpty()) return
        val i = n.indexOf(last)
        load(c, n[(i + 1) % n.size])
    }

    fun delete(c: Context, name: String) {
        File(dir(c), name).deleteRecursively()
        if (last == name) last = null
    }

    fun exportZip(c: Context, name: String, out: OutputStream) {
        ZipOutputStream(out).use { z ->
            File(dir(c), name).listFiles()?.forEach { f ->
                if (f.isFile) {
                    z.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
        }
    }

    fun importZip(c: Context, inp: InputStream): String? {
        val tmp = File(dir(c), "_tmp")
        tmp.deleteRecursively(); tmp.mkdirs()
        try {
            ZipInputStream(inp).use { z ->
                var entry = z.nextEntry
                var count = 0
                while (entry != null && count < 200) {
                    if (!entry.isDirectory) {
                        File(tmp, File(entry.name).name).outputStream().use { z.copyTo(it) }
                        count++
                    }
                    z.closeEntry()
                    entry = z.nextEntry
                }
            }
            if (!File(tmp, "scene.json").exists()) { tmp.deleteRecursively(); return null }
            val nameFile = File(tmp, "name.txt")
            val n = clean(if (nameFile.exists()) nameFile.readText() else "Imported")
            val dest = File(dir(c), n)
            dest.deleteRecursively()
            if (!tmp.renameTo(dest)) { tmp.copyRecursively(dest, true); tmp.deleteRecursively() }
            return n
        } catch (e: Exception) {
            tmp.deleteRecursively()
            return null
        }
    }
}
