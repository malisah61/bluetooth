package com.sahin.baglancal

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import kotlin.concurrent.thread

/**
 * Yalnızca eve gelince çalışır: radyoya sayılı kez bağlanmayı dener, sonra kendini kapatır.
 * Sürekli arama BİLEREK yok; kullanıcı istemedi ve radyonun bağlanıp kopmasına yol açıyordu.
 */
class EveServis : Service() {
    companion object {
        @Volatile var ayakta = false
        /** Bir önceki denemeden sonra beklenecek süreler; toplam yaklaşık 15 dakika. */
        val ARALAR = longArrayOf(20_000, 60_000, 180_000, 300_000, 300_000)

        /** acikti: eve gelindiğinde Bluetooth zaten açıktı, Android'in açılıştaki bağlanması yaşanmadı. */
        fun baslat(ctx: Context, acikti: Boolean) {
            val a = Ayar(ctx)
            if (ayakta || !a.evdeBaglan || a.cihazlar.isEmpty() || !btIzni(ctx)) return
            runCatching { ctx.startForegroundService(Intent(ctx, EveServis::class.java).putExtra("acikti", acikti).putExtra("sira", 0)) }
                .onFailure { a.not("Android arka planda bağlanmaya izin vermedi") }
        }

        fun durdur(ctx: Context) { ctx.stopService(Intent(ctx, EveServis::class.java)) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ayakta = true
        CalarServis.kanallar(this)
    }

    override fun onStartCommand(i: Intent?, bayrak: Int, no: Int): Int {
        startForeground(3, Notification.Builder(this, "bekci").setSmallIcon(R.drawable.bildirim)
            .setContentTitle("Eve geldin, radyoya bağlanılıyor").build())
        val sira = i?.getIntExtra("sira", -1) ?: -1
        val acikti = i?.getBooleanExtra("acikti", false) == true
        when {
            sira < 0 -> stopSelf()
            // İlk sırada Android'in kendi bağlanmasına fırsat ver
            sira == 0 -> sirala(1, acikti)
            else -> thread {
                val kilit = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baglancal:eve").apply { acquire(90_000) }
                try {
                    if (!dene(sira, acikti)) stopSelf() else if (ayakta) sirala(sira + 1, acikti)
                } finally { if (kilit.isHeld) kilit.release() }
            }
        }
        return START_NOT_STICKY
    }

    /** Bir daha denenecekse true. */
    private fun dene(sira: Int, acikti: Boolean): Boolean {
        val ayar = Ayar(this)
        if (Bt.adaptor(this)?.isEnabled != true) return false
        val s = RadyoBagla(this).dene()
        if (s == RadyoBagla.Sonuc.BAGLI) return false
        if (s == RadyoBagla.Sonuc.OLMADI) {
            // Telefon doğrudan bağlamaya izin vermiyor. Bluetooth zaten açıktıysa bir kez kapat-aç:
            // Android açılışta son kullanılan ses cihazına kendisi bağlanır.
            if (acikti && sira == 1 && Bt.degistir(this, false)) {
                SystemClock.sleep(1200)
                if (!Bt.degistir(this, true)) ayar.not("Bluetooth yeniden açılamadı")
                else {
                    val son = SystemClock.elapsedRealtime() + 20_000
                    val calar = Calar(this)
                    while (SystemClock.elapsedRealtime() < son) {
                        if (calar.hoparlorVar()) return false
                        SystemClock.sleep(500)
                    }
                }
            }
            ayar.not("Radyo bağlanmadı, arama bitti")
            return false
        }
        if (sira >= ARALAR.size) { ayar.not("Radyo bulunamadı, arama bitti"); return false }
        return true
    }

    private fun niyet(sira: Int, acikti: Boolean) = PendingIntent.getForegroundService(this, 10,
        Intent(this, EveServis::class.java).putExtra("sira", sira).putExtra("acikti", acikti),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun sirala(sira: Int, acikti: Boolean) = getSystemService(AlarmManager::class.java)
        .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + ARALAR[sira - 1], niyet(sira, acikti))

    override fun onDestroy() {
        ayakta = false
        getSystemService(AlarmManager::class.java).cancel(niyet(0, false))
        super.onDestroy()
    }
}
