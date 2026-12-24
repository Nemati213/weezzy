package ru.itmo.nemat.weezzy.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.auth.SessionManager
import ru.itmo.nemat.weezzy.auth.SessionState
import ru.itmo.nemat.weezzy.connection.ui.MatchesScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.moderation.ui.ReportScreen
import ru.itmo.nemat.weezzy.notification.push.PushEvents
import ru.itmo.nemat.weezzy.notification.ui.NotificationsScreen
import ru.itmo.nemat.weezzy.onboarding.OnboardingScreen
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ProfileStatus
import ru.itmo.nemat.weezzy.profile.ui.EditSectionScreen
import ru.itmo.nemat.weezzy.profile.ui.MyProfileScreen
import ru.itmo.nemat.weezzy.profile.ui.ProfileSection
import ru.itmo.nemat.weezzy.profile.ui.UserProfileScreen
import ru.itmo.nemat.weezzy.profile.ui.UserSearchScreen
import ru.itmo.nemat.weezzy.recommendation.ui.PeopleFeedScreen
import ru.itmo.nemat.weezzy.team.ui.MyTeamsScreen
import ru.itmo.nemat.weezzy.team.ui.TeamApplicationsScreen
import ru.itmo.nemat.weezzy.team.ui.TeamFeedScreen

@Serializable
data object OnboardingRoute

@Serializable
data object HomeGraph

@Serializable
data object MyProfileRoute

@Serializable
data class EditSectionRoute(val section: String)

@Serializable
data object MatchesRoute

@Serializable
data object UserSearchRoute

@Serializable
data object NotificationsRoute

@Serializable
data object MyTeamsRoute

@Serializable
data object TeamApplicationsRoute

@Serializable
data class UserProfileRoute(val profileId: String, val matched: Boolean = false)

@Serializable
data class ReportRoute(val profileId: String, val displayName: String)

sealed interface MainGateState {
    data object Loading : MainGateState
    data class Failed(val message: String) : MainGateState
    data class Ready(val onboardingRequired: Boolean) : MainGateState
}

class MainGateViewModel(
    private val repository: ProfileRepository,
    private val authRepository: AuthRepository,
    sessionManager: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow<MainGateState>(MainGateState.Loading)
    val state: StateFlow<MainGateState> = _state.asStateFlow()

    private var loading: Job? = null

    init {
        viewModelScope.launch {
            sessionManager.state
                .map { it is SessionState.LoggedIn }
                .distinctUntilChanged()
                .collect { loggedIn ->
                    if (loggedIn) load() else _state.value = MainGateState.Loading
                }
        }
    }

    fun load() {
        loading?.cancel()
        _state.value = MainGateState.Loading
        loading = viewModelScope.launch {
            _state.value = repository.onboarding().fold(
                onSuccess = { status ->
                    val visible = status.profileStatus == ProfileStatus.ACTIVE ||
                        status.profileStatus == ProfileStatus.HIDDEN
                    MainGateState.Ready(onboardingRequired = !visible)
                },
                onFailure = { MainGateState.Failed(ProfileErrors.common(it)) },
            )
        }
    }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }
}

@Composable
fun MainRoot(
    userId: String,
    viewModel: MainGateViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        MainGateState.Loading -> WeezzyLoading()
        is MainGateState.Failed -> WeezzyScreen {
            WeezzyMessage(current.message)
            WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::load)
            WeezzyTextButton("Выйти из аккаунта", onClick = viewModel::logout)
        }
        is MainGateState.Ready -> MainNavHost(
            userId = userId,
            onboardingRequired = current.onboardingRequired,
            onLogout = viewModel::logout,
        )
    }
}

private val NavController.settled: Boolean
    get() = currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED

private fun NavController.open(route: Any, builder: NavOptionsBuilder.() -> Unit = {}) {
    if (settled) navigate(route, builder)
}

private fun NavController.back() {
    if (settled) popBackStack()
}

