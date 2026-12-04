package ru.itmo.nemat.weezzy.connection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.ProfilePhotoResponse
import ru.itmo.nemat.weezzy.profile.ProfileResponse

@Composable
fun MatchScreen(profile: ProfileResponse, onContinue: () -> Unit) {
    val avatar = profile.photos.sortedWith(
        compareByDescending<ProfilePhotoResponse> { it.avatar }.thenBy { it.position }
    ).firstOrNull()

    WeezzyScreen {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .clip(CircleShape)
                    .background(WeezzyTheme.colors.surfaceContainerHigh),
            ) {
                if (avatar != null) {
                    AsyncImage(
                        model = avatar.downloadUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(180.dp),
                    )
                }
            }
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
                "Контакты для связи появятся в списке матчей",
            style = WeezzyTheme.typography.bodyLarge,
            color = WeezzyTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        WeezzyPrimaryButton(text = "Продолжить", onClick = onContinue)
    }
}
