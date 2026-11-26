package ru.itmo.nemat.weezzy.auth.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyFieldType
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField

data class ForgotPasswordUiState(
    val email: String = "",
    val emailError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val sentTo: String? = null,
)

class ForgotPasswordViewModel(private val repository: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(ForgotPasswordUiState())
    val state: StateFlow<ForgotPasswordUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) =
        _state.update { it.copy(email = value, emailError = null, error = null) }

    fun submit() {
        val current = _state.value
        if (current.loading) return
        val emailError = AuthInput.emailError(current.email)
        if (emailError != null) {
            _state.update { it.copy(emailError = emailError) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.forgotPassword(current.email)
                .onSuccess {
                    _state.update { it.copy(loading = false, sentTo = current.email.trim()) }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = AuthErrors.common(error)) }
                }
        }
    }

    fun onSentHandled() = _state.update { it.copy(sentTo = null) }
}

@Composable
fun ForgotPasswordScreen(
    onSent: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: ForgotPasswordViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.sentTo) {
        state.sentTo?.let {
            viewModel.onSentHandled()
            onSent(it)
        }
    }

    WeezzyScreen {
        WeezzyHeader(
            title = "Восстановление пароля",
            subtitle = "Укажите email аккаунта — пришлём ссылку для сброса пароля",
        )
        WeezzyTextField(
            value = state.email,
            onValueChange = viewModel::onEmailChange,
            label = "Email",
            type = WeezzyFieldType.EMAIL,
            error = state.emailError,
            enabled = !state.loading,
            imeAction = ImeAction.Done,
            onImeAction = viewModel::submit,
        )
        state.error?.let { WeezzyMessage(it) }
        WeezzyPrimaryButton(
            text = "Отправить ссылку",
            onClick = viewModel::submit,
            loading = state.loading,
        )
        WeezzyTextButton("Назад ко входу", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}

data class ResetPasswordUiState(
    val email: String,
    val tokenInput: String = "",
    val password: String = "",
    val tokenError: String? = null,
    val passwordError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
)

class ResetPasswordViewModel(
    email: String,
    private val repository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ResetPasswordUiState(email = email))
    val state: StateFlow<ResetPasswordUiState> = _state.asStateFlow()

    fun onTokenChange(value: String) =
        _state.update { it.copy(tokenInput = value, tokenError = null, error = null) }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, passwordError = null, error = null) }

    fun submit() {
        val current = _state.value
        if (current.loading || current.done) return
        val token = AuthInput.extractToken(current.tokenInput)
        val tokenError = if (token == null) "Вставьте ссылку из письма" else null
        val passwordError = AuthInput.newPasswordError(current.password)
        if (token == null || passwordError != null) {
            _state.update { it.copy(tokenError = tokenError, passwordError = passwordError) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.resetPassword(token, current.password)
                .onSuccess { _state.update { it.copy(loading = false, done = true) } }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = AuthErrors.token(error)) }
                }
        }
    }
}

@Composable
fun ResetPasswordScreen(
    email: String,
    onDone: () -> Unit,
    onBack: () -> Unit,
    viewModel: ResetPasswordViewModel = koinViewModel(key = email) { parametersOf(email) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.done) {
        if (state.done) onDone()
    }

    WeezzyScreen {
        WeezzyHeader(
            title = "Новый пароль",
            subtitle = "Если аккаунт ${state.email} существует, мы отправили на него письмо. " +
                "Вставьте ссылку из письма и придумайте новый пароль",
        )
        WeezzyTextField(
            value = state.tokenInput,
            onValueChange = viewModel::onTokenChange,
            label = "Ссылка из письма",
            error = state.tokenError,
            enabled = !state.loading,
        )
        WeezzyTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = "Новый пароль",
            type = WeezzyFieldType.NEW_PASSWORD,
            error = state.passwordError,
            supportingText = "От ${AuthInput.PASSWORD_MIN} до ${AuthInput.PASSWORD_MAX} символов",
            enabled = !state.loading,
            imeAction = ImeAction.Done,
            onImeAction = viewModel::submit,
        )
        state.error?.let { WeezzyMessage(it) }
        WeezzyPrimaryButton(
            text = "Сменить пароль",
            onClick = viewModel::submit,
            loading = state.loading,
        )
        WeezzyTextButton("Назад ко входу", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}
