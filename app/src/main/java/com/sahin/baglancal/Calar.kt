package com.sahin.baglancal

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** İçi boş: yalnızca izni alınınca Android medya oturumlarını görmemize izin veriyor. */
class OturumErisimi : NotificationListenerService()

/**
 * Spotify'da seçilen müziği başlatır. Spotify'ın resmî, girişsiz bir "şunu çal" kapısı olmadığı için
 * birkaç yol sırayla denenir ve her birinin sonucu denetlenir. Arka iş parçacığında çağrılmalı.
 */
class Calar(private val ctx: Context) {
    companion object { const val SPOTIFY = "com.spotify.music" }

    private val ayar = Ayar(ctx)
    private val sesci = ctx.getSystemService(AudioManager::class.java)
    private var tarayici: MediaBrowser? = null
    private val ana = Handler(Looper.getMainLooper())

    private val adimlar = mutableListOf<String>()
    private fun adim(s: String) { adimlar += s; android.util.Log.i("BaglanCal", "  adım: $s") }

    /** elle: "Şimdi dene"; hatırlanan yol unutulur, hepsi baştan denenir. */
    fun cal(m: Muzik, elle: Boolean = false): Boolean {
        if (!kurulu()) { ayar.not("Spotify telefonda kurulu değil"); return false }
        if (elle) ayar.tutan = ""
        val ekranOlur = ayar.oneGel && !kilitli()
        adim("izin: bildirim=${erisimVar(ctx)} üstte=${Settings.canDrawOverlays(ctx)} düğme=${DugmeServisi.ben != null} kilitli=${kilitli()}")
        try {
            val yollar = mutableListOf<(Muzik) -> Boolean>()
            if (ayar.kimlik.isNotBlank()) yollar += ::resmiyle
            if (!ekranOlur) {
                // Komutlar geçen sefer tutmadıysa müziği geciktirme, doğrudan sürdür
                if (ayar.tutan != "surdur") yollar += ::arkadan
            } else {
                if (ayar.tutan == "dugme") yollar += ::dugmeyle
                yollar += if (ayar.tutan in setOf("ekran", "arama")) listOf(::ekrandan, ::arkadan) else listOf(::arkadan, ::ekrandan)
            }
            for (yol in yollar) {
                if (yol(m)) {
                    ayar.not("Çalıyor: ${m.ad} (${adimlar.last()})")
                    return true
                }
            }
            // Sessizlikten iyidir: Spotify'da en son ne kaldıysa sürdür
            if (surdur()) {
                if (!ekranOlur) ayar.tutan = "surdur"
                ayar.not("${m.ad} başlatılamadı, Spotify kaldığı yerden sürdürüldü")
                return true
            }
        } finally {
            ayar.tani = adimlar.joinToString("\n")
            tarayici?.let { t -> ana.post { runCatching { t.disconnect() } } }
        }
        ayar.not("Başlatılamadı: ${m.ad}")
        return false
    }

    private fun kilitli() = ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun kurulu() = runCatching { ctx.packageManager.getPackageInfo(SPOTIFY, 0) }.isSuccess

