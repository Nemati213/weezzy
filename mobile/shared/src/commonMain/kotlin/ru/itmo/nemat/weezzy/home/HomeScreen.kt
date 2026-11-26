package ru.itmo.nemat.weezzy.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.auth.AuthUserResponse
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen

data class HomeUiState(
    val user: AuthUserResponse,
    val error: String? = null,
    val loggingOut: Boolean = false,
)

class HomeViewModel(
    user: AuthUserResponse,
    private val repository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState(user = user))
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.me()
                .onSuccess { me -> _state.update { it.copy(user = me, error = null) } }
                .onFailure { error -> _state.update { it.copy(error = AuthErrors.common(error)) } }
        }
    }

    fun logout() {
        if (_state.value.loggingOut) return
        _state.update { it.copy(loggingOut = true) }
        viewModelScope.launch { repository.logout() }
    }
}

@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    WeezzyScreen {
        WeezzyHeader(title = "Привет!", subtitle = state.user.email)
        WeezzyMessage(
            text = "Здесь появятся профиль, рекомендации людей и команд, обеды",
            kind = WeezzyMessageKind.INFO,
        )
        state.error?.let { WeezzyMessage(it) }
        WeezzyPrimaryButton(
            text = "Выйти",
            onClick = viewModel::logout,
            loading = state.loggingOut,
        )
    }
}

@Composable
fun HomeRoute(user: AuthUserResponse) {
    val viewModel: HomeViewModel = koinViewModel(key = user.id) { parametersOf(user) }
    HomeScreen(viewModel)
}
