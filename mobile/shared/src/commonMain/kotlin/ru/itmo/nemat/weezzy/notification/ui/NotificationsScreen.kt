package ru.itmo.nemat.weezzy.notification.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.designsystem.WeezzyAvatar
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyListLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyListScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoadingMore
import ru.itmo.nemat.weezzy.designsystem.WeezzyRetry
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.notification.NotificationProfileTarget
import ru.itmo.nemat.weezzy.notification.NotificationRepository
import ru.itmo.nemat.weezzy.notification.NotificationResponse
import ru.itmo.nemat.weezzy.notification.createdAtText
import ru.itmo.nemat.weezzy.notification.profileTarget
import ru.itmo.nemat.weezzy.notification.text
import ru.itmo.nemat.weezzy.notification.unread
import ru.itmo.nemat.weezzy.profile.ProfileErrors

data class NotificationsUiState(
    val notifications: List<NotificationResponse> = emptyList(),
    val nextCursor: String? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val actionError: String? = null,
    val markingAll: Boolean = false,
    val openProfile: NotificationProfileTarget? = null,
) {
    val empty: Boolean get() = notifications.isEmpty() && !loading && error == null
    val hasUnread: Boolean get() = notifications.any { it.unread }
}

class NotificationsViewModel(private val repository: NotificationRepository) : ViewModel() {

    private val _state = MutableStateFlow(NotificationsUiState())
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private val reading = mutableSetOf<String>()

    fun refresh() {
        loadJob?.cancel()
        _state.update {
            it.copy(loading = it.notifications.isEmpty(), loadingMore = false, error = null)
        }
        load(cursor = null)
    }

    fun loadMore() {
        val cursor = _state.value.nextCursor ?: return
        if (loadJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true, error = null) }
        load(cursor)
    }

    fun onNotificationClick(notification: NotificationResponse) {
        _state.update { it.copy(actionError = null, openProfile = notification.profileTarget()) }
        if (!notification.unread || !reading.add(notification.id)) return
        viewModelScope.launch {
            repository.markAsRead(notification).fold(
                onSuccess = { updated -> replace(updated) },
                onFailure = { error ->
                    _state.update { it.copy(actionError = ProfileErrors.common(error)) }
                },
            )
            reading.remove(notification.id)
        }
    }

    fun onProfileOpened() {
        _state.update { it.copy(openProfile = null) }
    }

    fun markAllAsRead() {
        if (_state.value.markingAll) return
        _state.update { it.copy(markingAll = true, actionError = null) }
        viewModelScope.launch {
            repository.markAllAsRead().fold(
                onSuccess = {
                    _state.update { state ->
                        state.copy(
                            markingAll = false,
                            notifications = state.notifications.map {
                                if (it.unread) it.copy(readAt = READ_LOCALLY) else it
                            },
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(markingAll = false, actionError = ProfileErrors.common(error))
                    }
                },
            )
        }
    }

    private fun replace(updated: NotificationResponse) {
        _state.update { state ->
            state.copy(
                notifications = state.notifications.map {
                    if (it.id == updated.id) updated else it
                },
            )
        }
    }

    private fun load(cursor: String?) {
        loadJob = viewModelScope.launch {
            repository.notifications(cursor, PAGE_SIZE).fold(
                onSuccess = { page ->
                    _state.update {
                        val previous = if (cursor == null) emptyList() else it.notifications
                        val known = previous.mapTo(mutableSetOf()) { item -> item.id }
                        val fresh = page.content.filter { item -> known.add(item.id) }
                        it.copy(
                            notifications = previous + fresh,
                            nextCursor = page.nextCursor,
                            loading = false,
                            loadingMore = false,
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            loading = false,
                            loadingMore = false,
                            error = ProfileErrors.common(error),
                        )
                    }
                },
            )
        }
    }

    companion object {
        const val PAGE_SIZE = 20
        private const val READ_LOCALLY = "read"
    }
}

@Composable
fun NotificationsScreen(
    onOpenProfile: (profileId: String, matched: Boolean) -> Unit,
    onBack: () -> Unit,
    viewModel: NotificationsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(state.openProfile) {
        state.openProfile?.let { target ->
            viewModel.onProfileOpened()
            onOpenProfile(target.profileId, target.matched)
        }
    }

    WeezzyListScreen(
        navigation = { WeezzyBackButton(onClick = onBack) },
        action = {
            if (state.hasUnread) {
                WeezzyTextButton(
                    text = if (state.markingAll) "Отмечаем…" else "Прочитать все",
                    onClick = viewModel::markAllAsRead,
                    enabled = !state.markingAll,
                )
            }
        },
        error = state.actionError,
    ) {
        item {
            WeezzyHeader(
                title = "Уведомления",
                subtitle = if (state.empty) {
                    "Здесь появятся лайки, матчи, приглашения в команды и новости об обедах"
                } else {
                    null
                },
            )
        }
        when {
            state.loading -> item { WeezzyListLoading() }
            state.empty -> Unit
            else -> notificationItems(state, viewModel)
        }
    }
}

private fun LazyListScope.notificationItems(
    state: NotificationsUiState,
    viewModel: NotificationsViewModel,
) {
    if (state.error != null && state.notifications.isEmpty()) {
        item { WeezzyRetry(state.error, onRetry = viewModel::refresh) }
    }
    items(state.notifications, key = { it.id }) { notification ->
        NotificationRow(notification, onClick = { viewModel.onNotificationClick(notification) })
    }
    when {
        state.error != null && state.notifications.isNotEmpty() -> item {
            WeezzyRetry(
                state.error,
                onRetry = if (state.nextCursor != null) viewModel::loadMore else viewModel::refresh,
            )
        }
        state.nextCursor != null -> item(key = state.nextCursor) {
            LaunchedEffect(state.nextCursor) { viewModel.loadMore() }
            WeezzyLoadingMore()
        }
    }
}

@Composable
private fun NotificationRow(notification: NotificationResponse, onClick: () -> Unit) {
    val text = notification.text()
    val unread = notification.unread
    WeezzyListRow(
        title = text.title,
        subtitle = text.body,
        caption = notification.createdAtText(),
        titleMaxLines = 1,
        subtitleMaxLines = 2,
        marked = unread,
        showArrow = notification.profileTarget() != null,
        onClick = onClick,
        leading = {
            WeezzyAvatar(
                url = notification.profile?.photo?.downloadUrl,
                size = 49.dp,
                placeholder = when {
                    notification.profile != null -> WeezzyIcons.Profile
                    notification.team != null -> WeezzyIcons.Teams
                    notification.location != null -> WeezzyIcons.Lunch
                    else -> WeezzyIcons.Profile
                },
            )
        },
        modifier = Modifier.semantics {
            if (unread) stateDescription = "Не прочитано"
        },
    )
}
