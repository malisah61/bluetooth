package com.sahin.baglancal

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Muzik(val uri: String, val ad: String)
data class Cihaz(val adres: String, val ad: String)
data class Ev(val enlem: Double, val boylam: Double)

/** Bütün ayarlar telefonda durur, hiçbir yere gönderilmez. */
class Ayar(ctx: Context) {
    private val d = ctx.applicationContext.getSharedPreferences("ayar", Context.MODE_PRIVATE)

    var calAcik: Boolean
        get() = d.getBoolean("calAcik", true)
        set(v) = d.edit().putBoolean("calAcik", v).apply()
    /** Eve gelince radyoya da bağlanmayı dene. */
    var evdeBaglan: Boolean
        get() = d.getBoolean("evdeBaglan", true)
        set(v) = d.edit().putBoolean("evdeBaglan", v).apply()
    /** Radyonun en son bağlandığı an; kopuş kaydı için. */
    var baglandi: Long
        get() = d.getLong("baglandi", 0)
        set(v) = d.edit().putLong("baglandi", v).apply()
    var radyoTani: String
        get() = d.getString("radyoTani", "") ?: ""
        set(v) = d.edit().putString("radyoTani", v).apply()
    var evAcik: Boolean
        get() = d.getBoolean("evAcik", true)
        set(v) = d.edit().putBoolean("evAcik", v).apply()
    var cikincaKapat: Boolean
        get() = d.getBoolean("cikincaKapat", false)
        set(v) = d.edit().putBoolean("cikincaKapat", v).apply()
    var rastgele: Boolean
        get() = d.getBoolean("rastgele", false)
        set(v) = d.edit().putBoolean("rastgele", v).apply()
    /** false: Spotify hiçbir zaman ekrana gelmez. */
    var oneGel: Boolean
        get() = d.getBoolean("oneGel", false)
        set(v) = d.edit().putBoolean("oneGel", v).apply()
    /** Spotify geliştirici sayfasından alınan Client ID. */
    var kimlik: String
        get() = d.getString("kimlik", "") ?: ""
        set(v) = d.edit().putString("kimlik", v).putBoolean("resmi", false).apply()
    /** Tarayıcıdan dönüşün gerçekten bizim isteğimize ait olduğunu denetler. */
    var onayDurumu: String
        get() = d.getString("onayDurumu", "") ?: ""
        set(v) = d.edit().putString("onayDurumu", v).apply()
    /** Resmî bağlantı en az bir kez kuruldu mu. */
    var resmi: Boolean
        get() = d.getBoolean("resmi", false)
        set(v) = d.edit().putBoolean("resmi", v).apply()
    /** Yüzde; 0 ise sese dokunulmaz. */
    var ses: Int
        get() = d.getInt("ses", 0)
        set(v) = d.edit().putInt("ses", v).apply()
    var yaricap: Int
        get() = d.getInt("yaricap", 150)
        set(v) = d.edit().putInt("yaricap", v).apply()
    var seciliUri: String?
        get() = d.getString("secili", null)
        set(v) = d.edit().putString("secili", v).apply()

    /** Son denemede hangi yolların denendiği. */
    var tani: String
        get() = d.getString("tani", "") ?: ""
        set(v) = d.edit().putString("tani", v).apply()

    /** En son işe yarayan yol: arka, ekran, arama, dugme ya da surdur. */
    var tutan: String
        get() = d.getString("tutan", "") ?: ""
        set(v) = d.edit().putString("tutan", v).apply()

    var ev: Ev?
        get() = d.getString("ev", null)?.split(",")?.let { Ev(it[0].toDouble(), it[1].toDouble()) }
        set(v) = d.edit().putString("ev", v?.let { "${it.enlem},${it.boylam}" }).apply()

    var muzikler: List<Muzik>
        get() = dizi("muzikler").map { Muzik(it.getString("uri"), it.getString("ad")) }
        set(v) = yaz("muzikler", v.map { JSONObject().put("uri", it.uri).put("ad", it.ad) })

    var cihazlar: List<Cihaz>
        get() = dizi("cihazlar").map { Cihaz(it.getString("adres"), it.getString("ad")) }
        set(v) = yaz("cihazlar", v.map { JSONObject().put("adres", it.adres).put("ad", it.ad) })

    val gunluk: List<String> get() = (d.getString("gunluk", "") ?: "").split("\n").filter { it.isNotBlank() }

    @Synchronized
    fun not(s: String) {
        android.util.Log.i("BaglanCal", s)
        val z = SimpleDateFormat("d MMM HH:mm", Locale("tr")).format(Date())
        d.edit().putString("gunluk", (listOf("$z  $s") + gunluk).take(30).joinToString("\n")).apply()
    }

    fun calinacak(): Muzik? {
        val m = muzikler
        if (m.isEmpty()) return null
        return if (rastgele) m.random() else m.firstOrNull { it.uri == seciliUri } ?: m.first()
    }

    fun muzikEkle(m: Muzik) {
        muzikler = muzikler.filter { it.uri != m.uri } + m
        seciliUri = m.uri
    }

    private fun dizi(k: String): List<JSONObject> {
        val a = JSONArray(d.getString(k, "[]"))
        return List(a.length()) { a.getJSONObject(it) }
    }

    private fun yaz(k: String, l: List<JSONObject>) = d.edit().putString(k, JSONArray(l).toString()).apply()
}
