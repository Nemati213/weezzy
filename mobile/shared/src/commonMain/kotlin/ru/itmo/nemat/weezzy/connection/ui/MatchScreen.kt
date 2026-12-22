package ru.itmo.nemat.weezzy.connection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import ru.itmo.nemat.weezzy.designsystem.WeezzyPhotoScrim
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.ui.ProfilePhotoGallery

@Composable
fun MatchScreen(profile: ProfileResponse, onOpenProfile: () -> Unit, onContinue: () -> Unit) {
    val photo = WeezzyTheme.photo
    Box(modifier = Modifier.fillMaxSize()) {
        ProfilePhotoGallery(
            profile,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            indicatorTopPadding = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding(),
        )
        WeezzyPhotoScrim()
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                )
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = WeezzyTheme.spacing.md + WeezzyTheme.spacing.xs,
                    end = WeezzyTheme.spacing.md + WeezzyTheme.spacing.xs,
                    bottom = WeezzyTheme.spacing.sm,
                ),
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
        ) {
            Text(
                text = "Это взаимно!",
                style = WeezzyTheme.typography.headlineMedium.copy(shadow = photo.textShadow),
                color = photo.content,
            )
            Text(
                text = "Вы и ${profile.displayName} хотите познакомиться. " +
                    "Telegram для связи — в профиле и в списке матчей",
                style = WeezzyTheme.typography.bodyLarge.copy(shadow = photo.textShadow),
                color = photo.content,
            )
            WeezzyPrimaryButton(
                text = "Написать",
                onClick = onOpenProfile,
                modifier = Modifier.padding(top = WeezzyTheme.spacing.sm),
            )
            WeezzyTextButton(
                text = "Смотреть дальше",
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
                color = photo.content,
            )
        }
    }
}
