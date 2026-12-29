package com.aiconference.app

import android.app.Application
import android.content.Context
import android.media.AudioManager
import com.aiconference.app.audio.SharedPlayback
import com.aiconference.app.tiles.TileManager

class ConferenceApp : Application() {

    lateinit var tileManager: TileManager
        private set

    /** WebView asks this context for audio focus. Null keeps one-tile playback. */
    private var mixingAudio: AudioManager? = null

    override fun onCreate() {
        super.onCreate()
        mixingAudio = SharedPlayback.create(this)
        tileManager = TileManager(this)
    }

    override fun getSystemService(name: String): Any? {
        if (name == Context.AUDIO_SERVICE) {
            mixingAudio?.let { return it }
        }
        return super.getSystemService(name)
    }

    companion object {
        fun tileManager(context: android.content.Context): TileManager =
            (context.applicationContext as ConferenceApp).tileManager
    }
}
