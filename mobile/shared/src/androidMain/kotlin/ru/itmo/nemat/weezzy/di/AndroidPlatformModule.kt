package ru.itmo.nemat.weezzy.di

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import ru.itmo.nemat.weezzy.auth.AndroidTokenStorage
import ru.itmo.nemat.weezzy.auth.TokenStorage
import ru.itmo.nemat.weezzy.network.WeezzyJson

val androidPlatformModule = module {
    single<HttpClientEngine> { OkHttp.create() }
    single<TokenStorage> { AndroidTokenStorage(androidContext(), WeezzyJson) }
}
