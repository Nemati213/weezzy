package ru.itmo.nemat.weezzy.android

import android.app.Application
import org.koin.android.ext.koin.androidContext
import ru.itmo.nemat.weezzy.di.androidPlatformModule
import ru.itmo.nemat.weezzy.di.initKoin
import ru.itmo.nemat.weezzy.network.ApiConfig

class WeezzyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin(
            config = ApiConfig(baseUrl = BuildConfig.API_BASE_URL),
            platformModule = androidPlatformModule,
        ) {
            androidContext(this@WeezzyApp)
        }
    }
}
