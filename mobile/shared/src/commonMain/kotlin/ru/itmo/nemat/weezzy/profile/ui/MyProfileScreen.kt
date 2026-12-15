package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.auth.AuthRepository
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyOutlinedButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTag
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.designsystem.formatBadgeCount
import ru.itmo.nemat.weezzy.profile.CatalogItem
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfilePhotoResponse
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.ProfileStatus
import ru.itmo.nemat.weezzy.profile.SignalKind

enum class ProfileSection { DETAILS, PHOTOS, SKILLS, INTERESTS, GOALS }

data class MyProfileUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val profile: ProfileResponse? = null,
    val signals: Map<SignalKind, List<CatalogItem>> = emptyMap(),
    val loggingOut: Boolean = false,
)

class MyProfileViewModel(
    private val repository: ProfileRepository,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(MyProfileUiState())
    val state: StateFlow<MyProfileUiState> = _state.asStateFlow()

    fun refresh() {
        _state.update { it.copy(loading = it.profile == null, error = null) }
        viewModelScope.launch {
            val profile = async { repository.myProfile() }
            val signals = SignalKind.entries.associateWith { kind ->
                async { repository.mySignals(kind) }
            }
            val profileResult = profile.await()
            val signalResults = signals.mapValues { it.value.await() }
            val error = profileResult.exceptionOrNull()
                ?: signalResults.values.firstNotNullOfOrNull { it.exceptionOrNull() }
            _state.update {
                if (error != null) {
                    it.copy(loading = false, error = ProfileErrors.common(error))
                } else {
                    it.copy(
                        loading = false,
                        profile = profileResult.getOrNull(),
                        signals = signalResults.mapValues { result -> result.value.getOrThrow() },
                    )
                }
            }
        }
    }

    fun logout() {
        if (_state.value.loggingOut) return
        _state.update { it.copy(loggingOut = true) }
        viewModelScope.launch { authRepository.logout() }
    }
}

@Composable
fun MyProfileScreen(
    unreadNotifications: Long,
    onOpenNotifications: () -> Unit,
    onEdit: (ProfileSection) -> Unit,
    onContinueOnboarding: () -> Unit,
    viewModel: MyProfileViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.refresh() }

    val profile = state.profile
    if (profile == null) {
        if (state.loading) {
            WeezzyLoading()
        } else {
            WeezzyScreen {
                WeezzyMessage(state.error ?: "Профиль не найден")
                WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::refresh)
                WeezzyTextButton("Выйти", onClick = viewModel::logout)
            }
        }
        return
    }

    WeezzyScreen {
        PhotoStrip(profile)
        WeezzyHeader(
            title = profile.displayName,
            subtitle = listOfNotNull(
                profile.course?.let { "$it курс" },
                profile.faculty,
                profile.studyProgram,
            ).joinToString(" · "),
        )
        if (profile.status != ProfileStatus.ACTIVE) {
            WeezzyMessage(
                "Профиль не виден в рекомендациях: заполните все разделы и включите его",
                kind = WeezzyMessageKind.INFO,
            )
            WeezzyPrimaryButton(text = "Завершить заполнение", onClick = onContinueOnboarding)
        }
        state.error?.let { WeezzyMessage(it) }
        WeezzyOutlinedButton(
            text = formatBadgeCount(unreadNotifications)
                ?.let { "Уведомления · $it" } ?: "Уведомления",
            onClick = onOpenNotifications,
        )

        Section("О себе", onEdit = { onEdit(ProfileSection.DETAILS) }) {
            Text(profile.bio.orEmpty(), style = WeezzyTheme.typography.bodyLarge)
            profile.telegram?.takeIf { it.isNotBlank() }?.let {
                Text(
                    "Telegram: @$it",
                    style = WeezzyTheme.typography.bodyMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                )
            }
        }
        SignalSection(SignalKind.SKILLS, state, ProfileSection.SKILLS, onEdit)
        SignalSection(SignalKind.INTERESTS, state, ProfileSection.INTERESTS, onEdit)
        SignalSection(SignalKind.GOALS, state, ProfileSection.GOALS, onEdit)
        WeezzyOutlinedButton(text = "Фото", onClick = { onEdit(ProfileSection.PHOTOS) })
        WeezzyTextButton(
            text = if (state.loggingOut) "Выходим…" else "Выйти из аккаунта",
            onClick = viewModel::logout,
            enabled = !state.loggingOut,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PhotoStrip(profile: ProfileResponse) {
    val photos = profile.photos.sortedWith(
        compareByDescending<ProfilePhotoResponse> { it.avatar }.thenBy { it.position }
    )
    if (photos.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
    ) {
        photos.forEach { photo ->
            Box(
                modifier = Modifier
                    .size(if (photo.avatar) 160.dp else 120.dp)
                    .clip(WeezzyTheme.shapes.large)
                    .background(WeezzyTheme.colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = photo.downloadUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(if (photo.avatar) 160.dp else 120.dp),
                )
            }
        }
    }
}

@Composable
private fun SignalSection(
    kind: SignalKind,
    state: MyProfileUiState,
    section: ProfileSection,
    onEdit: (ProfileSection) -> Unit,
) {
    Section(kind.title, onEdit = { onEdit(section) }) {
        val items = state.signals[kind].orEmpty()
        if (items.isEmpty()) {
            Text("Не указано", color = WeezzyTheme.colors.error)
        } else {
            WeezzyChipGroup {
                items.sortedBy { it.name.lowercase() }.forEach { WeezzyTag(it.name) }
            }
        }
    }
}

@Composable
private fun Section(title: String, onEdit: () -> Unit, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        WeezzySectionTitle(title)
        WeezzyTextButton("Изменить", onClick = onEdit)
    }
    content()
}
