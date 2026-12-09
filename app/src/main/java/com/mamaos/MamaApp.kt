package com.mamaos

import android.app.Application
import com.mamaos.core.Notifier

class MamaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
    }
}
