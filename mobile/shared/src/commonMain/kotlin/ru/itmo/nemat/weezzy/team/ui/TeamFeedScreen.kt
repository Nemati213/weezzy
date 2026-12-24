package ru.itmo.nemat.weezzy.team.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.feed.FeedContent
import ru.itmo.nemat.weezzy.feed.FeedItem
import ru.itmo.nemat.weezzy.feed.FeedLoader
import ru.itmo.nemat.weezzy.feed.FeedNotice
import ru.itmo.nemat.weezzy.feed.FeedPage
import ru.itmo.nemat.weezzy.feed.FeedSession
import ru.itmo.nemat.weezzy.feed.FeedSource
import ru.itmo.nemat.weezzy.feed.FeedState
import ru.itmo.nemat.weezzy.feed.ui.FeedFrame
import ru.itmo.nemat.weezzy.feed.ui.FeedOverlay
import ru.itmo.nemat.weezzy.feed.ui.FeedPager
import ru.itmo.nemat.weezzy.feed.ui.FeedTail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.isTemporary
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ProfileStatus
import ru.itmo.nemat.weezzy.team.TeamErrors
import ru.itmo.nemat.weezzy.team.TeamInput
import ru.itmo.nemat.weezzy.team.application.TeamApplicationRepository
import ru.itmo.nemat.weezzy.team.application.TeamApplicationResponse
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus
import ru.itmo.nemat.weezzy.team.currentLocalDateTime
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationPageResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationPositionResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationRepository
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationResponse

data class TeamFeedCard(
    val recommendation: TeamRecommendationResponse,
    val applications: Map<String, TeamApplicationResponse> = emptyMap(),
) : FeedItem {
    override val entryId: String get() = recommendation.entryId

    fun withoutApplications(ids: Set<String>): TeamFeedCard =
        copy(applications = applications.filterValues { it.id !in ids })
}

data class TeamPositionForm(
    val entryId: String,
    val teamName: String,
    val option: TeamRecommendationPositionResponse,
    val application: TeamApplicationResponse? = null,
    val message: String = "",
    val messageError: String? = null,
    val error: String? = null,
    val profileHidden: Boolean = false,
) {
    val positionId: String get() = option.position.id
}

data class TeamFeedUiState(
    val feed: FeedState<TeamFeedCard> = FeedState(),
    val teamEntryId: String? = null,
    val form: TeamPositionForm? = null,
    val busy: Boolean = false,
) : FeedContent<TeamFeedCard> by feed {
    val empty: Boolean get() = exhausted && cards.isEmpty()
    val team: TeamFeedCard? get() = teamEntryId?.let { window.card(it) }

    fun withFeed(updated: FeedState<TeamFeedCard>): TeamFeedUiState = copy(
        feed = updated,
        teamEntryId = teamEntryId?.takeIf { it in updated.window },
    )
}

