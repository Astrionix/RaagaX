package com.music.raaga.data

import android.content.Context
import androidx.startup.Initializer
import com.music.raaga.data.settings.TvSettings
import com.music.raaga.ui.player.CanvasPlaybackLimits
import com.music.raaga.ui.tv.DeviceType

/**
 * Runs once at process start, before any activity or the playback service, so
 * the TV-only hooks into the shared code are in place whichever of them gets
 * there first. Registered in the TV manifest.
 */
class TvStartup : Initializer<Unit> {
    override fun create(context: Context) {
        TvSettings.init(context)
        TvUsbMusic.install()
        // A looping canvas clip at 24 fps and <= 720px avoids TV OOMs and spares the GPU.
        if (DeviceType.isTv(context)) {
            CanvasPlaybackLimits.maxFrameRate = 24
            CanvasPlaybackLimits.maxSizePx = 720
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
