package ru.itmo.nemat.weezzy.auth.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import ru.itmo.nemat.weezzy.auth.AuthErrors
import ru.itmo.nemat.weezzy.auth.AuthInput
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField

data class VerifyEmailUiState(
    val email: String,
    val tokenInput: String = "",
    val tokenError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val verified: Boolean = false,
    val resendSecondsLeft: Int = 0,
    val resendSending: Boolean = false,
    val resendInfo: String? = null,
)

class VerifyEmailViewModel(
    email: String,
    private val repository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(VerifyEmailUiState(email = email))
    val state: StateFlow<VerifyEmailUiState> = _state.asStateFlow()
    private var cooldownJob: Job? = null

    fun onTokenChange(value: String) =
        _state.update { it.copy(tokenInput = value, tokenError = null, error = null) }

    fun verify() {
        val current = _state.value
        if (current.loading || current.verified) return
        val token = AuthInput.extractToken(current.tokenInput)
        if (token == null) {
            _state.update { it.copy(tokenError = "Вставьте ссылку из письма") }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.verifyEmail(token)
                .onSuccess { _state.update { it.copy(loading = false, verified = true) } }
                .onFailure { error ->
                    _state.update {
                        if (AuthErrors.isEmailAlreadyVerified(error)) {
                            it.copy(loading = false, verified = true)
                        } else {
                            it.copy(loading = false, error = AuthErrors.token(error))
                        }
                    }
                }
        }
    }

    fun resend() {
        val current = _state.value
        if (current.resendSending || current.resendSecondsLeft > 0 || current.verified) return
        _state.update { it.copy(resendSending = true, resendInfo = null, error = null) }
        viewModelScope.launch {
            repository.resendVerification(current.email)
                .onSuccess {
                    _state.update {
                        it.copy(resendSending = false, resendInfo = "Письмо отправлено ещё раз")
                    }
                    startCooldown()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(resendSending = false, error = AuthErrors.common(error))
                    }
                }
        }
    }

    private fun startCooldown() {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (left in RESEND_COOLDOWN_SECONDS downTo 1) {
                _state.update { it.copy(resendSecondsLeft = left) }
                delay(1_000)
            }
            _state.update { it.copy(resendSecondsLeft = 0) }
        }
    }

    private companion object {
        const val RESEND_COOLDOWN_SECONDS = 60
    }
}

@Composable
fun VerifyEmailScreen(
    email: String,
    onVerified: () -> Unit,
    onBack: () -> Unit,
    viewModel: VerifyEmailViewModel = koinViewModel(key = email) { parametersOf(email) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    WeezzyScreen {
        if (state.verified) {
            WeezzyHeader(title = "Email подтверждён", subtitle = state.email)
            WeezzyPrimaryButton(text = "Войти", onClick = onVerified)
            return@WeezzyScreen
        }
        WeezzyHeader(
            title = "Подтвердите email",
            subtitle = "Мы отправили письмо на ${state.email}. " +
                "Скопируйте ссылку из письма и вставьте её сюда",
        )
        WeezzyTextField(
            value = state.tokenInput,
            onValueChange = viewModel::onTokenChange,
            label = "Ссылка из письма",
            error = state.tokenError,
            enabled = !state.loading,
            imeAction = ImeAction.Done,
            onImeAction = viewModel::verify,
        )
        state.error?.let { WeezzyMessage(it) }
        state.resendInfo?.let { WeezzyMessage(it, kind = WeezzyMessageKind.INFO) }
        WeezzyPrimaryButton(
            text = "Подтвердить",
            onClick = viewModel::verify,
            loading = state.loading,
        )
        WeezzyTextButton(
            text = when {
                state.resendSecondsLeft > 0 ->
                    "Отправить письмо ещё раз через ${state.resendSecondsLeft} с"
                else -> "Отправить письмо ещё раз"
            },
            onClick = viewModel::resend,
            enabled = !state.resendSending && state.resendSecondsLeft == 0,
            modifier = Modifier.fillMaxWidth(),
        )
        WeezzyTextButton("Назад ко входу", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}
