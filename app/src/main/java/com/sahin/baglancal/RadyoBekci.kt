package com.sahin.baglancal

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import kotlin.concurrent.thread

/** Radyonun açılmasını bekler: ekran açılınca hemen, ekran açıkken dakikada bir, kapalıyken üç dakikada bir yoklar. */
class RadyoBekci : Service() {
    companion object {
        @Volatile var ayakta = false
        private const val KISA = 3 * 60_000L
        private const val MOLA = 30 * 60_000L

        /** Kopuştan sonra aramaya ne kadar ara verilecek. Kısa süren bağlantılar üst üste gelirse uzun mola. */
        fun ara(surdu: Long, kisaKopus: Int) = if (surdu < KISA && kisaKopus >= 2) MOLA else 60_000L

        /** Ayara göre bekçiyi başlatır ya da durdurur. */
        fun ayarla(ctx: Context) {
            val a = Ayar(ctx)
            val i = Intent(ctx, RadyoBekci::class.java)
            if (a.kendiBaglan && a.cihazlar.isNotEmpty() && btIzni(ctx)) {
                if (!ayakta) runCatching { ctx.startForegroundService(i) }
            } else ctx.stopService(i)
        }
    }

    private var baglandi = 0L
    private var kisaKopus = 0
    private var molaBitis = 0L
    private var sonDeneme = 0L

    private val alici = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> dene(20_000)
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    // Android açılışta kendisi bağlanır, ona fırsat ver
                    if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_ON) sirala(15_000)
                BluetoothDevice.ACTION_ACL_CONNECTED -> if (radyo(i) != null) baglandi = SystemClock.elapsedRealtime()
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> radyo(i)?.let { koptu(it) }
            }
        }

        private fun radyo(i: Intent): Cihaz? {
            @Suppress("DEPRECATION")
            val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return null
            return Ayar(this@RadyoBekci).cihazlar.firstOrNull { it.adres == d.address }
        }
    }

    private fun koptu(c: Cihaz) {
        val simdi = SystemClock.elapsedRealtime()
        val surdu = if (baglandi == 0L) Long.MAX_VALUE else simdi - baglandi
        kisaKopus = if (surdu < KISA) kisaKopus + 1 else 0
        val bekle = ara(surdu, kisaKopus)
        molaBitis = simdi + bekle
        val biz = simdi - Bt.sonKapatma < 30_000
        Ayar(this).not("${c.ad} bağlantısı koptu" +
            (if (baglandi != 0L) ", ${surdu / 1000} saniye sürdü" else "") +
            (if (biz) " (Bluetooth'u uygulama kapattı)" else "") +
            if (bekle == MOLA) "; arama yarım saat durduruldu" else "")
        baglandi = 0L
        sirala(bekle)
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ayakta = true
        CalarServis.kanallar(this)
        registerReceiver(alici, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        })
    }

    override fun onStartCommand(i: Intent?, bayrak: Int, no: Int): Int {
        val ad = Ayar(this).cihazlar.joinToString { it.ad }
        startForeground(3, Notification.Builder(this, "bekci").setSmallIcon(R.drawable.bildirim)
            .setContentTitle("$ad açılınca bağlanılacak")
            .setContentIntent(PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build())
        dene(5_000)
        return START_STICKY
    }

    override fun onDestroy() {
        ayakta = false
        unregisterReceiver(alici)
        getSystemService(AlarmManager::class.java).cancel(niyet())
        super.onDestroy()
    }

    private fun niyet() = PendingIntent.getForegroundService(this, 9, Intent(this, RadyoBekci::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun sirala(ms: Long) = getSystemService(AlarmManager::class.java)
        .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + ms, niyet())

    private fun dene(enAz: Long) {
        val simdi = SystemClock.elapsedRealtime()
        if (simdi < molaBitis) return sirala(molaBitis - simdi)
        if (sonDeneme != 0L && simdi - sonDeneme < enAz) return
        sonDeneme = simdi
        val guc = getSystemService(PowerManager::class.java)
        val kilit = guc.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baglancal:radyo").apply { acquire(70_000) }
        thread {
            try {
                RadyoBagla(this).dene()
            } finally {
                if (ayakta) sirala(if (guc.isInteractive) 60_000 else 180_000)
                if (kilit.isHeld) kilit.release()
            }
        }
    }
}
