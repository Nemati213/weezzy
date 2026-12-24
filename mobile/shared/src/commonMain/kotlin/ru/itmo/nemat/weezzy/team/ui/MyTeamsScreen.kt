package ru.itmo.nemat.weezzy.team.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyBottomSheet
import ru.itmo.nemat.weezzy.designsystem.WeezzyConfirmDialog
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyListLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyListScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoadingMore
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyRetry
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.team.TeamErrors
import ru.itmo.nemat.weezzy.team.TeamMembershipResponse
import ru.itmo.nemat.weezzy.team.TeamRepository
import ru.itmo.nemat.weezzy.team.TeamResponse
import ru.itmo.nemat.weezzy.team.TeamStatus
import ru.itmo.nemat.weezzy.team.breakableAfterHyphens
import ru.itmo.nemat.weezzy.team.roleText
import ru.itmo.nemat.weezzy.team.seatsText
import ru.itmo.nemat.weezzy.team.summaryText

data class OpenedTeam(
    val membership: TeamMembershipResponse,
    val team: TeamResponse? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val hidden: Boolean = false,
) {
    val id: String get() = membership.teamId
    val archived: Boolean get() = membership.status == TeamStatus.ARCHIVED
    val canLeave: Boolean get() = !membership.owner && !archived

    fun with(updated: TeamMembershipResponse): OpenedTeam =
        if (updated.status == TeamStatus.ARCHIVED) OpenedTeam(updated) else copy(membership = updated)
}

data class LeaveFailure(val teamId: String, val text: String)

data class MyTeamsUiState(
    val teams: List<TeamMembershipResponse> = emptyList(),
    val nextPage: Int? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val ownProfileId: String? = null,
    val opened: OpenedTeam? = null,
    val confirming: Boolean = false,
    val leavingId: String? = null,
    val failure: LeaveFailure? = null,
) {
    val empty: Boolean get() = teams.isEmpty() && !loading && error == null
    val openedError: String? get() = failure?.takeIf { it.teamId == opened?.id }?.text
    val listError: String? get() = failure?.takeIf { it.teamId != opened?.id }?.text
}

