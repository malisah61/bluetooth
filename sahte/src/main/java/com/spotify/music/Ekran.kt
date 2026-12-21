package com.spotify.music

import android.app.Activity
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle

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
                override fun onPlayFromUri(u: Uri, e: Bundle?) = durum(true, "arka $u")
            })
            isActive = true
        }
        geldi(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); geldi(i) }
    private fun geldi(i: Intent) { i.dataString?.let { durum(it.endsWith(":play"), "ekran $it") } }
}
