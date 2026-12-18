package com.epicenter.player.audio

import android.app.Application
import androidx.media3.common.util.UnstableApi
import com.epicenter.player.library.MusicLibrary

@UnstableApi
class EpicenterApp : Application() {
    lateinit var engine: AudioEngine
        private set
    lateinit var library: MusicLibrary
        private set

    override fun onCreate() {
        super.onCreate()
        engine = AudioEngine(this)
        library = MusicLibrary(this)
        engine.library = library
    }
}
