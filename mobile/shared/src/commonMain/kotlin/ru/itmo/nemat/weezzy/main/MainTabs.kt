package ru.itmo.nemat.weezzy.main

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.designsystem.WeezzyBottomBar
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyNavItem
import ru.itmo.nemat.weezzy.notification.NotificationReadEvent
import ru.itmo.nemat.weezzy.notification.NotificationRepository
import ru.itmo.nemat.weezzy.notification.push.NotificationPermissionRequest
import ru.itmo.nemat.weezzy.notification.push.PushEvents
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.seconds

@Serializable
data object PeopleRoute

@Serializable
data object TeamsRoute

@Serializable
data object LunchRoute

enum class MainTab(val route: Any, val routeClass: KClass<*>) {
    PEOPLE(PeopleRoute, PeopleRoute::class),
    TEAMS(TeamsRoute, TeamsRoute::class),
    LUNCH(LunchRoute, LunchRoute::class),
    PROFILE(MyProfileRoute, MyProfileRoute::class),
}

data class MainTabsUiState(val unreadNotifications: Long = 0)

class MainTabsViewModel(
    private val notifications: NotificationRepository,
    private val pushEvents: PushEvents,
) : ViewModel() {

    private val _state = MutableStateFlow(MainTabsUiState())
    val state: StateFlow<MainTabsUiState> = _state.asStateFlow()

    private var polling: Job? = null
    private var readVersion = 0

    init {
        viewModelScope.launch {
            notifications.readEvents.collect { event ->
                readVersion++
                _state.update {
                    val count = when (event) {
                        NotificationReadEvent.One -> (it.unreadNotifications - 1).coerceAtLeast(0)
                        NotificationReadEvent.All -> 0
                    }
                    it.copy(unreadNotifications = count)
                }
            }
        }
        viewModelScope.launch {
            pushEvents.received.collect { launch { loadUnreadCount() } }
        }
    }

    fun onVisible() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            while (isActive) {
                loadUnreadCount()
                delay(UNREAD_POLL_INTERVAL)
            }
        }
    }

    private suspend fun loadUnreadCount() {
        val version = readVersion
        notifications.unreadCount().onSuccess { count ->
            if (version == readVersion) {
                _state.update { it.copy(unreadNotifications = count) }
            }
        }
    }

    fun onHidden() {
        polling?.cancel()
        polling = null
    }

    companion object {
        val UNREAD_POLL_INTERVAL = 60.seconds
    }
}

@Composable
fun MainTabsScaffold(
    userId: String,
    navController: NavHostController,
    viewModel: MainTabsViewModel = koinViewModel(key = "main-tabs-$userId"),
    content: @Composable (modifier: Modifier, unreadNotifications: Long) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = backStackEntry?.destination?.mainTab()

    LifecycleResumeEffect(viewModel) {
        viewModel.onVisible()
        onPauseOrDispose { viewModel.onHidden() }
    }

    if (currentTab != null) {
        NotificationPermissionRequest()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (currentTab != null) {
                WeezzyBottomBar(
                    items = MainTab.entries.map { it.navItem(state) },
                    selected = currentTab,
                    onSelect = { tab -> navController.navigateToTab(tab) },
                )
            }
        },
    ) { padding ->
        content(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            state.unreadNotifications,
        )
    }
}

private fun MainTab.navItem(state: MainTabsUiState) = when (this) {
    MainTab.PEOPLE -> WeezzyNavItem(this, "Люди", WeezzyIcons.People)
    MainTab.TEAMS -> WeezzyNavItem(this, "Команды", WeezzyIcons.Teams)
    MainTab.LUNCH -> WeezzyNavItem(this, "Обеды", WeezzyIcons.Lunch)
    MainTab.PROFILE -> WeezzyNavItem(
        key = this,
        label = "Профиль",
        icon = WeezzyIcons.Profile,
        badgeCount = state.unreadNotifications,
        badgeDescription = "Непрочитанных уведомлений: ${state.unreadNotifications}",
    )
}

private fun NavDestination.mainTab(): MainTab? =
    MainTab.entries.firstOrNull { hasRoute(it.routeClass) }

private fun NavHostController.navigateToTab(tab: MainTab) {
    navigate(tab.route) {
        popUpTo<PeopleRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
