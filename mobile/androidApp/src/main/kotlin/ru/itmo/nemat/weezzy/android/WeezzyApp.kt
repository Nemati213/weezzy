package ru.itmo.nemat.weezzy.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import ru.itmo.nemat.weezzy.di.androidPlatformModule
import ru.itmo.nemat.weezzy.di.initKoin
import ru.itmo.nemat.weezzy.network.ApiConfig
import ru.itmo.nemat.weezzy.notification.push.PushRegistrar
import ru.itmo.nemat.weezzy.notification.push.PushTokenProvider

class WeezzyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        initKoin(
            config = ApiConfig(baseUrl = BuildConfig.API_BASE_URL),
            platformModule = androidPlatformModule,
        ) {
            androidContext(this@WeezzyApp)
            modules(module { single<PushTokenProvider> { FirebasePushTokenProvider() } })
        }
        get<PushRegistrar>().start()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            getString(R.string.notification_channel_id),
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
