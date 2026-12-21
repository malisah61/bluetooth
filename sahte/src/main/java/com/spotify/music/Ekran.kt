package com.spotify.music

import android.app.Activity
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageButton

class Ekran : Activity() {
    companion object { var oturum: MediaSession? = null }

    private fun durum(cal: Boolean, ad: String?) = oturum!!.run {
        if (ad != null) setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, ad).build())
        setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_FROM_URI)
            .setState(if (cal) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, 0, 1f).build())
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (oturum == null) oturum = MediaSession(applicationContext, "sahte").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPause() = durum(false, null)
                override fun onPlay() = durum(true, null)
                override fun onPlayFromUri(u: Uri, e: Bundle?) { if (dinler(u.toString())) durum(true, "arka $u") }
                override fun onPlayFromMediaId(k: String, e: Bundle?) { if (dinler(k) || "kimlik" in k) durum(true, "kimlik $k") }
            })
            isActive = true
        }
        geldi(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); geldi(i) }
    // Adında bunlar geçen listeler gerçek Spotify'ın inatçı hâllerini taklit eder
    private fun dinler(u: String) = listOf("kimlik", "arama", "dugme", "olmaz").none { it in u }

    private fun geldi(i: Intent) {
        val u = i.dataString ?: return
        val ara = i.action != Intent.ACTION_VIEW
        val cal = u.endsWith(":play") && (dinler(u) || (ara && "arama" in u))
        if (cal) durum(true, (if (ara) "arama " else "ekran ") + u)
        else if (oturum!!.controller.playbackState == null) durum(false, "eski")
        val kutu = FrameLayout(this)
        fun dugme(yer: Int, ad: String, is_: () -> Unit) = kutu.addView(ImageButton(this).apply {
            contentDescription = ad
            setOnClickListener { is_() }
        }, FrameLayout.LayoutParams(200, 200, yer))
        if ("olmaz" !in u) dugme(Gravity.CENTER, "Çalma listesini çal") { durum(true, "dugme $u") }
        dugme(Gravity.BOTTOM, "Çal") { durum(true, "eski") }
        setContentView(kutu)
    }
}
