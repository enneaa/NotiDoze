package com.notidoze.app

import android.app.Application
import com.notidoze.app.release.ReleaseManager

class NotiDozeApp : Application() {

    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReleaseManager.ensureChannels(this)
    }
}
