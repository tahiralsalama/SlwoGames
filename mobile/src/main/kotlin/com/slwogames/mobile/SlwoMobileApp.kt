package com.slwogames.mobile

import android.app.Application
import com.slwogames.mobile.data.MobileSettingsRepo
import com.slwogames.mobile.data.SlwoDatabase
import com.slwogames.mobile.network.TvNsdDiscovery
import com.slwogames.mobile.network.TvWifiClient
import com.slwogames.mobile.translation.ContextTranslator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SlwoMobileApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: MobileSettingsRepo; private set
    lateinit var db: SlwoDatabase; private set
    lateinit var translator: ContextTranslator; private set
    lateinit var nsd: TvNsdDiscovery; private set
    lateinit var tvClient: TvWifiClient; private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = MobileSettingsRepo(applicationContext)
        db = SlwoDatabase.get(applicationContext)
        translator = ContextTranslator()
        nsd = TvNsdDiscovery(applicationContext)
        tvClient = TvWifiClient(scope)
    }

    companion object { lateinit var instance: SlwoMobileApp; private set }
}