class MyTeamsViewModel(
    private val teams: TeamRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(MyTeamsUiState())
    val state: StateFlow<MyTeamsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var detailsJob: Job? = null
    private var leaveJob: Job? = null

    fun refresh() {
        loadJob?.cancel()
        _state.update {
            it.copy(loading = it.teams.isEmpty(), loadingMore = false, error = null)
        }
        load(page = 0)
        loadDetails()
        if (_state.value.ownProfileId == null) loadOwnProfile()
    }

    fun loadMore() {
        val page = _state.value.nextPage ?: return
        if (loadJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true, error = null) }
        load(page)
    }

    fun open(teamId: String) {
        val membership = _state.value.teams.firstOrNull { it.teamId == teamId } ?: return
        _state.update {
            it.copy(opened = OpenedTeam(membership), confirming = false, failure = null)
        }
        loadDetails()
    }

    fun close() {
        detailsJob?.cancel()
        _state.update { it.copy(opened = null, confirming = false, failure = null) }
    }

    fun loadDetails() {
        detailsJob?.cancel()
        val opened = _state.value.opened?.takeUnless { it.archived } ?: return
        updateOpened { it.copy(loading = true, error = null, hidden = false) }
        detailsJob = viewModelScope.launch {
            teams.team(opened.id).fold(
                onSuccess = { team -> updateOpened { it.copy(team = team, loading = false) } },
                onFailure = { error ->
                    val hidden = error.hasStatus(404)
                    updateOpened {
                        it.copy(
                            team = it.team.takeUnless { hidden },
                            loading = false,
                            error = TeamErrors.teamDetails(error),
                            hidden = hidden,
                        )
                    }
                },
            )
        }
    }

    fun requestLeave() {
        _state.update {
            if (it.opened?.canLeave != true || it.leavingId != null) return
            it.copy(confirming = true, failure = null)
        }
    }

    fun dismissLeave() {
        _state.update { it.copy(confirming = false) }
    }

    fun leave() {
        val state = _state.value
        val teamId = state.opened?.id ?: return
        if (!state.confirming || state.leavingId != null) return
        _state.update { it.copy(confirming = false, leavingId = teamId) }
        leaveJob = viewModelScope.launch {
            teams.leave(teamId).fold(
                onSuccess = { onLeft(teamId) },
                onFailure = { onLeaveFailed(teamId, it) },
            )
        }
    }

    private fun onLeft(teamId: String) {
        if (_state.value.opened?.id == teamId) close()
        _state.update { state ->
            state.copy(teams = state.teams.filter { it.teamId != teamId }, leavingId = null)
        }
        refresh()
    }

    private fun onLeaveFailed(teamId: String, error: Throwable) {
        _state.update {
            it.copy(leavingId = null, failure = LeaveFailure(teamId, TeamErrors.leaveTeam(error)))
        }
        if (error.hasStatus(409)) refresh()
    }

    private fun loadOwnProfile() {
        viewModelScope.launch {
            profiles.myProfile().onSuccess { profile ->
                _state.update { it.copy(ownProfileId = profile?.id) }
            }
        }
    }

    private fun load(page: Int) {
        loadJob = viewModelScope.launch {
            leaveJob?.join()
            teams.ownTeams(page, PAGE_SIZE).fold(
                onSuccess = { response ->
                    _state.update { state ->
                        val previous = if (page == 0) emptyList() else state.teams
                        val updated = response.content.firstOrNull { it.teamId == state.opened?.id }
                        state.copy(
                            teams = (previous + response.content).distinctBy { it.teamId },
                            nextPage = (page + 1).takeIf { response.hasNext },
                            loading = false,
                            loadingMore = false,
                            error = null,
                            opened = updated?.let { state.opened?.with(it) } ?: state.opened,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            loading = false,
                            loadingMore = false,
                            error = TeamErrors.common(error),
                        )
                    }
                },
            )
        }
    }

    private fun updateOpened(change: (OpenedTeam) -> OpenedTeam) {
        _state.update { it.copy(opened = it.opened?.let(change)) }
    }

    private fun Throwable.hasStatus(status: Int) = this is AppError.Http && this.status == status

    companion object {
        const val PAGE_SIZE = 20
    }
}

@Composable
fun MyTeamsScreen(
    onOpenProfile: (String) -> Unit,
    onOpenApplications: () -> Unit,
    onBack: () -> Unit,
    viewModel: MyTeamsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var leavingScreen by remember { mutableStateOf(false) }

    LifecycleResumeEffect(viewModel) {
        leavingScreen = false
        viewModel.refresh()
        onPauseOrDispose {}
    }

    WeezzyListScreen(
        navigation = { WeezzyBackButton(onClick = onBack) },
        error = state.listError,
    ) {
        item {
            WeezzyHeader(
                title = "Мои команды",
                subtitle = if (state.empty) {
                    "Вы пока не состоите в командах. Найти их можно в ленте команд"
                } else {
                    null
                },
            )
        }
        item {
            WeezzyListRow(
                title = "Мои отклики",
                subtitle = "Позиции, на которые вы откликнулись",
                onClick = onOpenApplications,
            )
        }
        when {
            state.loading -> item { WeezzyListLoading() }
            state.empty -> Unit
            else -> teamItems(state, viewModel)
        }
    }

    if (leavingScreen) return
    state.opened?.let { opened ->
        MyTeamSheet(
            opened = opened,
            ownProfileId = state.ownProfileId,
            leaving = state.leavingId != null,
            error = state.openedError,
            onOpenProfile = {
                leavingScreen = true
                onOpenProfile(it)
            },
            onRetry = viewModel::loadDetails,
            onLeave = viewModel::requestLeave,
            onDismiss = viewModel::close,
        )
        if (state.confirming) {
            WeezzyConfirmDialog(
                title = "Выйти из команды?",
                text = "Ваше место в «${opened.membership.name}» освободится. Вернуться можно " +
                    "будет только по новому отклику или приглашению",
                confirmText = "Выйти",
                onConfirm = viewModel::leave,
                onDismiss = viewModel::dismissLeave,
                destructive = true,
            )
        }
    }
}

