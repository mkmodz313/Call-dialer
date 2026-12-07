package com.mkmodz.ultradialer

import android.app.Application
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.ui.AppState

class MkApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        // Start loading contacts + call history now, so every tab is already filled when it opens.
        AppState.get(this).preload()
        // Decode the two bundled pictures once, off the main thread, so the first screen and every overlay open smoothly.
        Thread {
            runCatching { com.mkmodz.ultradialer.ui.AvatarCache.get(this) }
            runCatching { com.mkmodz.ultradialer.ui.HomeBgCache.get(this) }
        }.start()
    }
}
