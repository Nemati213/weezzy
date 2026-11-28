package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.profile.SignalKind

@Composable
fun EditSectionScreen(section: ProfileSection, onDone: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        WeezzyTextButton("Назад", onClick = onDone)
        WeezzyScreen(applyInsets = false) {
            when (section) {
                ProfileSection.DETAILS -> {
                    WeezzyHeader(title = "О себе")
                    DetailsEditor(primaryText = "Сохранить", onSaved = onDone)
                }
                ProfileSection.PHOTOS -> {
                    WeezzyHeader(title = "Фото")
                    PhotosEditor(
                        primaryText = "Готово",
                        requireNonEmpty = false,
                        onPrimary = onDone,
                        onChanged = {},
                    )
                }
                ProfileSection.SKILLS -> SignalSection(SignalKind.SKILLS, onDone)
                ProfileSection.INTERESTS -> SignalSection(SignalKind.INTERESTS, onDone)
                ProfileSection.GOALS -> SignalSection(SignalKind.GOALS, onDone)
            }
        }
    }
}

@Composable
private fun ColumnScope.SignalSection(
    kind: SignalKind,
    onDone: () -> Unit,
) {
    WeezzyHeader(title = kind.title, subtitle = kind.hint)
    SignalsEditor(
        kind = kind,
        primaryText = "Готово",
        requireNonEmpty = false,
        onPrimary = onDone,
        onChanged = {},
    )
}