class TeamFeedViewModel(
    recommendations: TeamRecommendationRepository,
    private val applications: TeamApplicationRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TeamFeedUiState())
    val state: StateFlow<TeamFeedUiState> = _state.asStateFlow()

    private var actions = 0
    private var actionJob: Job? = null
    private var applicationsCheck: Job? = null
    private val drafts = mutableMapOf<String, String>()
    private val source = TeamFeedSource(recommendations)
    private val loader = FeedLoader(
        scope = viewModelScope,
        source = source,
        pageSize = PAGE_SIZE,
        nothingNewText = NO_NEW_TEAMS,
        visibleMillis = VISIBLE_MILLIS,
        state = { _state.value.feed },
        update = { change -> _state.update { it.withFeed(change(it.feed)) } },
        awaitActions = {
            applicationsCheck?.join()
            actionJob?.join()
        },
        actionCount = { actions },
    )

    init {
        loader.load()
    }

    fun refresh() = loader.refresh()

    fun retry() = loader.retry()

    fun next() = loader.next()

    fun previous() = loader.previous()

    fun onCardSettled(entryId: String?) = loader.onCardSettled(entryId)

    fun onCardVisible(entryId: String?) = loader.onCardVisible(entryId)

    fun onScreenShown() {
        checkApplications()
        loader.onScreenShown()
    }

    fun onScreenHidden() = loader.onScreenHidden()

    fun openTeam(entryId: String) {
        _state.update {
            if (entryId !in it.window) return
            it.copy(teamEntryId = entryId, feed = it.feed.copy(notice = null))
        }
    }

    fun closeTeam() {
        _state.update { it.copy(teamEntryId = null) }
    }

    fun openPosition(entryId: String, positionId: String) {
        val card = _state.value.window.card(entryId) ?: return
        val option = card.recommendation.options
            .firstOrNull { it.position.id == positionId } ?: return
        _state.update {
            it.copy(
                form = TeamPositionForm(
                    entryId = entryId,
                    teamName = card.recommendation.team.name,
                    option = option,
                    application = card.applications[positionId],
                    message = drafts[positionId].orEmpty(),
                ),
            )
        }
    }

    fun closePosition() {
        _state.update { it.copy(form = null) }
    }

    fun onMessage(message: String) {
        val form = _state.value.form ?: return
        drafts[form.positionId] = message
        _state.update {
            it.copy(
                form = form.copy(
                    message = message,
                    messageError = null,
                    error = form.error.takeIf { form.profileHidden },
                ),
            )
        }
    }

    fun sendApplication() {
        val form = _state.value.form ?: return
        if (_state.value.busy || form.application != null) return
        val messageError = TeamInput.applicationMessageError(form.message)
        if (messageError != null) {
            _state.update { it.copy(form = form.copy(messageError = messageError)) }
            return
        }
        act {
            applications.send(form.positionId, form.message).fold(
                onSuccess = { onSent(form, it) },
                onFailure = { onSendFailed(form, it) },
            )
        }
    }

    fun withdrawApplication() {
        val form = _state.value.form ?: return
        val application = form.application ?: return
        if (_state.value.busy) return
        act {
            applications.withdraw(application.id).fold(
                onSuccess = { onResolved(form, it.status) },
                onFailure = { showError(form, TeamErrors.withdrawApplication(it)) },
            )
        }
    }

    fun activateProfile() {
        val form = _state.value.form ?: return
        if (_state.value.busy || !form.profileHidden) return
        act {
            profiles.activate().onFailure {
                showError(form, ProfileErrors.activation(it), profileHidden = true)
            }
        }
    }

    private fun act(action: suspend () -> Unit) {
        actions++
        _state.update {
            it.copy(
                busy = true,
                feed = it.feed.copy(notice = null),
                form = it.form?.copy(error = null, profileHidden = false),
            )
        }
        actionJob = viewModelScope.launch {
            action()
            _state.update { it.copy(busy = false) }
        }
    }

    private fun onSent(form: TeamPositionForm, application: TeamApplicationResponse) {
        drafts -= form.positionId
        setApplication(form, application)
    }

    private suspend fun onSendFailed(form: TeamPositionForm, error: Throwable) {
        val rejected = error.hasStatus(409)
        if (rejected || error.isTemporary()) {
            val pending = applications.findPending(form.positionId)
                .getOrElse { return showError(form, TeamErrors.sendApplication(it)) }
            if (pending != null) return onSent(form, pending)
        }
        when {
            rejected -> onRejected(form, error)
            error.hasStatus(404) -> showUnavailable(form, error)
            error is AppError.Http -> showError(form, TeamErrors.sendApplication(error))
            else -> showError(form, TeamErrors.NOT_SENT)
        }
    }

    private suspend fun onRejected(form: TeamPositionForm, error: Throwable) {
        val profile = profiles.myProfile().getOrElse { return showUnavailable(form, error) }
        when (profile?.status) {
            ProfileStatus.ACTIVE -> showUnavailable(form, error)
            ProfileStatus.HIDDEN -> showError(form, TeamErrors.PROFILE_HIDDEN, profileHidden = true)
            else -> showError(form, TeamErrors.PROFILE_INCOMPLETE)
        }
    }

    private fun onResolved(form: TeamPositionForm, status: TeamApplicationStatus) {
        setApplication(form, application = null)
        val notice = FeedNotice(TeamErrors.decision(status, form.teamName), false)
            .takeUnless { status == TeamApplicationStatus.WITHDRAWN }
        _state.update { it.copy(feed = it.feed.copy(notice = notice)) }
        loader.reloadPageOf(form.entryId)
    }

    private fun setApplication(form: TeamPositionForm, application: TeamApplicationResponse?) {
        _state.update {
            val window = it.window.updateCard(form.entryId) { card ->
                card.copy(
                    applications = if (application == null) {
                        card.applications - form.positionId
                    } else {
                        card.applications + (form.positionId to application)
                    },
                )
            }
            it.copy(
                feed = it.feed.copy(window = window),
                form = it.form?.takeUnless { open -> open.positionId == form.positionId },
            )
        }
        source.keep(_state.value.feed, form.entryId)
    }

    private fun checkApplications() {
        applicationsCheck?.cancel()
        val known = source.applicationIds(_state.value.sessionId)
        if (known.isEmpty()) return
        applicationsCheck = viewModelScope.launch {
            applications.pendingIds().onSuccess { dropApplications(known - it) }
        }
    }

    private fun dropApplications(ids: Set<String>) {
        source.drop(ids)
        _state.update { state ->
            val window = state.cards.filter { it.applications.isNotEmpty() }
                .fold(state.window) { window, card ->
                    window.updateCard(card.entryId) { it.withoutApplications(ids) }
                }
            state.copy(feed = state.feed.copy(window = window))
        }
    }

    private fun showUnavailable(form: TeamPositionForm, error: Throwable) {
        showError(form, TeamErrors.sendApplication(error))
        loader.reloadPageOf(form.entryId)
    }

    private fun showError(form: TeamPositionForm, text: String, profileHidden: Boolean = false) {
        _state.update {
            if (it.form?.positionId == form.positionId) {
                it.copy(form = it.form.copy(error = text, profileHidden = profileHidden))
            } else {
                it.copy(feed = it.feed.copy(notice = FeedNotice(text, true)))
            }
        }
    }

    private fun Throwable.hasStatus(status: Int) = this is AppError.Http && this.status == status

    companion object {
        const val PAGE_SIZE = 10
        const val VISIBLE_MILLIS = 1_000L
        const val NO_NEW_TEAMS = "Новых наборов пока нет"
    }
}

