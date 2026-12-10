package com.agrinex.soil

import android.app.Application
import com.agrinex.soil.app.AppContainer

/**
 * Application entry point. The container is a deliberately small, explicit
 * service locator: the app has one database, one device session and one model
 * repository, and no framework that needs a compiler plugin.
 */
class AgriNexApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
