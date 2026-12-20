package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import ru.itmo.nemat.weezzy.designsystem.WeezzyChip
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.CatalogItem
import ru.itmo.nemat.weezzy.profile.ProfileErrors
import ru.itmo.nemat.weezzy.profile.ProfileRepository
import ru.itmo.nemat.weezzy.profile.SignalKind

val SignalKind.title: String
    get() = when (this) {
        SignalKind.SKILLS -> "Навыки"
        SignalKind.INTERESTS -> "Интересы"
        SignalKind.GOALS -> "Цели"
    }

val SignalKind.hint: String
    get() = when (this) {
        SignalKind.SKILLS -> "Что вы умеете — по навыкам вас найдут в команды"
        SignalKind.INTERESTS -> "Чем увлекаетесь — поможет найти близких по духу людей"
        SignalKind.GOALS -> "Зачем вы здесь — от этого зависят рекомендации"
    }

data class SignalsUiState(
    val kind: SignalKind,
    val loading: Boolean = true,
    val loadError: String? = null,
    val catalog: List<CatalogItem> = emptyList(),
    val selected: Map<String, CatalogItem> = emptyMap(),
    val pendingIds: Set<String> = emptySet(),
    val query: String = "",
    val error: String? = null,
    val changed: Boolean = false,
) {
    val selectedItems: List<CatalogItem>
        get() = selected.values.sortedBy { it.name.lowercase() }

    val visibleItems: List<CatalogItem>
        get() {
            val needle = query.trim()
            val candidates = catalog.filter { it.id !in selected }
            return if (needle.isEmpty()) {
                candidates
            } else {
                candidates.filter { it.name.contains(needle, ignoreCase = true) }
            }
        }
}

class SignalsViewModel(
    kind: SignalKind,
    private val repository: ProfileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SignalsUiState(kind = kind))
    val state: StateFlow<SignalsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        val kind = _state.value.kind
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            val catalog = async { repository.catalog(kind) }
            val mine = async { repository.mySignals(kind) }
            val catalogResult = catalog.await()
            val mineResult = mine.await()
            val error = catalogResult.exceptionOrNull() ?: mineResult.exceptionOrNull()
            _state.update {
                if (error != null) {
                    it.copy(loading = false, loadError = ProfileErrors.common(error))
                } else {
                    it.copy(
                        loading = false,
                        catalog = catalogResult.getOrThrow(),
                        selected = mineResult.getOrThrow().associateBy { item -> item.id },
                    )
                }
            }
        }
    }

    fun onQuery(value: String) = _state.update { it.copy(query = value) }

    fun toggle(item: CatalogItem) {
        val current = _state.value
        if (item.id in current.pendingIds) return
        val adding = item.id !in current.selected
        _state.update {
            it.copy(
                pendingIds = it.pendingIds + item.id,
                selected = if (adding) it.selected + (item.id to item) else it.selected - item.id,
                error = null,
            )
        }
        viewModelScope.launch {
            val result = if (adding) {
                repository.addSignal(current.kind, item.id)
            } else {
                repository.removeSignal(current.kind, item.id)
            }
            val failure = result.exceptionOrNull()
            _state.update {
                if (failure == null) {
                    it.copy(pendingIds = it.pendingIds - item.id, changed = true)
                } else {
                    it.copy(
                        pendingIds = it.pendingIds - item.id,
                        selected = if (adding) it.selected - item.id else it.selected + (item.id to item),
                        error = ProfileErrors.common(failure),
                    )
                }
            }
        }
    }

    fun onChangeHandled() = _state.update { it.copy(changed = false) }
}

private const val MAX_VISIBLE_OPTIONS = 60

@Composable
fun SignalsEditor(
    kind: SignalKind,
    primaryText: String,
    requireNonEmpty: Boolean,
    onPrimary: () -> Unit,
    onChanged: () -> Unit,
    frame: EditorFrame,
    viewModel: SignalsViewModel = koinViewModel(key = "signals-${kind.name}") { parametersOf(kind) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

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
                enabled = (!requireNonEmpty || state.selected.isNotEmpty()) &&
                    state.pendingIds.isEmpty(),
            )
        },
    ) {
        if (state.selected.isNotEmpty()) {
            WeezzySectionTitle("Выбрано: ${state.selected.size}")
            WeezzyChipGroup {
                state.selectedItems.forEach { item ->
                    WeezzyChip(
                        text = item.name,
                        selected = true,
                        onClick = { viewModel.toggle(item) },
                        enabled = item.id !in state.pendingIds,
                    )
                }
            }
        }

        if (state.catalog.isEmpty()) {
            WeezzyMessage(
                "Список пока пуст — администраторы ещё не заполнили каталог",
                kind = WeezzyMessageKind.INFO,
            )
        } else {
            if (state.catalog.size > 12) {
                WeezzyTextField(
                    value = state.query,
                    onValueChange = viewModel::onQuery,
                    label = "Поиск",
                )
            }
            val visible = state.visibleItems
            WeezzyChipGroup {
                visible.take(MAX_VISIBLE_OPTIONS).forEach { item ->
                    WeezzyChip(
                        text = item.name,
                        selected = false,
                        onClick = { viewModel.toggle(item) },
                        enabled = item.id !in state.pendingIds,
                    )
                }
            }
            when {
                visible.isEmpty() && state.query.isNotBlank() -> Text(
                    "Ничего не нашлось",
                    color = WeezzyTheme.colors.onSurfaceVariant,
                )
                visible.size > MAX_VISIBLE_OPTIONS -> Text(
                    "Показаны первые $MAX_VISIBLE_OPTIONS — уточните поиск",
                    style = WeezzyTheme.typography.bodySmall,
                    color = WeezzyTheme.colors.onSurfaceVariant,
                )
            }
        }

        state.error?.let { WeezzyMessage(it) }
        if (!requireNonEmpty && state.selected.isEmpty()) {
            WeezzyMessage(
                "Без хотя бы одного пункта профиль скроется из рекомендаций",
                kind = WeezzyMessageKind.INFO,
            )
        }
    }
}
