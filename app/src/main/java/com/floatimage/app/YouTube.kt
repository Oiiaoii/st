package com.floatimage.app

import android.content.Context
import org.json.JSONObject
import java.net.URLEncoder

/** Official YouTube Data API: Google device-code login, "am I live?" check and live chat. */
object YouTube {
    class DeviceCode(val device: String, val user: String, val url: String, val interval: Int, val expires: Int)
    class Live(val chatId: String, val title: String)
    class LiveResult(val live: Live?, val error: String?)
    class Msgs(val list: List<Pair<String, String>>, val next: String?, val wait: Long)

    private const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val TOKEN = "https://oauth2.googleapis.com/token"
    private const val API = "https://www.googleapis.com/youtube/v3"

    private fun p(c: Context) = c.getSharedPreferences("fi", Context.MODE_PRIVATE)

    fun clientId(c: Context): String = p(c).getString("yt_id", "") ?: ""
    fun clientSecret(c: Context): String = p(c).getString("yt_secret", "") ?: ""
    fun setClient(c: Context, id: String, secret: String) {
        p(c).edit().putString("yt_id", id.trim()).putString("yt_secret", secret.trim()).apply()
    }
    fun loggedIn(c: Context): Boolean = (p(c).getString("yt_refresh", "") ?: "").isNotEmpty()
    fun name(c: Context): String = p(c).getString("yt_name", "") ?: ""
    fun logout(c: Context) {
        p(c).edit().remove("yt_access").remove("yt_refresh").remove("yt_exp").remove("yt_name").apply()
    }

    /** Step 1 of login: ask Google for a code the user types at google.com/device. */
    fun startDevice(c: Context): DeviceCode? = try {
        val (code, body) = Net.request(
            "https://oauth2.googleapis.com/device/code", "POST",
            mapOf("client_id" to clientId(c), "scope" to SCOPE)
        )
        if (code != 200) null else {
            val o = JSONObject(body)
            DeviceCode(
                o.getString("device_code"), o.getString("user_code"),
                o.optString("verification_url", "https://www.google.com/device"),
                o.optInt("interval", 5), o.optInt("expires_in", 1800)
            )
        }
    } catch (e: Exception) { null }

    private fun save(c: Context, o: JSONObject) {
        val ed = p(c).edit()
        ed.putString("yt_access", o.optString("access_token"))
        val r = o.optString("refresh_token", "")
        if (r.isNotEmpty()) ed.putString("yt_refresh", r)
        ed.putLong("yt_exp", System.currentTimeMillis() + (o.optInt("expires_in", 3600) - 60) * 1000L)
        ed.apply()
    }

    /** Step 2: ask once whether the user approved. Returns ok, pending, slow, denied, expired or error. */
    fun pollDevice(c: Context, d: DeviceCode): String {
        try {
            val (code, body) = Net.request(
                TOKEN, "POST",
                mapOf(
                    "client_id" to clientId(c), "client_secret" to clientSecret(c),
                    "device_code" to d.device, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"
                )
            )
            val o = JSONObject(body)
            if (code == 200) { save(c, o); fetchName(c); return "ok" }
            return when (o.optString("error")) {
                "authorization_pending" -> "pending"
                "slow_down" -> "slow"
                "access_denied" -> "denied"
                "expired_token" -> "expired"
                else -> "error"
            }
        } catch (e: Exception) { return "error" }
    }

    /** A valid access token, refreshing it when needed. */
    fun token(c: Context): String? {
        val pr = p(c)
        val acc = pr.getString("yt_access", "") ?: ""
        if (acc.isNotEmpty() && System.currentTimeMillis() < pr.getLong("yt_exp", 0L)) return acc
        val ref = pr.getString("yt_refresh", "") ?: ""
        if (ref.isEmpty()) return null
        return try {
            val (code, body) = Net.request(
                TOKEN, "POST",
                mapOf(
                    "client_id" to clientId(c), "client_secret" to clientSecret(c),
                    "refresh_token" to ref, "grant_type" to "refresh_token"
                )
            )
            if (code != 200) null else { val o = JSONObject(body); save(c, o); o.optString("access_token") }
        } catch (e: Exception) { null }
    }

    private fun fetchName(c: Context) {
        val t = token(c) ?: return
        try {
            val (code, body) = Net.request("$API/channels?part=snippet&mine=true", "GET", null, t)
            if (code == 200) {
                val items = JSONObject(body).optJSONArray("items")
                if (items != null && items.length() > 0) {
                    p(c).edit().putString("yt_name", items.getJSONObject(0).getJSONObject("snippet").optString("title", "")).apply()
                }
            }
        } catch (e: Exception) { }
    }

    /** Is there an active broadcast on the logged-in channel? */
    fun liveNow(c: Context): LiveResult {
        val t = token(c) ?: return LiveResult(null, "not logged in")
        return try {
            val (code, body) = Net.request(
                "$API/liveBroadcasts?part=snippet,status&broadcastStatus=active&mine=true&maxResults=1", "GET", null, t
            )
            val o = JSONObject(body)
            if (code != 200) {
                LiveResult(null, o.optJSONObject("error")?.optString("message") ?: "YouTube error $code")
            } else {
                val items = o.optJSONArray("items")
                if (items == null || items.length() == 0) LiveResult(null, null)
                else {
                    val sn = items.getJSONObject(0).getJSONObject("snippet")
                    LiveResult(Live(sn.optString("liveChatId", ""), sn.optString("title", "")), null)
                }
            }
        } catch (e: Exception) { LiveResult(null, "network problem") }
    }

    fun messages(c: Context, chatId: String, page: String?): Msgs? {
        val t = token(c) ?: return null
        return try {
            var url = "$API/liveChat/messages?part=snippet,authorDetails&maxResults=200&liveChatId=" + URLEncoder.encode(chatId, "UTF-8")
            if (!page.isNullOrEmpty()) url += "&pageToken=" + URLEncoder.encode(page, "UTF-8")
            val (code, body) = Net.request(url, "GET", null, t)
            if (code != 200) {
                null
            } else {
                val o = JSONObject(body)
                val arr = o.optJSONArray("items")
                val out = ArrayList<Pair<String, String>>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.getJSONObject(i)
                        val nm = m.optJSONObject("authorDetails")?.optString("displayName", "") ?: ""
                        val tx = m.optJSONObject("snippet")?.optString("displayMessage", "") ?: ""
                        if (tx.isNotEmpty()) out.add(Pair(nm, tx))
                    }
                }
                Msgs(out, o.optString("nextPageToken", ""), o.optLong("pollingIntervalMillis", 6000L))
            }
        } catch (e: Exception) { null }
    }
}
