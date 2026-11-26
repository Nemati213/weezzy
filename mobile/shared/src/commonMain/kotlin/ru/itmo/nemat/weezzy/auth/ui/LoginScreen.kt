package ru.itmo.nemat.weezzy.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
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
import ru.itmo.nemat.weezzy.auth.AuthErrors
import ru.itmo.nemat.weezzy.auth.AuthInput
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.designsystem.WeezzyFieldType
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme

enum class LoginNotice(val text: String) {
    SESSION_EXPIRED("Сессия истекла. Войдите снова"),
    EMAIL_VERIFIED("Email подтверждён. Теперь можно войти"),
    PASSWORD_RESET("Пароль изменён. Войдите с новым паролем"),
}

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val emailError: String? = null,
    val passwordError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val unverifiedEmail: String? = null,
)

class LoginViewModel(private val repository: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) =
        _state.update { it.copy(email = value, emailError = null, error = null) }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, passwordError = null, error = null) }

    fun submit() {
        val current = _state.value
        if (current.loading) return
        val emailError = AuthInput.emailError(current.email)
        val passwordError = AuthInput.loginPasswordError(current.password)
        if (emailError != null || passwordError != null) {
            _state.update { it.copy(emailError = emailError, passwordError = passwordError) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.login(current.email, current.password)
                .onSuccess { _state.update { it.copy(loading = false) } }
                .onFailure { error ->
                    _state.update {
                        if (AuthErrors.isEmailNotVerified(error)) {
                            it.copy(loading = false, unverifiedEmail = current.email.trim())
                        } else {
                            it.copy(loading = false, error = AuthErrors.login(error))
                        }
                    }
                }
        }
    }

    fun onUnverifiedHandled() = _state.update { it.copy(unverifiedEmail = null) }
}

@Composable
fun LoginScreen(
    notice: LoginNotice?,
    onRegister: () -> Unit,
    onForgotPassword: () -> Unit,
    onEmailNotVerified: (String) -> Unit,
    viewModel: LoginViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.unverifiedEmail) {
        state.unverifiedEmail?.let {
            viewModel.onUnverifiedHandled()
            onEmailNotVerified(it)
        }
    }

    WeezzyScreen {
        WeezzyHeader(
            title = "Weezzy",
            subtitle = "Нетворкинг и поиск команды для студентов ИТМО",
        )
        if (notice != null) {
            WeezzyMessage(
                text = notice.text,
                kind = if (notice == LoginNotice.SESSION_EXPIRED) {
                    WeezzyMessageKind.INFO
                } else {
                    WeezzyMessageKind.SUCCESS
                },
            )
        }
        WeezzyTextField(
            value = state.email,
            onValueChange = viewModel::onEmailChange,
            label = "Email",
            type = WeezzyFieldType.EMAIL,
            error = state.emailError,
            enabled = !state.loading,
        )
        WeezzyTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = "Пароль",
            type = WeezzyFieldType.PASSWORD,
            error = state.passwordError,
            enabled = !state.loading,
            imeAction = ImeAction.Done,
            onImeAction = viewModel::submit,
        )
        state.error?.let { WeezzyMessage(it) }
        WeezzyPrimaryButton(
            text = "Войти",
            onClick = viewModel::submit,
            loading = state.loading,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
        ) {
            WeezzyTextButton("Забыли пароль?", onClick = onForgotPassword)
            WeezzyTextButton("Нет аккаунта? Зарегистрироваться", onClick = onRegister)
        }
    }
}