    fun hoparlorVar() = sesci.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }

    fun hoparlorBekle() = bekle(45_000) { hoparlorVar() }

    fun sesAyarla() {
        val y = ayar.ses
        if (y <= 0) return
        val en = sesci.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        runCatching { sesci.setStreamVolume(AudioManager.STREAM_MUSIC, (en * y / 100).coerceAtLeast(1), 0) }
    }

    private fun arkadan(m: Muzik): Boolean {
        var c = oturum()
        if (c != null) adim("Spotify oturumu açıktı")
        else {
            c = tarayiciyla()
            adim("doğrudan bağlantı: ${if (c != null) "oldu" else "Spotify kabul etmedi"}")
        }
        if (c == null && erisimVar(ctx)) {
            uyandir()
            c = oturum()
        }
        return c != null && komutVer(c, m)
    }

    private fun resmiyle(m: Muzik): Boolean {
        var s = Resmi.baglan(ctx, ayar.kimlik, false, 12)
        if (s.uzak == null && !s.onaysiz) {
            adim("resmî bağlantı ilk deneme: ${s.hata}")
            // Android uyuyan Spotify'a bağlanmaya izin vermeyebilir; önce uyandır
            uyandir()
            s = Resmi.baglan(ctx, ayar.kimlik, false, 15)
        }
        val u = s.uzak ?: run { adim("resmî bağlantı: ${s.hata}"); return false }
        try {
            val hata = Resmi.cal(u, m.uri)
            adim("resmî bağlantıyla" + if (hata == null) "" else ": $hata")
            return hata == null
        } finally { Resmi.kapat(u) }
    }

    /** Spotify kapalıysa ekranı açmadan çalıştırır; en son çalanı başlatır. */
    private fun uyandir() {
        if (oturum() != null) return
        calTusu()
        if (bekle(6000) { oturum() != null || (!erisimVar(ctx) && sesci.isMusicActive) }) return adim("çal tuşuyla uyandı")
        // Tuş başka bir oynatıcıya gitmiş olabilir, doğrudan Spotify'a gönder
        val alici = ctx.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(SPOTIFY), 0)
            .firstOrNull()?.activityInfo ?: return adim("çal tuşu uyandırmadı")
        for (e in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            ctx.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(alici.packageName, alici.name))
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(e, KeyEvent.KEYCODE_MEDIA_PLAY)))
        val oldu = bekle(6000) { oturum() != null }
        adim("doğrudan uyandırma: ${if (oldu) "oldu" else "olmadı"}")
    }

    /** Spotify'ın sürümüne göre biri tutar, diğeri tutmaz. */
    private fun komutVer(c: MediaController, m: Muzik): Boolean {
        adim("oturum yetenekleri: ${c.playbackState?.actions} durum: ${c.playbackState?.state}")
        val yollar = listOf<Pair<String, () -> Unit>>(
            "adresle" to { c.transportControls.playFromUri(Uri.parse(m.uri), null) },
            "kimlikle" to { c.transportControls.playFromMediaId(m.uri, null) },
        )
        for ((ad, yol) in yollar) {
            sustur(c)
            yol()
            val oldu = bekle(7000) { caliyor(c) }
            adim("arka planda, $ad" + if (oldu) "" else ": tutmadı")
            if (oldu) { ayar.tutan = "arka"; return true }
        }
        return false
    }

    private fun ekrandan(m: Muzik): Boolean {
        if (!Settings.canDrawOverlays(ctx)) { adim("üstte gösterme izni yok, ekran açılamadı"); return false }
        // Eski müzik çalıyorsa durdur ki aşağıdaki denetimler yanılmasın
        oturum()?.let { sustur(it) }
        if (ac(Intent(Intent.ACTION_VIEW, Uri.parse(m.uri + ":play"))) && bekle(10_000) { caliyor(oturum()) }) {
            ayar.tutan = "ekran"; adim("ekranı açarak"); return true
        }
        adim("ekranı açarak: tutmadı")
        if (ac(Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH", Uri.parse(m.uri + ":play"))
                .putExtra(SearchManager.QUERY, m.ad)) && bekle(6000) { caliyor(oturum()) }) {
            ayar.tutan = "arama"; adim("arama komutuyla"); return true
        }
        adim("arama komutuyla: tutmadı")
        return ayar.tutan != "dugme" && dugmeyle(m)
    }

    private fun dugmeyle(m: Muzik): Boolean {
        if (!Settings.canDrawOverlays(ctx)) return false
        val dugme = DugmeServisi.ben ?: run { adim("düğmeye basma izni yok"); return false }
        if (kilitli()) { adim("telefon kilitli, düğmeye basılamaz"); return false }
        oturum()?.let { sustur(it) }
        ac(Intent(Intent.ACTION_VIEW, Uri.parse(m.uri)))
        SystemClock.sleep(1500) // önceki listenin düğmesine basmamak için sayfa değişsin
        var basilan: String? = null
        bekle(12_000) { basilan = dugme.calaBas(); basilan != null }
        if (basilan == null) { adim("ekranda Çal düğmesi bulunamadı"); return false }
        val oldu = bekle(8000) { caliyor(oturum()) }
        adim("düğmeye basarak [$basilan]" + if (oldu) "" else ": tutmadı")
        if (oldu) ayar.tutan = "dugme"
        return oldu
    }

    private fun ac(i: Intent) = runCatching {
        ctx.startActivity(i.setPackage(SPOTIFY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://" + ctx.packageName)))
    }.isSuccess

    private fun surdur(): Boolean {
        if (oturum() == null) uyandir()
        if (!caliyor(oturum())) oturum()?.transportControls?.play()
        val oldu = bekle(7000) { caliyor(oturum()) }
        adim("kaldığı yerden sürdürme: ${if (oldu) "oldu" else "olmadı"}")
        return oldu
    }

    private fun calTusu() {
        for (e in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            sesci.dispatchMediaKeyEvent(KeyEvent(e, KeyEvent.KEYCODE_MEDIA_PLAY))
    }

    private fun sustur(c: MediaController) {
        if (!caliyor(c)) return
        c.transportControls.pause()
        bekle(2500) { !caliyor(c) }
    }

    private fun caliyor(c: MediaController?) =
        if (c != null) c.playbackState?.state == PlaybackState.STATE_PLAYING else !erisimVar(ctx) && sesci.isMusicActive

    private fun oturum(): MediaController? {
        if (!erisimVar(ctx)) return null
        return runCatching {
            ctx.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(ctx, OturumErisimi::class.java))
                .firstOrNull { it.packageName == SPOTIFY }
        }.getOrNull()
    }

    /** Spotify kabul ederse oynatıcısına doğrudan bağlanır; izin istemez. */
    private fun tarayiciyla(): MediaController? {
        val s = ctx.packageManager
            .queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(SPOTIFY), 0)
            .firstOrNull()?.serviceInfo ?: return null
        val kapi = CountDownLatch(1)
        ana.post {
            runCatching {
                tarayici = MediaBrowser(ctx, ComponentName(s.packageName, s.name), object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() = kapi.countDown()
                    override fun onConnectionFailed() = kapi.countDown()
                }, null).also { it.connect() }
            }.onFailure { kapi.countDown() }
        }
        kapi.await(6, TimeUnit.SECONDS)
        return runCatching { tarayici?.takeIf { it.isConnected }?.let { MediaController(ctx, it.sessionToken) } }.getOrNull()
    }

    private fun bekle(ms: Long, kosul: () -> Boolean): Boolean {
        val son = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < son) {
            if (kosul()) return true
            SystemClock.sleep(250)
        }
        return kosul()
    }
}

fun erisimVar(ctx: Context): Boolean {
    val k = ComponentName(ctx, OturumErisimi::class.java)
    if (android.os.Build.VERSION.SDK_INT >= 27)
        return ctx.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(k)
    return Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
        ?.split(":")?.any { ComponentName.unflattenFromString(it) == k } == true
}
