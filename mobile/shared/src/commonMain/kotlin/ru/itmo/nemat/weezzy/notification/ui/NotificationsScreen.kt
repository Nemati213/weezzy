package ru.itmo.nemat.weezzy.notification.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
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

    Box(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = WeezzyTheme.spacing.sm, end = WeezzyTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeezzyTextButton("Назад", onClick = onBack)
                Text(
                    "Уведомления",
                    style = WeezzyTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (state.hasUnread) {
                    WeezzyTextButton(
                        text = if (state.markingAll) "Отмечаем…" else "Прочитать все",
                        onClick = viewModel::markAllAsRead,
                        enabled = !state.markingAll,
                    )
                }
            }
            state.actionError?.let {
                Box(modifier = Modifier.padding(horizontal = WeezzyTheme.spacing.lg)) {
                    WeezzyMessage(it)
                }
            }
            when {
                state.loading -> WeezzyLoading()
                state.empty -> Column(
                    modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                ) {
                    Text("Уведомлений пока нет", style = WeezzyTheme.typography.titleMedium)
                    Text(
                        "Здесь появятся лайки, матчи, приглашения в команды и новости об обедах",
                        style = WeezzyTheme.typography.bodyLarge,
                        color = WeezzyTheme.colors.onSurfaceVariant,
                    )
                }
                else -> NotificationList(state, viewModel)
            }
        }
    }
}

@Composable
private fun NotificationList(state: NotificationsUiState, viewModel: NotificationsViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
    ) {
        if (state.error != null && state.notifications.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                ) {
                    WeezzyMessage(state.error)
                    WeezzySecondaryButton(text = "Повторить", onClick = viewModel::refresh)
                }
            }
        }
        items(state.notifications, key = { it.id }) { notification ->
            NotificationRow(notification, onClick = { viewModel.onNotificationClick(notification) })
        }
        when {
            state.error != null && state.notifications.isNotEmpty() -> item {
                Column(
                    modifier = Modifier.padding(WeezzyTheme.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                ) {
                    WeezzyMessage(state.error)
                    WeezzySecondaryButton(
                        text = "Повторить",
                        onClick = if (state.nextCursor != null) viewModel::loadMore else viewModel::refresh,
                    )
                }
            }
            state.nextCursor != null -> item(key = state.nextCursor) {
                LaunchedEffect(state.nextCursor) { viewModel.loadMore() }
                Box(
                    modifier = Modifier.fillMaxWidth().padding(WeezzyTheme.spacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Загружаем…",
                        style = WeezzyTheme.typography.labelMedium,
                        color = WeezzyTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(notification: NotificationResponse, onClick: () -> Unit) {
    val text = notification.text()
    val unread = notification.unread
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = WeezzyTheme.spacing.lg, vertical = WeezzyTheme.spacing.sm)
            .semantics(mergeDescendants = true) {
                if (unread) contentDescription = "Непрочитанное: ${text.title}"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
    ) {
        WeezzyAvatar(url = notification.profile?.photo?.downloadUrl, size = 48.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text.title,
                style = if (unread) WeezzyTheme.typography.titleMedium else WeezzyTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            text.body?.let {
                Text(
                    it,
                    style = WeezzyTheme.typography.bodyMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            notification.createdAtText()?.let {
                Text(
                    it,
                    style = WeezzyTheme.typography.labelMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                )
            }
        }
        if (unread) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(WeezzyTheme.colors.primary, CircleShape),
            )
        }
    }
}
