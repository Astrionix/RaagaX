package com.music.raaga.data.connect

import android.content.Context
import androidx.media3.session.MediaController

/**
 * Thin Android lifecycle entry point over [LanConnect] (LAN-only encrypted WebSocket Connect).
 */
object AndroidConnect {
    @Volatile
    var appContext: Context? = null

    val manager: LanConnect get() = LanConnect

    @Volatile
    var controller: MediaController? = null
        set(value) {
            field = value
            LanConnect.attachController(value)
        }

    fun init(context: Context) {
        appContext = context.applicationContext
        LanConnect.init(context.applicationContext)
    }

    fun start() {
        val ctx = appContext
        if (ctx != null) LanConnect.init(ctx)
        LanConnect.startIfEnabled()
    }
}
