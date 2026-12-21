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
    private val ayar = Ayar(ctx)

    private fun calan() = ctx.getSystemService(MediaSessionManager::class.java)
        .getActiveSessions(ComponentName(ctx, OturumErisimi::class.java))
        .firstOrNull { it.packageName == Calar.SPOTIFY }?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)

    private fun resim(ad: String) {
        SystemClock.sleep(1500)
        val b = arac.uiAutomation.takeScreenshot() ?: return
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
        arac.uiAutomation.executeShellCommand("input keyevent HOME").close()
        SystemClock.sleep(6000)
        assertTrue(Calar(ctx).cal(Muzik("spotify:playlist:birinci", "Birinci")))
        assertEquals("ekran spotify:playlist:birinci:play", calan())
    }

    @Test fun d_acikSpotifyArkadaDegisir() {
        assertTrue(Calar(ctx).cal(Muzik("spotify:playlist:ikinci", "İkinci")))
        assertEquals("arka spotify:playlist:ikinci", calan())
    }

    @Test fun e_bluetoothAcilirKapanir() {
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
            SystemClock.sleep(27000)
            assertFalse(CalarServis.calisiyor.get())
            assertTrue(ayar.gunluk.first().contains("ses çıkışı açılmadı"))
            CalarServis.baslat(ctx, null)
            SystemClock.sleep(8000)
            assertEquals("arka spotify:playlist:ucuncu", calan())
            resim("2-dolu")
            arac.uiAutomation.executeShellCommand("input swipe 500 1900 500 500 400").close()
            resim("3-orta")
            repeat(3) { arac.uiAutomation.executeShellCommand("input swipe 500 1900 500 300 200").close(); SystemClock.sleep(700) }
            resim("4-alt")
        }
    }
}
