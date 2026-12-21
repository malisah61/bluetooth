package com.sahin.baglancal

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Spotify paylaşım bağlantısını çözer. Ağ kullanan işler arka iş parçacığında çağrılmalı. */
object Baglanti {
    private const val TUR = "playlist|album|track|artist|show|episode"
    private val web = Regex("open\\.spotify\\.com/(?:intl-[\\w-]+/)?(?:user/[^/\\s]+/)?($TUR)/([A-Za-z0-9]+)")
    private val uri = Regex("spotify:(?:user:[^:\\s]+:)?($TUR):([A-Za-z0-9]+)")
    private val kisa = Regex("https?://(?:spotify\\.link|spotify\\.app\\.link|spoti\\.fi)/\\S+")

    fun uriBul(metin: String): String? =
        (web.find(metin) ?: uri.find(metin))?.let { "spotify:${it.groupValues[1]}:${it.groupValues[2]}" }

    fun coz(metin: String): Muzik? {
        val u = uriBul(metin) ?: kisa.find(metin)?.let { kisaCoz(it.value) } ?: return null
        return Muzik(u, adBul(u) ?: varsayilanAd(u))
    }

    private fun kisaCoz(adres: String): String? = try {
        var a = adres
        var bulunan: String? = null
        for (i in 0 until 6) {
            val c = ac(a)
            c.instanceFollowRedirects = false
            val y = c.getHeaderField("Location")
            if (y == null) {
                bulunan = uriBul(c.inputStream.bufferedReader().use { it.readText() })
                break
            }
            a = URL(URL(a), y).toString()
            bulunan = uriBul(java.net.URLDecoder.decode(a, "UTF-8"))
            if (bulunan != null || !a.startsWith("https")) break
        }
        bulunan
    } catch (e: Exception) { null }

    private fun adBul(u: String): String? = try {
        val (_, tur, id) = u.split(":")
        val hedef = URLEncoder.encode("https://open.spotify.com/$tur/$id", "UTF-8")
        val c = ac("https://open.spotify.com/oembed?url=$hedef")
        JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getString("title").ifBlank { null }
    } catch (e: Exception) { null }

    private fun ac(a: String) = (URL(a).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)")
    }

    fun turAdi(u: String) = when (u.split(":").getOrNull(1)) {
        "playlist" -> "Çalma listesi"
        "album" -> "Albüm"
        "track" -> "Şarkı"
        "artist" -> "Sanatçı"
        "show" -> "Podcast"
        else -> "Bölüm"
    }

    private fun varsayilanAd(u: String) = turAdi(u) + " " + u.takeLast(4)
}
