package com.sahin.baglancal

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlin.concurrent.thread

fun izin(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
fun btIzni(ctx: Context) = Build.VERSION.SDK_INT < 31 || izin(ctx, BLUETOOTH_CONNECT)
fun arkaKonumIzni(ctx: Context) =
    izin(ctx, ACCESS_FINE_LOCATION) && (Build.VERSION.SDK_INT < 29 || izin(ctx, ACCESS_BACKGROUND_LOCATION))

/** Seçilen radyo bağlanınca tetiklenir. */
class BaglantiAlici : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        @Suppress("DEPRECATION")
        val c = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        val ayar = Ayar(ctx)
        val secili = ayar.cihazlar.firstOrNull { it.adres == c.address } ?: return
        if (i.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
            val dk = (System.currentTimeMillis() - ayar.baglandi) / 1000
            if (ayar.baglandi > 0) ayar.not("${secili.ad} bağlantısı koptu, " + if (dk < 120) "$dk saniye sürdü" else "${dk / 60} dakika sürdü")
            ayar.baglandi = 0
            return
        }
        if (i.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        ayar.baglandi = System.currentTimeMillis()
        if (!ayar.calAcik) return
        CalarServis.baslat(ctx, secili.ad)
    }
}

/** Ev çevresine girince/çıkınca tetiklenir. */
class KonumAlici : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val o = GeofencingEvent.fromIntent(i) ?: return
        val ayar = Ayar(ctx)
        if (o.hasError()) return ayar.not("Konum kapalı olduğu için ev takibi durdu")
        val is_ = goAsync()
        thread {
            try {
                when (o.geofenceTransition) {
                    Geofence.GEOFENCE_TRANSITION_ENTER -> EvTakibi.geldi(ctx)
                    Geofence.GEOFENCE_TRANSITION_EXIT -> EvTakibi.cikti(ctx)
                }
            } finally { is_.finish() }
        }
    }
}

/** Telefon açılınca, uygulama güncellenince ve günde iki kez ev takibini tazeler. */
class YenileAlici : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        EvTakibi.kur(ctx)
    }
}

object Bt {
    fun adaptor(ctx: Context): BluetoothAdapter? = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    /** Uygulama Android 12'yi hedeflediği için yeni sürümlerde de çalışır (bkz. build.gradle.kts). */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun degistir(ctx: Context, ac: Boolean): Boolean {
        val a = adaptor(ctx) ?: return false
        if (!btIzni(ctx)) return false
        if (a.isEnabled == ac) return true
        if (!runCatching { if (ac) a.enable() else a.disable() }.getOrDefault(false)) return false
        val son = SystemClock.elapsedRealtime() + 8000
        while (SystemClock.elapsedRealtime() < son && a.isEnabled != ac) SystemClock.sleep(200)
        return a.isEnabled == ac
    }

    @SuppressLint("MissingPermission")
    fun eslesmis(ctx: Context): List<Cihaz> {
        if (!btIzni(ctx)) return emptyList()
        return runCatching {
            adaptor(ctx)?.bondedDevices.orEmpty().map { Cihaz(it.address, it.name ?: it.address) }.sortedBy { it.ad }
        }.getOrDefault(emptyList())
    }
}

object EvTakibi {
    fun geldi(ctx: Context) {
        val ayar = Ayar(ctx)
        if (!ayar.evAcik) return
        if (Bt.adaptor(ctx)?.isEnabled == true) {
            ayar.not("Eve gelindi, Bluetooth zaten açıktı")
            return EveServis.baslat(ctx, acikti = true)
        }
        val acildi = Bt.degistir(ctx, true)
        ayar.not(if (acildi) "Eve gelindi, Bluetooth açıldı" else "Eve gelindi ama Bluetooth açılamadı")
        if (acildi) EveServis.baslat(ctx, acikti = false)
    }

    fun cikti(ctx: Context) {
        EveServis.durdur(ctx)
        val ayar = Ayar(ctx)
        if (!ayar.evAcik || !ayar.cikincaKapat || Bt.adaptor(ctx)?.isEnabled != true) return
        // Arabada ya da kulaklıkta müzik dinlenirken bağlantıyı koparma
        if (Calar(ctx).hoparlorVar()) return ayar.not("Evden çıkıldı, bir cihaz bağlı olduğu için Bluetooth açık kaldı")
        if (Bt.degistir(ctx, false)) ayar.not("Evden çıkıldı, Bluetooth kapatıldı")
    }

    private fun niyet(ctx: Context) = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, KonumAlici::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)

    /** Ayarlara göre ev takibini kurar ya da kaldırır. */
    @SuppressLint("MissingPermission")
    fun kur(ctx: Context, sonuc: (Boolean) -> Unit = {}) {
        val c = ctx.applicationContext
        val ayar = Ayar(c)
        val ev = ayar.ev
        val servis = LocationServices.getGeofencingClient(c)
        val alarm = c.getSystemService(AlarmManager::class.java)
        val tazele = PendingIntent.getBroadcast(c, 8, Intent(c, YenileAlici::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (!ayar.evAcik || ev == null || !arkaKonumIzni(c)) {
            servis.removeGeofences(niyet(c))
            alarm.cancel(tazele)
            return sonuc(false)
        }
        val cember = Geofence.Builder().setRequestId("ev")
            .setCircularRegion(ev.enlem, ev.boylam, ayar.yaricap.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setNotificationResponsiveness(0)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()
        // Kurulduğu anda tetiklenmesin; yalnızca gerçekten eve gelince
        val istek = GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(cember).build()
        servis.addGeofences(istek, niyet(c))
            .addOnSuccessListener { sonuc(true) }
            .addOnFailureListener { ayar.not("Ev takibi kurulamadı, konum açık mı?"); sonuc(false) }
        alarm.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_HALF_DAY, AlarmManager.INTERVAL_HALF_DAY, tazele)
    }
}
