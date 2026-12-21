package com.sahin.baglancal

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.OfflineModeException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Spotify'ın resmî App Remote eklentisi: ekran açmadan, telefon kilitliyken de belirli bir listeyi başlatır. */
object Resmi {
    const val DONUS = "baglancal://giris"
    const val PAKET = "com.sahin.baglancal"
    /** app/baglancal.jks imzasının parmak izi */
    const val PARMAK = "DC:7C:6F:CB:45:58:16:36:5D:20:9D:92:FB:81:69:AF:51:0E:30:1A"

    class Sonuc(val uzak: SpotifyAppRemote?, val hata: String, val onaysiz: Boolean = false)

    /** Arka iş parçacığında çağrılmalı. ekranli: Spotify onay ekranını gösterebilir. */
    fun baglan(ctx: Context, kimlik: String, ekranli: Boolean, saniye: Long): Sonuc {
        val kapi = CountDownLatch(1)
        val sonuc = AtomicReference<Sonuc?>(null)
        fun bitir(s: Sonuc) {
            // Süre dolduktan sonra gelen bağlantı açık kalmasın
            if (!sonuc.compareAndSet(null, s)) s.uzak?.let { SpotifyAppRemote.disconnect(it) }
            kapi.countDown()
        }
        Handler(Looper.getMainLooper()).post {
            try {
                SpotifyAppRemote.connect(ctx,
                    ConnectionParams.Builder(kimlik).setRedirectUri(DONUS).showAuthView(ekranli).build(),
                    object : Connector.ConnectionListener {
                        override fun onConnected(u: SpotifyAppRemote) = bitir(Sonuc(u, ""))
                        override fun onFailure(t: Throwable) = bitir(Sonuc(null, acikla(t), t is UserNotAuthorizedException))
                    })
            } catch (e: Exception) { bitir(Sonuc(null, acikla(e))) }
        }
        kapi.await(saniye, TimeUnit.SECONDS)
        sonuc.compareAndSet(null, Sonuc(null, "Spotify yanıt vermedi"))
        return sonuc.get()!!
    }

    /** Onayı tarayıcıda verdirir. Onay hesaba işlendiği için dönen kod kullanılmaz ve saklanmaz. */
    fun onayAdresi(kimlik: String, durum: String): Uri = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
        .appendQueryParameter("client_id", kimlik)
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("redirect_uri", DONUS)
        .appendQueryParameter("scope", "app-remote-control")
        .appendQueryParameter("state", durum)
        .appendQueryParameter("show_dialog", "true")
        .build()

    fun kapat(u: SpotifyAppRemote) = Handler(Looper.getMainLooper()).post { runCatching { SpotifyAppRemote.disconnect(u) } }

    /** Boş dönerse müzik başladı; doluysa hata. */
    fun cal(u: SpotifyAppRemote, uri: String): String? {
        val r = u.playerApi.play(uri).await(10, TimeUnit.SECONDS)
        if (!r.isSuccessful) return r.errorMessage ?: "komut kabul edilmedi"
        repeat(16) {
            val d = u.playerApi.playerState.await(2, TimeUnit.SECONDS)
            if (d.isSuccessful && d.data?.isPaused == false) return null
            Thread.sleep(500)
        }
        return "komut kabul edildi ama müzik başlamadı"
    }

    private fun acikla(t: Throwable) = when (t) {
        is UserNotAuthorizedException -> "Spotify onayı eksik ya da kayıt bilgileri tutmuyor (${t.message?.take(160)})"
        is NotLoggedInException -> "Spotify'da oturum açık değil"
        is OfflineModeException -> "Spotify çevrimdışı modda"
        is CouldNotFindSpotifyApp -> "Spotify bulunamadı"
        else -> "${t.javaClass.simpleName}: ${t.message?.take(120)}"
    }
}
