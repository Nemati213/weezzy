package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import ru.itmo.nemat.weezzy.designsystem.WeezzyBackButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyFormScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.profile.SignalKind

typealias EditorFrame = @Composable (
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) -> Unit

@Composable
fun EditSectionScreen(section: ProfileSection, onDone: () -> Unit) {
    val (title, subtitle) = when (section) {
        ProfileSection.DETAILS -> "О себе" to null
        ProfileSection.PHOTOS -> "Фото" to null
        ProfileSection.SKILLS -> SignalKind.SKILLS.title to SignalKind.SKILLS.hint
        ProfileSection.INTERESTS -> SignalKind.INTERESTS.title to SignalKind.INTERESTS.hint
        ProfileSection.GOALS -> SignalKind.GOALS.title to SignalKind.GOALS.hint
    }
    val frame: EditorFrame = { bottom, content ->
        WeezzyFormScreen(
            navigation = { WeezzyBackButton(onClick = onDone) },
            bottom = bottom,
        ) {
            WeezzyHeader(title = title, subtitle = subtitle)
            content()
        }
    }
    when (section) {
        ProfileSection.DETAILS -> DetailsEditor(
            primaryText = "Сохранить",
            onSaved = onDone,
            frame = frame,
        )
        ProfileSection.PHOTOS -> PhotosEditor(
            primaryText = "Готово",
            requireNonEmpty = false,
            onPrimary = onDone,
            onChanged = {},
            frame = frame,
        )
        ProfileSection.SKILLS -> SignalSection(SignalKind.SKILLS, onDone, frame)
        ProfileSection.INTERESTS -> SignalSection(SignalKind.INTERESTS, onDone, frame)
        ProfileSection.GOALS -> SignalSection(SignalKind.GOALS, onDone, frame)
    }
}

@Composable
private fun SignalSection(kind: SignalKind, onDone: () -> Unit, frame: EditorFrame) {
    SignalsEditor(
        kind = kind,
        primaryText = "Готово",
        requireNonEmpty = false,
        onPrimary = onDone,
        onChanged = {},
        frame = frame,
    )
}
