package ru.itmo.nemat.weezzy.moderation.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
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
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyChip
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyFormScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField
import ru.itmo.nemat.weezzy.moderation.ProfileReportReason
import ru.itmo.nemat.weezzy.moderation.ReportErrors
import ru.itmo.nemat.weezzy.moderation.ReportInput
import ru.itmo.nemat.weezzy.moderation.ReportRepository
import ru.itmo.nemat.weezzy.moderation.title

data class ReportUiState(
    val reason: ProfileReportReason? = null,
    val comment: String = "",
    val reasonError: String? = null,
    val commentError: String? = null,
    val sending: Boolean = false,
    val error: String? = null,
    val sent: Boolean = false,
)

class ReportViewModel(
    private val targetProfileId: String,
    private val repository: ReportRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ReportUiState())
    val state: StateFlow<ReportUiState> = _state.asStateFlow()

    fun onReason(reason: ProfileReportReason) {
        _state.update {
            it.copy(
                reason = reason,
                reasonError = null,
                commentError = it.commentError?.let { _ -> ReportInput.commentError(reason, it.comment) },
            )
        }
    }

    fun onComment(comment: String) {
        _state.update { it.copy(comment = comment, commentError = null) }
    }

    fun send() {
        val state = _state.value
        if (state.sending || state.sent) return
        val reasonError = ReportInput.reasonError(state.reason)
        val commentError = ReportInput.commentError(state.reason, state.comment)
        val reason = state.reason
        if (reasonError != null || commentError != null || reason == null) {
            _state.update { it.copy(reasonError = reasonError, commentError = commentError) }
            return
        }
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            repository.report(targetProfileId, reason, state.comment).fold(
                onSuccess = { _state.update { it.copy(sending = false, sent = true) } },
                onFailure = { error ->
                    _state.update { it.copy(sending = false, error = ReportErrors.create(error)) }
                },
            )
        }
    }
}

@Composable
fun ReportScreen(
    profileId: String,
    displayName: String,
    onDone: () -> Unit,
    viewModel: ReportViewModel = koinViewModel { parametersOf(profileId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    if (state.sent) {
        WeezzyFormScreen(
            bottom = { WeezzyPrimaryButton(text = "Готово", onClick = onDone) },
        ) {
            WeezzyHeader(title = "Жалоба отправлена")
            WeezzyMessage(
                "Спасибо! Модераторы проверят профиль. Если не хотите больше видеть " +
                    "этого человека, заблокируйте его в профиле",
                kind = WeezzyMessageKind.SUCCESS,
            )
        }
        return
    }

    WeezzyFormScreen(
        navigation = { WeezzyBackButton(onClick = onDone) },
        bottom = {
            WeezzyPrimaryButton(
                text = "Отправить",
                onClick = viewModel::send,
                loading = state.sending,
            )
        },
    ) {
        WeezzyHeader(
            title = "Пожаловаться",
            subtitle = "На профиль $displayName. Жалобу увидят только модераторы",
        )
        WeezzySectionTitle("Причина")
        WeezzyChipGroup {
            ProfileReportReason.entries.forEach { reason ->
                WeezzyChip(
                    text = reason.title,
                    selected = state.reason == reason,
                    onClick = { viewModel.onReason(reason) },
                    enabled = !state.sending,
                )
            }
        }
        state.reasonError?.let { WeezzyMessage(it) }
        WeezzyTextField(
            value = state.comment,
            onValueChange = viewModel::onComment,
            label = if (state.reason == ProfileReportReason.OTHER) "Что случилось" else "Комментарий",
            error = state.commentError,
            supportingText = "${state.comment.trim().length} / ${ReportInput.COMMENT_MAX}",
            enabled = !state.sending,
            singleLine = false,
            imeAction = ImeAction.Default,
            modifier = Modifier.fillMaxWidth(),
        )
        state.error?.let { WeezzyMessage(it) }
    }
}