private class TeamFeedSource(
    private val recommendations: TeamRecommendationRepository,
) : FeedSource<TeamFeedCard> {

    private data class KeptCard(
        val sessionId: String?,
        val cursor: String,
        val card: TeamFeedCard,
        val before: Set<String>,
    )

    private val kept = mutableMapOf<String, KeptCard>()

    override suspend fun createSession(clientRequestId: String, pageSize: Int) =
        recommendations.createSession(clientRequestId, pageSize)
            .map { FeedSession(it.sessionId, it.toFeedPage()) }

    override suspend fun sessionPage(sessionId: String, cursor: String) =
        recommendations.sessionPage(sessionId, cursor).map { it.toFeedPage().withKept(sessionId) }

    override suspend fun recordImpressions(sessionId: String, entryIds: List<String>) =
        recommendations.recordImpressions(sessionId, entryIds)

    fun keep(feed: FeedState<TeamFeedCard>, entryId: String) {
        val previous = kept.remove(entryId)
        val card = feed.window.card(entryId)?.takeIf { it.applications.isNotEmpty() } ?: return
        val page = feed.window.pages.first { card in it.items }
        kept[entryId] = KeptCard(
            sessionId = feed.sessionId,
            cursor = page.cursor,
            card = card,
            before = previous?.before
                ?: page.items.takeWhile { it.entryId != entryId }.map { it.entryId }.toSet(),
        )
    }

    fun applicationIds(sessionId: String?): Set<String> = kept.values
        .filter { it.sessionId == sessionId }
        .flatMap { it.card.applications.values }
        .mapTo(mutableSetOf()) { it.id }

    fun drop(applicationIds: Set<String>) {
        val updated = kept.mapValues { (_, item) ->
            item.copy(card = item.card.withoutApplications(applicationIds))
        }
        kept.clear()
        kept += updated.filterValues { it.card.applications.isNotEmpty() }
    }

    private fun FeedPage<TeamFeedCard>.withKept(sessionId: String): FeedPage<TeamFeedCard> {
        val merged = items.toMutableList()
        kept.values.filter { it.sessionId == sessionId && it.cursor == cursor }.forEach { kept ->
            val index = merged.indexOfFirst { it.entryId == kept.card.entryId }
            if (index >= 0) {
                merged[index] = kept.card
            } else {
                merged.add(merged.indexOfLast { it.entryId in kept.before } + 1, kept.card)
            }
        }
        return copy(items = merged)
    }

    private fun TeamRecommendationPageResponse.toFeedPage() =
        FeedPage(pageCursor, nextCursor, previousCursor, items.map { TeamFeedCard(it) })
}

