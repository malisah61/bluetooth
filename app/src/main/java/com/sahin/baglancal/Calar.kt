package com.sahin.baglancal

import android.app.NotificationManager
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

    fun cal(m: Muzik): Boolean {
        if (!kurulu()) { ayar.not("Spotify telefonda kurulu değil"); return false }
        try {
            val yollar = listOf("arka planda" to { arkadan(m) }, "ekranı açarak" to { ekrandan(m) })
            for ((ad, yol) in if (ayar.ekranla) yollar.reversed() else yollar) {
                if (yol()) {
                    ayar.not("Çalıyor: ${m.ad} ($ad)")
                    return true
                }
            }
        } finally {
            tarayici?.let { t -> ana.post { runCatching { t.disconnect() } } }
        }
        ayar.not("Başlatılamadı: ${m.ad}")
        return false
    }

    fun kurulu() = runCatching { ctx.packageManager.getPackageInfo(SPOTIFY, 0) }.isSuccess

    fun hoparlorVar() = sesci.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }

    fun hoparlorBekle() = bekle(25_000) { hoparlorVar() }

    fun sesAyarla() {
        val y = ayar.ses
        if (y <= 0) return
        val en = sesci.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        runCatching { sesci.setStreamVolume(AudioManager.STREAM_MUSIC, (en * y / 100).coerceAtLeast(1), 0) }
    }

    private fun arkadan(m: Muzik): Boolean {
        var c = oturum() ?: tarayiciyla()
        if (c == null && erisimVar(ctx)) {
            // Spotify kapalı: sistemin "çal" tuşu en son çalan oynatıcıyı uyandırır
            for (e in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                sesci.dispatchMediaKeyEvent(KeyEvent(e, KeyEvent.KEYCODE_MEDIA_PLAY))
            bekle(7000) { oturum() != null }
            c = oturum()
        }
        return c != null && uriCal(c, m)
    }

    private fun ekrandan(m: Muzik): Boolean {
        if (!Settings.canDrawOverlays(ctx)) return false
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(m.uri + ":play")).setPackage(SPOTIFY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://" + ctx.packageName))
        // Eski müzik çalıyorsa durdur ki aşağıdaki denetim yanılmasın
        oturum()?.let { sustur(it) }
        if (runCatching { ctx.startActivity(i) }.isFailure) return false
        if (bekle(9000) { caliyor(oturum()) }) return true
        // Liste açıldı ama başlamadıysa artık açık olan oynatıcıya doğrudan söyle
        val c = oturum() ?: return false
        return uriCal(c, m)
    }

    private fun uriCal(c: MediaController, m: Muzik): Boolean {
        sustur(c)
        c.transportControls.playFromUri(Uri.parse(m.uri), null)
        return bekle(9000) { caliyor(c) }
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
