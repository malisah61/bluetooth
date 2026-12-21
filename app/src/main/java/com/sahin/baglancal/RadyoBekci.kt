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

        /** Ayara göre bekçiyi başlatır ya da durdurur. */
        fun ayarla(ctx: Context) {
            val a = Ayar(ctx)
            val i = Intent(ctx, RadyoBekci::class.java)
            if (a.kendiBaglan && a.cihazlar.isNotEmpty() && btIzni(ctx)) {
                if (!ayakta) runCatching { ctx.startForegroundService(i) }
            } else ctx.stopService(i)
        }
    }

    private var olmadi = 0
    private var sonDeneme = 0L

    private val alici = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> dene(20_000)
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    // Android açılışta kendisi bağlanır, ona fırsat ver
                    if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_ON) sirala(15_000)
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> sirala(60_000)
            }
        }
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
        if (sonDeneme != 0L && simdi - sonDeneme < enAz) return
        sonDeneme = simdi
        val guc = getSystemService(PowerManager::class.java)
        val kilit = guc.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baglancal:radyo").apply { acquire(70_000) }
        thread {
            try {
                val s = RadyoBagla(this).dene()
                olmadi = if (s == RadyoBagla.Sonuc.OLMADI) olmadi + 1 else 0
            } finally {
                if (ayakta) sirala(when {
                    olmadi >= 2 -> 600_000 // radyo açık ama bağlanmıyor: ısrar edip pili yeme
                    guc.isInteractive -> 60_000
                    else -> 180_000
                })
                if (kilit.isHeld) kilit.release()
            }
        }
    }
}