@Composable
fun TeamFeedScreen(
    onOpenProfile: (String) -> Unit,
    onOpenApplications: () -> Unit,
    viewModel: TeamFeedViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(currentLocalDateTime()) }
    var leaving by remember { mutableStateOf(false) }

    LifecycleResumeEffect(viewModel) {
        now = currentLocalDateTime()
        leaving = false
        viewModel.onScreenShown()
        onPauseOrDispose { viewModel.onScreenHidden() }
    }

    FeedFrame {
        if (state.sessionId == null) {
            TeamFeedTail(state, viewModel)
        } else {
            key(state.sessionId) {
                FeedPager(
                    feed = state,
                    onCardSettled = viewModel::onCardSettled,
                    onCardVisible = viewModel::onCardVisible,
                    tail = { TeamFeedTail(state, viewModel) },
                ) { card ->
                    TeamCard(
                        card = card,
                        now = now,
                        onOpenProfile = onOpenProfile,
                        onOpenTeam = { viewModel.openTeam(card.entryId) },
                        onOpenPosition = { viewModel.openPosition(card.entryId, it) },
                        onNext = viewModel::next,
                        onPrevious = viewModel::previous,
                    )
                }
            }
        }
        FeedOverlay(state.notice) {
            WeezzyTextButton(
                text = "Мои отклики",
                onClick = onOpenApplications,
                color = WeezzyTheme.photo.content,
            )
        }
    }

    if (leaving) return
    state.team?.let { card ->
        TeamSheet(
            card = card,
            now = now,
            notice = state.notice,
            onOpenProfile = {
                leaving = true
                onOpenProfile(it)
            },
            onOpenPosition = { viewModel.openPosition(card.entryId, it) },
            onDismiss = viewModel::closeTeam,
        )
    }
    state.form?.let { form ->
        TeamPositionSheet(
            form = form,
            busy = state.busy,
            now = now,
            onMessage = viewModel::onMessage,
            onSend = viewModel::sendApplication,
            onWithdraw = viewModel::withdrawApplication,
            onActivateProfile = viewModel::activateProfile,
            onDismiss = viewModel::closePosition,
        )
    }
}

@Composable
private fun TeamFeedTail(state: TeamFeedUiState, viewModel: TeamFeedViewModel) {
    FeedTail(
        feed = state,
        title = if (state.empty) "Пока нет открытых наборов" else "Пока это все",
        text = if (state.empty) {
            "Здесь появятся команды, которые ищут людей. Загляните позже"
        } else {
            "Обновите ленту, чтобы пройти по командам ещё раз. Новые покажем первыми"
        },
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
    )
}
