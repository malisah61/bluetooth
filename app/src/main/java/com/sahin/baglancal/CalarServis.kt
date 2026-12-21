package com.sahin.baglancal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Bağlantı kurulduktan sonraki yarım dakikalık işi yapar, müzik başlayınca kapanır. */
class CalarServis : Service() {
    companion object {
        val calisiyor = AtomicBoolean(false)

        fun baslat(ctx: Context, cihaz: String?) {
            val i = Intent(ctx, CalarServis::class.java).putExtra("cihaz", cihaz)
            runCatching { ctx.startForegroundService(i) }
                .onFailure { Ayar(ctx).not("Android arka planda çalışmaya izin vermedi") }
        }

        fun kanallar(ctx: Context) {
            val y = ctx.getSystemService(NotificationManager::class.java)
            y.createNotificationChannel(NotificationChannel("is", "Müzik başlatılırken", NotificationManager.IMPORTANCE_LOW))
            y.createNotificationChannel(NotificationChannel("bekci", "Radyo beklenirken", NotificationManager.IMPORTANCE_MIN))
            y.createNotificationChannel(NotificationChannel("uyari", "Müzik başlatılamadı", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, bayrak: Int, no: Int): Int {
        kanallar(this)
        startForeground(1, Notification.Builder(this, "is").setSmallIcon(R.drawable.bildirim)
            .setContentTitle("Spotify başlatılıyor").build())
        if (!calisiyor.compareAndSet(false, true)) return START_NOT_STICKY
        val cihaz = i?.getStringExtra("cihaz")
        val kilit = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baglancal:cal").apply { acquire(180_000) }
        thread {
            try {
                calis(cihaz)
            } catch (e: Exception) {
                Ayar(this).not("Hata: ${e.message}")
            } finally {
                calisiyor.set(false)
                if (kilit.isHeld) kilit.release()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    /** cihaz boşsa "Şimdi dene" düğmesinden gelinmiştir; hoparlör beklenmez. */
    private fun calis(cihaz: String?) {
        val ayar = Ayar(this)
        val m = ayar.calinacak() ?: return ayar.not("Çalınacak müzik seçilmemiş")
        val sesci = getSystemService(AudioManager::class.java)
        val calar = Calar(this)
        if (cihaz != null) {
            if (sesci.isMusicActive) return ayar.not("$cihaz bağlandı; müzik zaten çalıyordu, dokunulmadı")
            if (!calar.hoparlorBekle()) return ayar.not("$cihaz bağlandı ama ses çıkışı açılmadı")
            if (sesci.mode != AudioManager.MODE_NORMAL) return ayar.not("$cihaz bağlandı; görüşme olduğu için çalınmadı")
            ayar.not("$cihaz bağlandı")
        }
        calar.sesAyarla()
        if (!calar.cal(m, elle = cihaz == null)) {
            val ac = PendingIntent.getActivity(this, 0,
                Intent(Intent.ACTION_VIEW, Uri.parse(m.uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            getSystemService(NotificationManager::class.java).notify(2, Notification.Builder(this, "uyari")
                .setSmallIcon(R.drawable.bildirim).setAutoCancel(true).setContentIntent(ac)
                .setContentTitle("Müzik kendiliğinden başlamadı")
                .setContentText(if (!erisimVar(this) || !android.provider.Settings.canDrawOverlays(this))
                    "Bağlan Çal'da eksik izin var. Listeyi açmak için dokun." else "${m.ad} listesini açmak için dokun").build())
        }
    }
}
