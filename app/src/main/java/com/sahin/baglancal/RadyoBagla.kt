package com.sahin.baglancal

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Seçili radyoya bağlanmayı dener. Arka iş parçacığında çağrılmalı.
 * 1) Gizli A2DP connect komutu (bazı telefonlarda uygulamalara kapalı).
 * 2) Radyo açık mı diye yoklanır; açıksa Bluetooth bir kez kapatılıp açılır, çünkü Android
 *    açılışta en son kullanılan ses cihazına kendisi bağlanır.
 */
@SuppressLint("MissingPermission")
class RadyoBagla(private val ctx: Context) {
    enum class Sonuc { BAGLI, YOK, OLMADI, UYGUNSUZ }

    companion object {
        private val mesgul = AtomicBoolean(false)
    }

    private val ayar = Ayar(ctx)
    private val calar = Calar(ctx)
    private val adimlar = mutableListOf<String>()
    private fun adim(s: String) { adimlar += s; android.util.Log.i("BaglanCal", "  radyo: $s") }

    /**
     * elle: kullanıcı düğmeye bastı. Yoklama ve Bluetooth'u kapatıp açma YALNIZCA o zaman yapılır;
     * arka planda yapılınca radyo sürekli bağlanıp kopuyordu.
     */
    fun dene(elle: Boolean = false): Sonuc {
        if (!mesgul.compareAndSet(false, true)) return Sonuc.UYGUNSUZ
        return try {
            calis(elle)
        } catch (e: Exception) {
            adim("hata: ${e.message}"); Sonuc.OLMADI
        } finally {
            if (adimlar.isNotEmpty()) ayar.radyoTani = adimlar.joinToString("\n")
            mesgul.set(false)
        }
    }

    private fun calis(elle: Boolean): Sonuc {
        val a = Bt.adaptor(ctx) ?: return Sonuc.UYGUNSUZ
        if (!btIzni(ctx) || !a.isEnabled) return Sonuc.UYGUNSUZ
        if (ctx.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return Sonuc.UYGUNSUZ
        val cihazlar = ayar.cihazlar.map { it to a.getRemoteDevice(it.adres) }
        if (cihazlar.isEmpty()) return Sonuc.UYGUNSUZ
        if (calar.hoparlorVar()) return Sonuc.BAGLI // radyo ya da kulaklık zaten bağlı, karışma

        val vekil = vekil() ?: return Sonuc.UYGUNSUZ
        var reddedildi = false
        try {
            for ((c, d) in cihazlar) {
                val durum = vekil.getConnectionState(d)
                if (durum == BluetoothProfile.STATE_CONNECTED) return Sonuc.BAGLI
                // Bağlantı kuruluyor ya da kapanıyor: araya girme
                if (durum != BluetoothProfile.STATE_DISCONNECTED || (!elle && hatAcik(d))) return Sonuc.UYGUNSUZ
                val kabul = try {
                    BluetoothA2dp::class.java.getMethod("connect", BluetoothDevice::class.java).invoke(vekil, d) == true
                } catch (e: Exception) {
                    adim("doğrudan bağlama kapalı (${(e.cause ?: e).javaClass.simpleName})"); false
                }
                if (kabul && bekle(9000) { vekil.getConnectionState(d) == BluetoothProfile.STATE_CONNECTED }) {
                    adim("doğrudan bağlandı"); ayar.not("${c.ad} kendiliğinden bağlandı"); return Sonuc.BAGLI
                }
                if (!elle) { adim(if (kabul) "${c.ad} açık değil" else "doğrudan bağlama komutu kabul edilmedi"); if (!kabul) reddedildi = true; continue }
                if (!yakinda(d)) { adim("${c.ad} açık değil ya da uzakta"); continue }
                // Bağlantı kurulunca bazı radyolar gerisini kendisi tamamlar
                if (bekle(4000) { calar.hoparlorVar() }) {
                    adim("yoklayınca bağlandı"); ayar.not("${c.ad} kendiliğinden bağlandı"); return Sonuc.BAGLI
                }
                adim("${c.ad} açık, Bluetooth kapatılıp açılıyor")
                if (!Bt.degistir(ctx, false)) return Sonuc.OLMADI
                SystemClock.sleep(1200)
                if (!Bt.degistir(ctx, true)) { ayar.not("Bluetooth yeniden açılamadı"); return Sonuc.OLMADI }
                val oldu = bekle(20_000) { calar.hoparlorVar() }
                adim(if (oldu) "kapat-aç ile bağlandı" else "kapat-aç da bağlamadı")
                ayar.not(if (oldu) "${c.ad} kendiliğinden bağlandı" else "${c.ad} açık ama bağlanmadı")
                return if (oldu) Sonuc.BAGLI else Sonuc.OLMADI
            }
        } finally { runCatching { a.closeProfileProxy(BluetoothProfile.A2DP, vekil) } }
        return if (reddedildi) Sonuc.OLMADI else Sonuc.YOK
    }

    /** Müzik dışında (örneğin arama profiliyle) bağlıysa da dokunma. */
    private fun hatAcik(d: BluetoothDevice) =
        runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(d) == true }.getOrDefault(false)

    /** Radyo açık ve menzildeyse kısa bir bağlantı kurulur; kapalıysa hiçbir şey olmaz. */
    private fun yakinda(d: BluetoothDevice): Boolean {
        val kapi = CountDownLatch(1)
        val alici = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                @Suppress("DEPRECATION")
                if (i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?.address == d.address) kapi.countDown()
            }
        }
        ctx.registerReceiver(alici, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED))
        return try {
            d.fetchUuidsWithSdp() && kapi.await(9, TimeUnit.SECONDS)
        } finally { ctx.unregisterReceiver(alici) }
    }

    private fun vekil(): BluetoothA2dp? {
        val kapi = CountDownLatch(1)
        var v: BluetoothA2dp? = null
        Handler(Looper.getMainLooper()).post {
            val oldu = Bt.adaptor(ctx)?.getProfileProxy(ctx, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(p: Int, x: BluetoothProfile) { v = x as? BluetoothA2dp; kapi.countDown() }
                override fun onServiceDisconnected(p: Int) {}
            }, BluetoothProfile.A2DP)
            if (oldu != true) kapi.countDown()
        }
        kapi.await(5, TimeUnit.SECONDS)
        return v
    }

    private fun bekle(ms: Long, kosul: () -> Boolean): Boolean {
        val son = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < son) {
            if (kosul()) return true
            SystemClock.sleep(300)
        }
        return kosul()
    }
}
