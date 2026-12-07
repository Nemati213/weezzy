package ru.itmo.nemat.weezzy.connection.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.itmo.nemat.weezzy.designsystem.WeezzyAvatar
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.orderedPhotos

@Composable
fun MatchScreen(profile: ProfileResponse, onOpenProfile: () -> Unit, onContinue: () -> Unit) {
    WeezzyScreen {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            WeezzyAvatar(url = profile.orderedPhotos().firstOrNull()?.downloadUrl, size = 180.dp)
        }
        Text(
            text = "Это взаимно!",
            style = WeezzyTheme.typography.headlineMedium,
            color = WeezzyTheme.colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "Вы и ${profile.displayName} хотите познакомиться. " +
                "Telegram для связи — в профиле и в списке матчей",
            style = WeezzyTheme.typography.bodyLarge,
            color = WeezzyTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        WeezzyPrimaryButton(text = "Написать", onClick = onOpenProfile)
        WeezzyTextButton(
            text = "Смотреть дальше",
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
