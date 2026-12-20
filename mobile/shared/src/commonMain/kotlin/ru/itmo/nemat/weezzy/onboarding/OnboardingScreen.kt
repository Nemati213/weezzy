package ru.itmo.nemat.weezzy.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyFormScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyProgressBar
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.OnboardingResponse
import ru.itmo.nemat.weezzy.profile.OnboardingStep
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.SignalKind
import ru.itmo.nemat.weezzy.profile.ui.DetailsEditor
import ru.itmo.nemat.weezzy.profile.ui.EditorFrame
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

    if (state.loading) {
        WeezzyLoading()
        return
    }
    state.loadError?.let { error ->
        WeezzyFormScreen(
            action = { WeezzyTextButton("Выйти", onClick = onLogout) },
            bottom = { WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::load) },
        ) {
            WeezzyMessage(error)
        }
        return
    }

    val step = state.step
    val frame: EditorFrame = { bottom, content ->
        WeezzyFormScreen(
            navigation = {
                if (step.ordinal > 0) {
                    WeezzyBackButton(onClick = { viewModel.back() })
                } else {
                    WeezzyTextButton("Выйти", onClick = onLogout)
                }
            },
            action = {
                Text(
                    text = "Шаг ${step.ordinal + 1} из ${WizardStep.entries.size}",
                    style = WeezzyTheme.typography.bodyMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(end = WeezzyTheme.spacing.sm + WeezzyTheme.spacing.xs),
                )
            },
            bottom = bottom,
        ) {
            WeezzyProgressBar((state.status?.progress ?: 0) / 100f)
            WeezzyHeader(title = step.title, subtitle = step.subtitle)
            content()
        }
    }
    when (step) {
        WizardStep.DETAILS -> DetailsEditor(
            primaryText = "Далее",
            onSaved = viewModel::next,
            frame = frame,
        )
        WizardStep.PHOTOS -> PhotosEditor(
            primaryText = "Далее",
            requireNonEmpty = true,
            onPrimary = viewModel::next,
            onChanged = viewModel::refresh,
            frame = frame,
        )
        WizardStep.SKILLS -> SignalStep(SignalKind.SKILLS, viewModel, frame)
        WizardStep.INTERESTS -> SignalStep(SignalKind.INTERESTS, viewModel, frame)
        WizardStep.GOALS -> SignalStep(SignalKind.GOALS, viewModel, frame)
        WizardStep.ACTIVATION -> ActivationStep(state, viewModel, frame)
    }
}

@Composable
private fun SignalStep(kind: SignalKind, viewModel: OnboardingViewModel, frame: EditorFrame) {
    SignalsEditor(
        kind = kind,
        primaryText = "Далее",
        requireNonEmpty = true,
        onPrimary = viewModel::next,
        onChanged = viewModel::refresh,
        frame = frame,
    )
}

@Composable
private fun ActivationStep(
    state: OnboardingUiState,
    viewModel: OnboardingViewModel,
    frame: EditorFrame,
) {
    frame(
        {
            WeezzyPrimaryButton(
                text = "Включить профиль",
                onClick = viewModel::activate,
                enabled = state.status?.activationAllowed == true,
                loading = state.activating,
            )
        },
    ) {
        Column {
            WizardStep.entries.filter { it != WizardStep.ACTIVATION }.forEach { step ->
                val done = state.isDone(step)
                WeezzyListRow(
                    title = step.title,
                    subtitle = if (done) "Заполнено" else "Не заполнено",
                    onClick = { viewModel.goTo(step) },
                    destructive = !done,
                )
            }
        }
        state.activationError?.let { WeezzyMessage(it) }
    }
}
