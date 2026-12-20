package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyChip
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField
import ru.itmo.nemat.weezzy.profile.ProfileDetails
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileInput
import ru.itmo.nemat.weezzy.profile.ProfileRepository

data class DetailsErrors(
    val displayName: String? = null,
    val bio: String? = null,
    val telegram: String? = null,
    val faculty: String? = null,
    val studyProgram: String? = null,
    val course: String? = null,
) {
    val isEmpty: Boolean
        get() = listOf(displayName, bio, telegram, faculty, studyProgram, course).all { it == null }
}

data class DetailsUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val profileExists: Boolean = false,
    val displayName: String = "",
    val bio: String = "",
    val telegram: String = "",
    val faculty: String = "",
    val studyProgram: String = "",
    val course: Int? = null,
    val errors: DetailsErrors = DetailsErrors(),
    val saving: Boolean = false,
    val saveError: String? = null,
    val saved: Boolean = false,
)

class DetailsViewModel(private val repository: ProfileRepository) : ViewModel() {

    private val _state = MutableStateFlow(DetailsUiState())
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            repository.myProfile()
                .onSuccess { profile ->
                    _state.update {
                        if (profile == null) {
                            it.copy(loading = false, profileExists = false)
                        } else {
                            it.copy(
                                loading = false,
                                profileExists = true,
                                displayName = profile.displayName,
                                bio = profile.bio.orEmpty(),
                                telegram = profile.telegram.orEmpty(),
                                faculty = profile.faculty.orEmpty(),
                                studyProgram = profile.studyProgram.orEmpty(),
                                course = profile.course,
                            )
                        }
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, loadError = ProfileErrors.common(error)) }
                }
        }
    }

    fun onDisplayName(value: String) =
        _state.update { it.copy(displayName = value, errors = it.errors.copy(displayName = null)) }

    fun onBio(value: String) = _state.update { it.copy(bio = value, errors = it.errors.copy(bio = null)) }

    fun onTelegram(value: String) =
        _state.update { it.copy(telegram = value, errors = it.errors.copy(telegram = null)) }

    fun onFaculty(value: String) =
        _state.update { it.copy(faculty = value, errors = it.errors.copy(faculty = null)) }

    fun onStudyProgram(value: String) =
        _state.update { it.copy(studyProgram = value, errors = it.errors.copy(studyProgram = null)) }

    fun onCourse(value: Int) = _state.update { it.copy(course = value, errors = it.errors.copy(course = null)) }

    fun save() {
        val current = _state.value
        if (current.saving || current.loading) return
        val errors = validate(current)
        if (!errors.isEmpty) {
            _state.update { it.copy(errors = errors) }
            return
        }
        val details = ProfileDetails(
            displayName = current.displayName.trim(),
            bio = current.bio.trim(),
            telegram = ProfileInput.normalizeTelegram(current.telegram),
            faculty = current.faculty.trim(),
            studyProgram = current.studyProgram.trim(),
            course = current.course ?: return,
        )
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            repository.saveDetails(details, current.profileExists)
                .onSuccess {
                    _state.update {
                        it.copy(
                            saving = false,
                            profileExists = true,
                            telegram = details.telegram,
                            saved = true,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(saving = false, saveError = ProfileErrors.common(error)) }
                }
        }
    }

    fun onSavedHandled() = _state.update { it.copy(saved = false) }

    private fun validate(state: DetailsUiState) = DetailsErrors(
        displayName = ProfileInput.requiredTextError(
            state.displayName, ProfileInput.DISPLAY_NAME_MAX, "Как к вам обращаться?",
        ),
        bio = ProfileInput.requiredTextError(
            state.bio, ProfileInput.BIO_MAX, "Расскажите пару слов о себе",
        ),
        telegram = ProfileInput.telegramError(state.telegram),
        faculty = ProfileInput.requiredTextError(
            state.faculty, ProfileInput.FACULTY_MAX, "Укажите факультет",
        ),
        studyProgram = ProfileInput.requiredTextError(
            state.studyProgram, ProfileInput.STUDY_PROGRAM_MAX, "Укажите образовательную программу",
        ),
        course = if (state.course == null) "Выберите курс" else null,
    )
}

@Composable
fun DetailsEditor(
    primaryText: String,
    onSaved: () -> Unit,
    frame: EditorFrame,
    viewModel: DetailsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.saved) {
        if (state.saved) {
            viewModel.onSavedHandled()
            onSaved()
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

    val enabled = !state.saving
    frame(
        {
            WeezzyPrimaryButton(text = primaryText, onClick = viewModel::save, loading = state.saving)
        },
    ) {
        WeezzyTextField(
            value = state.displayName,
            onValueChange = viewModel::onDisplayName,
            label = "Имя",
            error = state.errors.displayName,
            enabled = enabled,
        )
        WeezzyTextField(
            value = state.bio,
            onValueChange = viewModel::onBio,
            label = "О себе",
            error = state.errors.bio,
            supportingText = "${state.bio.trim().length} / ${ProfileInput.BIO_MAX}",
            singleLine = false,
            enabled = enabled,
        )
        WeezzyTextField(
            value = state.telegram,
            onValueChange = viewModel::onTelegram,
            label = "Telegram",
            error = state.errors.telegram,
            supportingText = "Покажем только после взаимного лайка",
            enabled = enabled,
        )
        WeezzyTextField(
            value = state.faculty,
            onValueChange = viewModel::onFaculty,
            label = "Факультет",
            error = state.errors.faculty,
            enabled = enabled,
        )
        WeezzyTextField(
            value = state.studyProgram,
            onValueChange = viewModel::onStudyProgram,
            label = "Образовательная программа",
            error = state.errors.studyProgram,
            enabled = enabled,
            imeAction = ImeAction.Done,
        )
        WeezzySectionTitle("Курс")
        WeezzyChipGroup {
            ProfileInput.COURSES.forEach { course ->
                WeezzyChip(
                    text = course.toString(),
                    selected = state.course == course,
                    onClick = { viewModel.onCourse(course) },
                    enabled = enabled,
                )
            }
        }
        state.errors.course?.let { WeezzyMessage(it) }
        state.saveError?.let { WeezzyMessage(it) }
    }
}
