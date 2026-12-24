package ru.itmo.nemat.weezzy.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import ru.itmo.nemat.weezzy.auth.AuthApi
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.ui.ForgotPasswordViewModel
import ru.itmo.nemat.weezzy.auth.ui.LoginViewModel
import ru.itmo.nemat.weezzy.auth.ui.RegisterViewModel
import ru.itmo.nemat.weezzy.auth.ui.ResetPasswordViewModel
import ru.itmo.nemat.weezzy.auth.ui.VerifyEmailViewModel
import ru.itmo.nemat.weezzy.connection.ConnectionApi
import ru.itmo.nemat.weezzy.connection.ConnectionRepository
import ru.itmo.nemat.weezzy.connection.ui.MatchesViewModel
import ru.itmo.nemat.weezzy.main.MainGateViewModel
import ru.itmo.nemat.weezzy.main.MainTabsViewModel
import ru.itmo.nemat.weezzy.moderation.ReportApi
import ru.itmo.nemat.weezzy.moderation.ReportRepository
import ru.itmo.nemat.weezzy.moderation.ui.ReportViewModel
import ru.itmo.nemat.weezzy.network.ApiConfig
import ru.itmo.nemat.weezzy.network.createHttpClient
import ru.itmo.nemat.weezzy.notification.NotificationApi
import ru.itmo.nemat.weezzy.notification.NotificationRepository
import ru.itmo.nemat.weezzy.notification.push.PushDeviceApi
import ru.itmo.nemat.weezzy.notification.push.PushDeviceRepository
import ru.itmo.nemat.weezzy.notification.push.PushEvents
import ru.itmo.nemat.weezzy.notification.push.PushRegistrar
import ru.itmo.nemat.weezzy.notification.ui.NotificationsViewModel
import ru.itmo.nemat.weezzy.onboarding.OnboardingViewModel
import ru.itmo.nemat.weezzy.profile.ObjectUploader
import ru.itmo.nemat.weezzy.profile.ProfileApi
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ui.DetailsViewModel
import ru.itmo.nemat.weezzy.profile.ui.MyProfileViewModel
import ru.itmo.nemat.weezzy.profile.ui.PhotosViewModel
import ru.itmo.nemat.weezzy.profile.ui.SignalsViewModel
import ru.itmo.nemat.weezzy.profile.ui.UserProfileViewModel
import ru.itmo.nemat.weezzy.profile.ui.UserSearchViewModel
import ru.itmo.nemat.weezzy.recommendation.RecommendationApi
import ru.itmo.nemat.weezzy.recommendation.RecommendationRepository
import ru.itmo.nemat.weezzy.recommendation.ui.PeopleFeedViewModel
import ru.itmo.nemat.weezzy.team.TeamApi
import ru.itmo.nemat.weezzy.team.TeamRepository
import ru.itmo.nemat.weezzy.team.application.TeamApplicationApi
import ru.itmo.nemat.weezzy.team.application.TeamApplicationRepository
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationApi
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationRepository
import ru.itmo.nemat.weezzy.team.ui.MyTeamsViewModel
import ru.itmo.nemat.weezzy.team.ui.TeamApplicationsViewModel
import ru.itmo.nemat.weezzy.team.ui.TeamFeedViewModel

private val StorageClient = named("storage")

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
        profileModule,
        notificationModule,
        peopleModule,
        teamModule,
        moderationModule,
    )
}

private val coreModule = module {
    single { SessionManager(get()) }
    single { createHttpClient(get(), get(), get()) }
    single(StorageClient) { createStorageClient(get()) }
}

private val authModule = module {
    single { AuthApi(get()) }
    single { AuthRepository(get(), get(), get(), get()) }
    viewModelOf(::LoginViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::ForgotPasswordViewModel)
    viewModel { params -> VerifyEmailViewModel(params.get(), get()) }
    viewModel { params -> ResetPasswordViewModel(params.get(), get()) }
}

private val profileModule = module {
    single { ProfileApi(get()) }
    single { ObjectUploader(get(StorageClient)) }
    single { ProfileRepository(get(), get()) }
    viewModelOf(::MainGateViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::DetailsViewModel)
    viewModelOf(::PhotosViewModel)
    viewModelOf(::MyProfileViewModel)
    viewModelOf(::UserSearchViewModel)
    viewModel { params -> SignalsViewModel(params.get(), get()) }
}

private val notificationModule = module {
    single { NotificationApi(get()) }
    single { NotificationRepository(get()) }
    single { PushDeviceApi(get()) }
    single { PushDeviceRepository(get()) }
    single { PushEvents() }
    single { PushRegistrar(get(), get(), get()) }
    viewModelOf(::MainTabsViewModel)
    viewModelOf(::NotificationsViewModel)
}

private val peopleModule = module {
    single { RecommendationApi(get()) }
    single { RecommendationRepository(get()) }
    single { ConnectionApi(get()) }
    single { ConnectionRepository(get()) }
    viewModelOf(::PeopleFeedViewModel)
    viewModelOf(::MatchesViewModel)
    viewModel { (profileId: String, matched: Boolean) ->
        UserProfileViewModel(profileId, matched, get(), get())
    }
}

private val teamModule = module {
    single { TeamRecommendationApi(get()) }
    single { TeamRecommendationRepository(get()) }
    single { TeamApplicationApi(get()) }
    single { TeamApplicationRepository(get()) }
    single { TeamApi(get()) }
    single { TeamRepository(get()) }
    viewModelOf(::TeamFeedViewModel)
    viewModelOf(::TeamApplicationsViewModel)
    viewModelOf(::MyTeamsViewModel)
}

private val moderationModule = module {
    single { ReportApi(get()) }
    single { ReportRepository(get()) }
    viewModel { params -> ReportViewModel(params.get(), get()) }
}

fun createStorageClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    expectSuccess = true
    install(HttpTimeout) {
        requestTimeoutMillis = 60_000
        connectTimeoutMillis = 10_000
    }
}
