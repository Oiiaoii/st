package com.floatimage.app

import android.content.Context
import java.net.URLEncoder

/**
 * TikTok has no official API for apps to log in, check live status or read chat.
 * This only makes a best-effort guess from a public web endpoint and may stop working at any time.
 */
object TikTok {
    private fun p(c: Context) = c.getSharedPreferences("fi", Context.MODE_PRIVATE)

    fun user(c: Context): String = p(c).getString("tt_user", "") ?: ""
    fun setUser(c: Context, u: String) {
        p(c).edit().putString("tt_user", u.trim().removePrefix("@")).apply()
    }

    fun isLive(c: Context): Boolean? {
        val u = user(c)
        if (u.isEmpty()) return null
        return try {
            val (code, body) = Net.request(
                "https://www.tiktok.com/api-live/user/room/?aid=1988&sourceType=54&uniqueId=" + URLEncoder.encode(u, "UTF-8"),
                "GET", null, null,
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
            )
            if (code != 200) null else Regex("\"status\"\\s*:\\s*2").containsMatchIn(body)
        } catch (e: Exception) { null }
    }
}
