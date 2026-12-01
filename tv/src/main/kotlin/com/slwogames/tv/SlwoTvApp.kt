package com.slwogames.tv

import android.app.Application
import com.slwogames.tv.data.TvSettingsRepository

class SlwoTvApp : Application() {
    lateinit var settings: TvSettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = TvSettingsRepository(applicationContext)
    }

    companion object {
        lateinit var instance: SlwoTvApp
            private set
    }
}
