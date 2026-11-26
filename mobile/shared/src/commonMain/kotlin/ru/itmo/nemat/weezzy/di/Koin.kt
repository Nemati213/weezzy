package ru.itmo.nemat.weezzy.di

import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import ru.itmo.nemat.weezzy.auth.AuthApi
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.ui.ForgotPasswordViewModel
import ru.itmo.nemat.weezzy.auth.ui.LoginViewModel
import ru.itmo.nemat.weezzy.auth.ui.RegisterViewModel
import ru.itmo.nemat.weezzy.auth.ui.ResetPasswordViewModel
import ru.itmo.nemat.weezzy.auth.ui.VerifyEmailViewModel
import ru.itmo.nemat.weezzy.home.HomeViewModel
import ru.itmo.nemat.weezzy.network.ApiConfig
import ru.itmo.nemat.weezzy.network.createHttpClient

fun initKoin(
    config: ApiConfig,
    platformModule: Module,
    appDeclaration: KoinApplication.() -> Unit = {},
): KoinApplication = startKoin {
    appDeclaration()
    modules(
        module { single { config } },
        platformModule,
        coreModule,
        authModule,
    )
}

private val coreModule = module {
    single { SessionManager(get()) }
    single { createHttpClient(get(), get(), get()) }
}

private val authModule = module {
    single { AuthApi(get()) }
    single { AuthRepository(get(), get(), get()) }
    viewModelOf(::LoginViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::ForgotPasswordViewModel)
    viewModel { params -> VerifyEmailViewModel(params.get(), get()) }
    viewModel { params -> ResetPasswordViewModel(params.get(), get()) }
    viewModel { params -> HomeViewModel(params.get(), get()) }
}