private fun LazyListScope.teamItems(state: MyTeamsUiState, viewModel: MyTeamsViewModel) {
    if (state.error != null && state.teams.isEmpty()) {
        item { WeezzyRetry(state.error, onRetry = viewModel::refresh) }
    }
    items(state.teams, key = { it.teamId }) { team ->
        WeezzyListRow(
            title = team.name.breakableAfterHyphens(),
            subtitle = team.roleText().breakableAfterHyphens(),
            caption = team.summaryText(),
            titleMaxLines = 2,
            subtitleMaxLines = 2,
            leading = {
                WeezzyAvatar(url = null, size = 49.dp, placeholder = WeezzyIcons.Teams)
            },
            onClick = { viewModel.open(team.teamId) },
        )
    }
    when {
        state.error != null && state.teams.isNotEmpty() -> item {
            WeezzyRetry(
                state.error,
                onRetry = if (state.nextPage != null) viewModel::loadMore else viewModel::refresh,
            )
        }
        state.nextPage != null -> item(key = state.nextPage) {
            LaunchedEffect(state.nextPage) { viewModel.loadMore() }
            WeezzyLoadingMore()
        }
    }
}

@Composable
private fun MyTeamSheet(
    opened: OpenedTeam,
    ownProfileId: String?,
    leaving: Boolean,
    error: String?,
    onOpenProfile: (String) -> Unit,
    onRetry: () -> Unit,
    onLeave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val membership = opened.membership
    val team = opened.team
    WeezzyBottomSheet(
        onDismiss = onDismiss,
        bottom = {
            error?.let {
                WeezzyMessage(
                    it,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (opened.canLeave) {
                WeezzySecondaryButton(
                    text = "Выйти из команды",
                    onClick = onLeave,
                    enabled = !leaving,
                )
            }
        },
    ) {
        Text(
            (team?.name ?: membership.name).breakableAfterHyphens(),
            style = WeezzyTheme.typography.headlineSmall,
        )
        Text(team?.purpose ?: membership.purpose, style = WeezzyTheme.typography.bodyLarge)
        Column(verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs)) {
            Caption("Ваша позиция: ${membership.roleText()}")
            Caption(membership.summaryText())
        }
        when {
            opened.archived ->
                WeezzyMessage("Состав архивной команды недоступен", kind = WeezzyMessageKind.INFO)
            opened.hidden && opened.error != null ->
                WeezzyMessage(opened.error, kind = WeezzyMessageKind.INFO)
            opened.error != null -> WeezzyRetry(opened.error, onRetry = onRetry)
            team == null -> WeezzyListLoading()
        }
        if (team != null) TeamContent(team, ownProfileId, onOpenProfile)
    }
}

@Composable
private fun TeamContent(
    team: TeamResponse,
    ownProfileId: String?,
    onOpenProfile: (String) -> Unit,
) {
    Description("О команде", team.description)
    WeezzySectionTitle("Участники")
    Column {
        team.members.forEach { member ->
            val own = member.profileId == ownProfileId
            TeamMemberRow(
                member = member,
                role = team.roleText(member),
                caption = if (own) "Это вы" else null,
                onClick = if (own) null else ({ onOpenProfile(member.profileId) }),
            )
        }
    }
    val vacancies = team.positions.filter { it.remainingSlotsCount > 0 }
    if (vacancies.isEmpty()) return
    WeezzySectionTitle("Свободные места")
    Column {
        vacancies.forEach { position ->
            WeezzyListRow(
                title = position.name.breakableAfterHyphens(),
                subtitle = seatsText(position.remainingSlotsCount),
                onClick = null,
            )
        }
    }
}
