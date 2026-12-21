package com.sahin.baglancal

import android.bluetooth.BluetoothDevice
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AkisTesti {
    private val arac = InstrumentationRegistry.getInstrumentation()
    private val ctx = arac.targetContext
    // Varsayılan hâli erişilebilirlik servislerini kapatır
    private val oto = arac.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val ayar = Ayar(ctx)

    private fun calan() = ctx.getSystemService(MediaSessionManager::class.java)
        .getActiveSessions(ComponentName(ctx, OturumErisimi::class.java))
        .firstOrNull { it.packageName == Calar.SPOTIFY }?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)

    private fun resim(ad: String) {
        SystemClock.sleep(1500)
        val b = oto.takeScreenshot() ?: return
        File(ctx.getExternalFilesDir(null), "$ad.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun a_baglantiCozme() {
        assertEquals("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M", Baglanti.uriBul("Dinle https://open.spotify.com/intl-tr/playlist/37i9dQZF1DXcBWIGoYBM5M?si=ab"))
        assertEquals("spotify:album:abc1", Baglanti.uriBul("spotify:album:abc1"))
        assertNull(Baglanti.uriBul("https://example.com/playlist/12"))
        android.util.Log.i("BaglanCal", "oembed: " + Baglanti.coz("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"))
    }

    @Test fun b_bosEkran() {
        ActivityScenario.launch(MainActivity::class.java).use { resim("1-bos") }
    }

    /** Uygulama arka plandayken, ekranda başka bir şey varken. */
    @Test fun c_kapaliSpotifyBaslar() {
        ayar.oneGel = true
        oto.executeShellCommand("input keyevent HOME").close()
        SystemClock.sleep(6000)
        assertTrue(Calar(ctx).cal(Muzik("spotify:playlist:birinci", "Birinci")))
        assertEquals("ekran spotify:playlist:birinci:play", calan())
    }

    @Test fun d_acikSpotifyArkadaDegisir() {
        ayar.tutan = ""
        assertTrue(Calar(ctx).cal(Muzik("spotify:playlist:ikinci", "İkinci")))
        assertEquals("arka spotify:playlist:ikinci", calan())
    }

    private fun kabuk(k: String) = String(android.os.ParcelFileDescriptor.AutoCloseInputStream(oto.executeShellCommand(k)).use { it.readBytes() })
    private fun ondeSpotify() = kabuk("dumpsys activity activities").lines().any { "topResumedActivity" in it && Calar.SPOTIFY in it }

    private fun dene(liste: String, beklenen: String) {
        val oldu = Calar(ctx).cal(Muzik("spotify:playlist:$liste", liste))
        assertTrue(ayar.tani, oldu)
        assertEquals(ayar.tani, beklenen, calan())
    }

    @Test fun d2_kimlikle() = dene("kimlik1", "kimlik spotify:playlist:kimlik1")
    @Test fun d3_aramaKomutuyla() = dene("arama1", "arama spotify:playlist:arama1:play")

    @Test fun d4_dugmeyeBasarak() {
        // Test başlarken uygulama durdurulduğu için izin burada verilir
        kabuk("settings put secure enabled_accessibility_services ${ctx.packageName}/${ctx.packageName}.DugmeServisi")
        kabuk("settings put secure accessibility_enabled 1")
        val son = SystemClock.uptimeMillis() + 15000
        while (DugmeServisi.ben == null && SystemClock.uptimeMillis() < son) SystemClock.sleep(300)
        assertNotNull("erişilebilirlik servisi bağlanmadı", DugmeServisi.ben)
        ayar.tutan = ""
        dene("dugme1", "dugme spotify:playlist:dugme1")
        // İkinci sefer doğrudan düğmeye gitmeli
        val bas = SystemClock.uptimeMillis()
        dene("dugme2", "dugme spotify:playlist:dugme2")
        assertTrue("çok yavaş", SystemClock.uptimeMillis() - bas < 12000)
    }

    /** Hiçbir yol tutmazsa kaldığı yerden sürdürür, alttaki küçük oynatıcıya basmaz. */
    @Test fun d5_kaldigiYerden() {
        dene("olmaz1", "dugme spotify:playlist:dugme2")
        assertTrue(ayar.gunluk.first().contains("kaldığı yerden"))
    }

    @Test fun b2_onaydanDonus() {
        fun don(ek: String) = ActivityScenario.launch<MainActivity>(Intent(Intent.ACTION_VIEW,
            android.net.Uri.parse(Resmi.DONUS + "?" + ek)).setPackage(ctx.packageName)).use { s ->
            SystemClock.sleep(1500)
            var d = ""
            s.onActivity { d = it.resmiDurum }
            d
        }
        ayar.kimlik = "0123456789abcdef0123456789abcdef"
        ayar.onayDurumu = "dogru"
        assertEquals("", don("code=x&state=yanlis"))
        assertTrue(don("error=access_denied&state=dogru").contains("access_denied"))
        ayar.onayDurumu = "dogru"
        assertTrue(don("code=x&state=dogru").startsWith("Olmadı")) // sahte Spotify bağlanamaz ama denenmiş olmalı
        assertEquals("", ayar.onayDurumu)
        ayar.kimlik = ""
    }

    /** Ekran kapalıyken: Spotify öne gelmeden seçilen liste, komut tutmazsa kaldığı yerden. */
    @Test fun d6_kilitliykenOneGelmeden() {
        ayar.oneGel = false
        ayar.tutan = ""
        ayar.kimlik = "0123456789abcdef0123456789abcdef" // resmî bağlantı yoksa takılmadan devam etmeli
        kabuk("input keyevent HOME")
        SystemClock.sleep(6000)
        kabuk("input keyevent SLEEP")
        SystemClock.sleep(2500)
        assertFalse(ctx.getSystemService(android.os.PowerManager::class.java).isInteractive)
        dene("kilitli1", "arka spotify:playlist:kilitli1")
        assertFalse(ondeSpotify())
        dene("olmaz2", "arka spotify:playlist:kilitli1")
        assertEquals("surdur", ayar.tutan)
        assertFalse(ondeSpotify())
        assertFalse("ekran açıldı", ctx.getSystemService(android.os.PowerManager::class.java).isInteractive)
        ayar.kimlik = ""
        kabuk("input keyevent WAKEUP")
        kabuk("wm dismiss-keyguard")
        SystemClock.sleep(1500)
    }

    @Test fun e_bluetoothAcilirKapanir() {
        ayar.tutan = ""
        assertNotNull("emülatörde Bluetooth yok", Bt.adaptor(ctx))
        assertTrue("kapatma", Bt.degistir(ctx, false))
        assertFalse(Bt.adaptor(ctx)!!.isEnabled)
        ayar.evAcik = true
        EvTakibi.geldi(ctx)
        assertTrue("eve gelince açma", Bt.adaptor(ctx)!!.isEnabled)
    }

    @Test fun f_evTakibiKurulur() {
        ayar.ev = Ev(41.0082, 28.9784)
        val k = CountDownLatch(1)
        var oldu = false
        EvTakibi.kur(ctx) { oldu = it; k.countDown() }
        assertTrue(k.await(30, TimeUnit.SECONDS))
        assertTrue("geofence", oldu)
    }

    /** Radyo kapalıyken: çökmeden "yok" demeli, Bluetooth'u kapatıp açmamalı, bekçi ayakta kalmalı. */
    @Test fun f2_radyoKapaliyken() {
        ayar.cihazlar = listOf(Cihaz("00:11:22:33:44:55", "Kapalı Radyo"))
        val s = RadyoBagla(ctx).dene()
        android.util.Log.i("BaglanCal", "radyo sonucu: $s / ${ayar.radyoTani}")
        assertNotEquals(ayar.radyoTani, RadyoBagla.Sonuc.BAGLI, s)
        assertFalse(ayar.radyoTani.contains("kapatılıp"))
        assertTrue(Bt.adaptor(ctx)!!.isEnabled)
        // Uygulamayı açmak arama başlatmamalı
        ActivityScenario.launch(MainActivity::class.java).use { SystemClock.sleep(3000) }
        assertFalse(EveServis.ayakta)
    }

    /** Eve gelince Bluetooth açılır, sayılı deneme yapılır ve arama kendiliğinden biter. */
    @Test fun f3_eveGelince() {
        ayar.evAcik = true
        ayar.evdeBaglan = true
        for (acikti in listOf(false, true)) {
            assertTrue(Bt.degistir(ctx, acikti))
            EvTakibi.geldi(ctx)
            SystemClock.sleep(1500)
            assertTrue("başlamadı", EveServis.ayakta)
            val son = SystemClock.uptimeMillis() + 150_000
            while (EveServis.ayakta && SystemClock.uptimeMillis() < son) SystemClock.sleep(500)
            assertFalse("arama bitmedi", EveServis.ayakta)
            assertTrue(ayar.gunluk.first(), ayar.gunluk.first().contains("arama bitti"))
            assertTrue("Bluetooth kapalı kaldı", Bt.adaptor(ctx)!!.isEnabled)
        }
    }

    @Test fun g_yalnizSeciliCihazTetikler() {
        val a = Bt.adaptor(ctx)!!
        ayar.muzikEkle(Muzik("spotify:playlist:ucuncu", "Yol Şarkıları"))
        ayar.cihazlar = listOf(Cihaz("00:11:22:33:44:55", "Salon Radyosu"))
        fun baglan(adres: String) = BaglantiAlici().onReceive(ctx, Intent(BluetoothDevice.ACTION_ACL_CONNECTED)
            .putExtra(BluetoothDevice.EXTRA_DEVICE, a.getRemoteDevice(adres)))
        ActivityScenario.launch(MainActivity::class.java).use {
            baglan("AA:11:22:33:44:55")
            SystemClock.sleep(1500)
            assertFalse(CalarServis.calisiyor.get())
            baglan("00:11:22:33:44:55")
            SystemClock.sleep(1500)
            assertTrue(CalarServis.calisiyor.get())
            // Gerçek hoparlör yok: telefon hoparlöründen çalmamalı
            SystemClock.sleep(47000)
            assertFalse(CalarServis.calisiyor.get())
            assertTrue(ayar.gunluk.first().contains("ses çıkışı açılmadı"))
            CalarServis.baslat(ctx, null)
            SystemClock.sleep(8000)
            assertEquals("arka spotify:playlist:ucuncu", calan())
            resim("2-dolu")
            oto.executeShellCommand("input swipe 500 1900 500 500 400").close()
            resim("3-orta")
            repeat(3) { oto.executeShellCommand("input swipe 500 1900 500 300 200").close(); SystemClock.sleep(700) }
            resim("4-alt")
        }
    }
}
