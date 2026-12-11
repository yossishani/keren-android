package com.kerenarbel.app

import android.app.Application
import android.content.Context
import com.kerenarbel.app.data.Api
import com.kerenarbel.app.data.MessageCheck
import com.kerenarbel.app.library.Library
import com.kerenarbel.app.player.PlayerHub

/** The app's single instances: the API client, the library and the player's controller. */
class App : Application() {
    val api by lazy { Api(this) }
    val library by lazy { Library(this) }
    val player by lazy { PlayerHub(this) }

    override fun onCreate() {
        super.onCreate()
        MessageCheck.schedule(this)     // Keren's messages as notifications (no-op if already scheduled)
    }

    companion object {
        fun of(ctx: Context) = ctx.applicationContext as App
    }
}