@Composable
private fun MainNavHost(userId: String, onboardingRequired: Boolean, onLogout: () -> Unit) {
    val navController = rememberNavController()
    val start: Any = if (onboardingRequired) OnboardingRoute else HomeGraph
    val pushEvents = koinInject<PushEvents>()
    val openNotifications by pushEvents.openNotifications.collectAsStateWithLifecycle()

    LaunchedEffect(openNotifications) {
        if (!openNotifications) return@LaunchedEffect
        if (navController.currentDestination?.hasRoute(OnboardingRoute::class) == false) {
            navController.navigate(NotificationsRoute) { launchSingleTop = true }
        }
        pushEvents.onOpenNotificationsHandled()
    }

    MainTabsScaffold(userId = userId, navController = navController) { modifier, unreadNotifications ->
        NavHost(navController = navController, startDestination = start, modifier = modifier) {
            composable<OnboardingRoute> {
                OnboardingScreen(
                    onActivated = {
                        navController.navigate(HomeGraph) {
                            popUpTo<OnboardingRoute> { inclusive = true }
                        }
                    },
                    onLogout = onLogout,
                )
            }
            navigation<HomeGraph>(startDestination = PeopleRoute) {
                composable<PeopleRoute> {
                    PeopleFeedScreen(
                        onOpenSearch = { navController.open(UserSearchRoute) },
                        onOpenMatches = { navController.open(MatchesRoute) },
                        onOpenProfile = { id -> navController.open(UserProfileRoute(id, matched = true)) },
                    )
                }
                composable<MatchesRoute> {
                    MatchesScreen(
                        onOpenProfile = { id -> navController.open(UserProfileRoute(id, matched = true)) },
                        onBack = navController::back,
                    )
                }
                composable<UserSearchRoute> {
                    UserSearchScreen(
                        onOpenProfile = { id -> navController.open(UserProfileRoute(id)) },
                        onBack = navController::back,
                    )
                }
                composable<NotificationsRoute> {
                    NotificationsScreen(
                        onOpenProfile = { id, matched ->
                            navController.open(UserProfileRoute(id, matched))
                        },
                        onBack = navController::back,
                    )
                }
                composable<UserProfileRoute> { entry ->
                    val route = entry.toRoute<UserProfileRoute>()
                    UserProfileScreen(
                        profileId = route.profileId,
                        matched = route.matched,
                        onReport = { profile ->
                            navController.open(ReportRoute(profile.id, profile.displayName))
                        },
                        onClosed = { navController.popBackStack() },
                        onBack = navController::back,
                    )
                }
                composable<ReportRoute> { entry ->
                    val route = entry.toRoute<ReportRoute>()
                    ReportScreen(
                        profileId = route.profileId,
                        displayName = route.displayName,
                        onDone = { navController.popBackStack() },
                    )
                }
                composable<TeamsRoute> {
                    TeamFeedScreen(
                        onOpenProfile = { id -> navController.open(UserProfileRoute(id)) },
                        onOpenMyTeams = { navController.open(MyTeamsRoute) },
                    )
                }
                composable<MyTeamsRoute> {
                    MyTeamsScreen(
                        onOpenProfile = { id -> navController.open(UserProfileRoute(id)) },
                        onOpenApplications = { navController.open(TeamApplicationsRoute) },
                        onBack = navController::back,
                    )
                }
                composable<TeamApplicationsRoute> {
                    TeamApplicationsScreen(onBack = navController::back)
                }
                composable<LunchRoute> {
                    ComingSoonScreen(
                        title = "Обеды",
                        description = "Скоро здесь можно будет найти компанию на экспресс-обед",
                    )
                }
                composable<MyProfileRoute> {
                    MyProfileScreen(
                        unreadNotifications = unreadNotifications,
                        onOpenNotifications = { navController.open(NotificationsRoute) },
                        onOpenMatches = { navController.open(MatchesRoute) },
                        onOpenMyTeams = { navController.open(MyTeamsRoute) },
                        onEdit = { section ->
                            navController.open(EditSectionRoute(section.name))
                        },
                        onContinueOnboarding = {
                            navController.open(OnboardingRoute) {
                                popUpTo<HomeGraph> { inclusive = true }
                            }
                        },
                    )
                }
                composable<EditSectionRoute> { entry ->
                    val section = ProfileSection.valueOf(entry.toRoute<EditSectionRoute>().section)
                    EditSectionScreen(section = section, onDone = { navController.popBackStack() })
                }
            }
        }
    }
}
