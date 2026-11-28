package ru.itmo.nemat.weezzy.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.OnboardingResponse
import ru.itmo.nemat.weezzy.profile.OnboardingStep
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.SignalKind
import ru.itmo.nemat.weezzy.profile.ui.DetailsEditor
import ru.itmo.nemat.weezzy.profile.ui.PhotosEditor
import ru.itmo.nemat.weezzy.profile.ui.SignalsEditor
import ru.itmo.nemat.weezzy.profile.ui.hint
import ru.itmo.nemat.weezzy.profile.ui.title

enum class WizardStep(val step: OnboardingStep, val title: String, val subtitle: String) {
    DETAILS(OnboardingStep.PROFILE_DETAILS, "О себе", "Это увидят другие студенты в рекомендациях"),
    PHOTOS(OnboardingStep.PHOTOS, "Фото", "Добавьте хотя бы одно фото, где хорошо видно лицо"),
    SKILLS(OnboardingStep.SKILLS, SignalKind.SKILLS.title, SignalKind.SKILLS.hint),
    INTERESTS(OnboardingStep.INTERESTS, SignalKind.INTERESTS.title, SignalKind.INTERESTS.hint),
    GOALS(OnboardingStep.GOALS, SignalKind.GOALS.title, SignalKind.GOALS.hint),
    ACTIVATION(OnboardingStep.ACTIVATION, "Почти готово", "Проверьте, что всё заполнено, и включите профиль");

    companion object {
        fun firstMissing(status: OnboardingResponse): WizardStep {
            val missing = status.missingSteps.toSet()
            if (status.profileId == null) return DETAILS
            return entries.firstOrNull { it.step in missing } ?: ACTIVATION
        }
    }
}

data class OnboardingUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val status: OnboardingResponse? = null,
    val step: WizardStep = WizardStep.DETAILS,
    val activating: Boolean = false,
    val activationError: String? = null,
    val activated: Boolean = false,
) {
    fun isDone(step: WizardStep): Boolean =
        status?.let { step.step !in it.missingSteps } ?: false
}

class OnboardingViewModel(private val repository: ProfileRepository) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()
    private var refreshJob: Job? = null

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            repository.onboarding()
                .onSuccess { status ->
                    _state.update {
                        it.copy(loading = false, status = status, step = WizardStep.firstMissing(status))
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, loadError = ProfileErrors.common(error)) }
                }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            repository.onboarding().onSuccess { status -> _state.update { it.copy(status = status) } }
        }
    }

    fun next() {
        refresh()
        _state.update { state ->
            val next = WizardStep.entries.getOrNull(state.step.ordinal + 1) ?: state.step
            state.copy(step = next, activationError = null)
        }
    }

    fun back(): Boolean {
        val previous = WizardStep.entries.getOrNull(_state.value.step.ordinal - 1) ?: return false
        _state.update { it.copy(step = previous, activationError = null) }
        return true
    }

    fun goTo(step: WizardStep) = _state.update { it.copy(step = step, activationError = null) }

    fun activate() {
        if (_state.value.activating) return
        _state.update { it.copy(activating = true, activationError = null) }
        viewModelScope.launch {
            repository.activate()
                .onSuccess { _state.update { it.copy(activating = false, activated = true) } }
                .onFailure { error ->
                    val status = repository.onboarding().getOrNull()
                    _state.update {
                        it.copy(
                            activating = false,
                            status = status ?: it.status,
                            activationError = ProfileErrors.activation(error),
                        )
                    }
                }
        }
    }
}

@Composable
fun OnboardingScreen(
    onActivated: () -> Unit,
    onLogout: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.activated) {
        if (state.activated) onActivated()
    }
    NavigationBackHandler(
        rememberNavigationEventState(NavigationEventInfo.None),
        !state.loading && state.step.ordinal > 0,
        {},
        { viewModel.back() },
    )

    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        if (state.loading) {
            WeezzyLoading()
            return@Column
        }
        state.loadError?.let { error ->
            WeezzyScreen(applyInsets = false) {
                WeezzyMessage(error)
                WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::load)
                WeezzyTextButton("Выйти из аккаунта", onClick = onLogout)
            }
            return@Column
        }

        WizardTopBar(
            step = state.step,
            progress = state.status?.progress ?: 0,
            onBack = { if (!viewModel.back()) onLogout() },
            backText = if (state.step.ordinal > 0) "Назад" else "Выйти",
        )
        WeezzyScreen(applyInsets = false) {
            WeezzyHeader(title = state.step.title, subtitle = state.step.subtitle)
            when (state.step) {
                WizardStep.DETAILS -> DetailsEditor(primaryText = "Далее", onSaved = viewModel::next)
                WizardStep.PHOTOS -> PhotosEditor(
                    primaryText = "Далее",
                    requireNonEmpty = true,
                    onPrimary = viewModel::next,
                    onChanged = viewModel::refresh,
                )
                WizardStep.SKILLS -> SignalStep(SignalKind.SKILLS, viewModel)
                WizardStep.INTERESTS -> SignalStep(SignalKind.INTERESTS, viewModel)
                WizardStep.GOALS -> SignalStep(SignalKind.GOALS, viewModel)
                WizardStep.ACTIVATION -> ActivationStep(state, viewModel)
            }
        }
    }
}

@Composable
private fun ColumnScope.SignalStep(kind: SignalKind, viewModel: OnboardingViewModel) {
    SignalsEditor(
        kind = kind,
        primaryText = "Далее",
        requireNonEmpty = true,
        onPrimary = viewModel::next,
        onChanged = viewModel::refresh,
    )
}

@Composable
private fun ColumnScope.ActivationStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    WizardStep.entries.filter { it != WizardStep.ACTIVATION }.forEach { step ->
        val done = state.isDone(step)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = (if (done) "✓  " else "•  ") + step.title,
                style = WeezzyTheme.typography.bodyLarge,
                color = if (done) WeezzyTheme.colors.onBackground else WeezzyTheme.colors.error,
            )
            if (!done) {
                WeezzyTextButton("Заполнить", onClick = { viewModel.goTo(step) })
            }
        }
    }
    state.activationError?.let { WeezzyMessage(it) }
    WeezzyPrimaryButton(
        text = "Включить профиль",
        onClick = viewModel::activate,
        enabled = state.status?.activationAllowed == true,
        loading = state.activating,
    )
}

@Composable
private fun WizardTopBar(
    step: WizardStep,
    progress: Int,
    onBack: () -> Unit,
    backText: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = WeezzyTheme.spacing.sm, vertical = WeezzyTheme.spacing.xs),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            WeezzyTextButton(backText, onClick = onBack)
            Text(
                text = "Шаг ${step.ordinal + 1} из ${WizardStep.entries.size}",
                style = WeezzyTheme.typography.labelLarge,
                color = WeezzyTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(end = WeezzyTheme.spacing.md),
            )
        }
        LinearProgressIndicator(
            progress = { progress / 100f },
            modifier = Modifier.fillMaxWidth().padding(horizontal = WeezzyTheme.spacing.md),
        )
    }
}
