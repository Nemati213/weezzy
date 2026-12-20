package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.PickedImage
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfilePhotoResponse
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.rememberImagePicker

data class PhotosUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val photos: List<ProfilePhotoResponse> = emptyList(),
    val uploading: Boolean = false,
    val busyPhotoId: String? = null,
    val error: String? = null,
    val changed: Boolean = false,
) {
    val canAdd: Boolean get() = photos.size < ProfileRepository.MAX_PHOTOS && !uploading
}

class PhotosViewModel(private val repository: ProfileRepository) : ViewModel() {

    private val _state = MutableStateFlow(PhotosUiState())
    val state: StateFlow<PhotosUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            repository.photos()
                .onSuccess { photos -> _state.update { it.copy(loading = false, photos = photos) } }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, loadError = ProfileErrors.common(error)) }
                }
        }
    }

    fun onPicked(result: Result<PickedImage>) {
        val image = result.getOrElse {
            _state.update { it.copy(error = "Не получилось открыть это изображение") }
            return
        }
        if (image.bytes.size > ProfileRepository.MAX_PHOTO_BYTES) {
            _state.update { it.copy(error = "Фото больше 10 МБ") }
            return
        }
        if (!_state.value.canAdd) return
        _state.update { it.copy(uploading = true, error = null) }
        viewModelScope.launch {
            repository.uploadPhoto(image)
                .onSuccess { reload() }
                .onFailure { error ->
                    _state.update { it.copy(uploading = false, error = ProfileErrors.photo(error)) }
                }
        }
    }

    fun makeAvatar(photoId: String) = mutate(photoId) { repository.setAvatar(photoId) }

    fun delete(photoId: String) = mutate(photoId) { repository.deletePhoto(photoId) }

    fun onChangeHandled() = _state.update { it.copy(changed = false) }

    private fun mutate(photoId: String, action: suspend () -> Result<Unit>) {
        if (_state.value.busyPhotoId != null) return
        _state.update { it.copy(busyPhotoId = photoId, error = null) }
        viewModelScope.launch {
            action()
                .onSuccess { reload() }
                .onFailure { error ->
                    _state.update { it.copy(busyPhotoId = null, error = ProfileErrors.common(error)) }
                }
        }
    }

    private suspend fun reload() {
        repository.photos()
            .onSuccess { photos ->
                _state.update {
                    it.copy(photos = photos, uploading = false, busyPhotoId = null, changed = true)
                }
            }
            .onFailure { error ->
                _state.update {
                    it.copy(
                        uploading = false,
                        busyPhotoId = null,
                        changed = true,
                        error = ProfileErrors.common(error),
                    )
                }
            }
    }
}

@Composable
fun PhotosEditor(
    primaryText: String,
    requireNonEmpty: Boolean,
    onPrimary: () -> Unit,
    onChanged: () -> Unit,
    frame: EditorFrame,
    viewModel: PhotosViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickImage = rememberImagePicker(viewModel::onPicked)

    LaunchedEffect(state.changed) {
        if (state.changed) {
            viewModel.onChangeHandled()
            onChanged()
        }
    }

    if (state.loading) {
        frame({}) { WeezzyLoading() }
        return
    }
    state.loadError?.let { error ->
        frame({ WeezzyPrimaryButton(text = "Повторить", onClick = viewModel::load) }) {
            WeezzyMessage(error)
        }
        return
    }

    frame(
        {
            WeezzyPrimaryButton(
                text = primaryText,
                onClick = onPrimary,
                enabled = (!requireNonEmpty || state.photos.isNotEmpty()) && !state.uploading,
            )
        },
    ) {
        PhotoGrid(
            photos = state.photos,
            uploading = state.uploading,
            busyPhotoId = state.busyPhotoId,
            canAdd = state.canAdd,
            onAdd = pickImage,
            onMakeAvatar = viewModel::makeAvatar,
            onDelete = viewModel::delete,
        )
        Text(
            text = "До ${ProfileRepository.MAX_PHOTOS} фото. Первое по умолчанию станет аватаркой — " +
                "нажмите на фото, чтобы выбрать другую или удалить",
            style = WeezzyTheme.typography.bodySmall,
            color = WeezzyTheme.colors.onSurfaceVariant,
        )
        state.error?.let { WeezzyMessage(it) }
        if (!requireNonEmpty && state.photos.isEmpty()) {
            WeezzyMessage(
                "Без фото профиль скроется из рекомендаций",
                kind = WeezzyMessageKind.INFO,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoGrid(
    photos: List<ProfilePhotoResponse>,
    uploading: Boolean,
    busyPhotoId: String?,
    canAdd: Boolean,
    onAdd: () -> Unit,
    onMakeAvatar: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val tileSize = 104.dp
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
    ) {
        photos.forEach { photo ->
            PhotoTile(
                photo = photo,
                busy = busyPhotoId == photo.id,
                enabled = busyPhotoId == null && !uploading,
                size = tileSize,
                onMakeAvatar = { onMakeAvatar(photo.id) },
                onDelete = { onDelete(photo.id) },
            )
        }
        if (uploading) {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .clip(WeezzyTheme.shapes.medium)
                    .background(WeezzyTheme.colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        } else if (canAdd) {
            Box(
                modifier = Modifier
                    .size(tileSize)
                    .clip(WeezzyTheme.shapes.medium)
                    .background(WeezzyTheme.colors.surfaceContainer)
                    .clickable(enabled = busyPhotoId == null, onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "+\nДобавить",
                    textAlign = TextAlign.Center,
                    color = WeezzyTheme.colors.primary,
                    style = WeezzyTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun PhotoTile(
    photo: ProfilePhotoResponse,
    busy: Boolean,
    enabled: Boolean,
    size: Dp,
    onMakeAvatar: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(WeezzyTheme.shapes.medium)
            .background(WeezzyTheme.colors.surfaceContainerHigh)
            .clickable(enabled = enabled) { menuOpen = true },
    ) {
        AsyncImage(
            model = photo.downloadUrl,
            contentDescription = if (photo.avatar) "Аватарка" else "Фото профиля",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (photo.avatar) {
            Text(
                text = "Аватар",
                style = WeezzyTheme.typography.labelSmall,
                color = WeezzyTheme.colors.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(WeezzyTheme.spacing.xs)
                    .clip(WeezzyTheme.shapes.extraSmall)
                    .background(WeezzyTheme.colors.primary)
                    .padding(horizontal = WeezzyTheme.spacing.xs),
            )
        }
        if (busy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WeezzyTheme.colors.surface.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            }
        }
        Column {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!photo.avatar) {
                    DropdownMenuItem(
                        text = { Text("Сделать аватаркой") },
                        onClick = {
                            menuOpen = false
                            onMakeAvatar()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Удалить", color = WeezzyTheme.colors.error) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}
