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

data class RegisterUiState(
    val email: String = "",
    val password: String = "",
    val emailError: String? = null,
    val passwordError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val registeredEmail: String? = null,
)

class RegisterViewModel(private val repository: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(RegisterUiState())
    val state: StateFlow<RegisterUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) =
        _state.update { it.copy(email = value, emailError = null, error = null) }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, passwordError = null, error = null) }

    fun submit() {
        val current = _state.value
        if (current.loading) return
        val emailError = AuthInput.emailError(current.email)
        val passwordError = AuthInput.newPasswordError(current.password)
        if (emailError != null || passwordError != null) {
            _state.update { it.copy(emailError = emailError, passwordError = passwordError) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.register(current.email, current.password)
                .onSuccess { response ->
                    _state.update { it.copy(loading = false, registeredEmail = response.email) }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = AuthErrors.register(error)) }
                }
        }
    }

    fun onRegisteredHandled() = _state.update { it.copy(registeredEmail = null) }
}

@Composable
fun RegisterScreen(
    onRegistered: (String) -> Unit,
    onLogin: () -> Unit,
    viewModel: RegisterViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.registeredEmail) {
        state.registeredEmail?.let {
            viewModel.onRegisteredHandled()
            onRegistered(it)
        }
    }

    WeezzyScreen {
        WeezzyHeader(
            title = "Регистрация",
            subtitle = "После регистрации пришлём письмо для подтверждения email",
        )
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
            type = WeezzyFieldType.NEW_PASSWORD,
            error = state.passwordError,
            supportingText = "От ${AuthInput.PASSWORD_MIN} до ${AuthInput.PASSWORD_MAX} символов",
            enabled = !state.loading,
            imeAction = ImeAction.Done,
            onImeAction = viewModel::submit,
        )
        state.error?.let { WeezzyMessage(it) }
        WeezzyPrimaryButton(
            text = "Зарегистрироваться",
            onClick = viewModel::submit,
            loading = state.loading,
        )
        WeezzyTextButton(
            "Уже есть аккаунт? Войти",
            onClick = onLogin,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
