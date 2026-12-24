package ru.itmo.nemat.weezzy.feed.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.itmo.nemat.weezzy.designsystem.WeezzyLoading
import ru.itmo.nemat.weezzy.designsystem.WeezzyLogo
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.feed.FeedContent
import ru.itmo.nemat.weezzy.feed.FeedNotice

val FeedTopBarHeight = 56.dp

@Composable
fun FeedOverlay(notice: FeedNotice?, actions: @Composable RowScope.() -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(FeedTopBarHeight)
                .padding(
                    start = WeezzyTheme.spacing.md + WeezzyTheme.spacing.xs,
                    end = WeezzyTheme.spacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeezzyLogo(tint = WeezzyTheme.photo.content)
            Spacer(modifier = Modifier.weight(1f))
            actions()
        }
        if (notice != null) {
            FeedNoticeMessage(
                notice,
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .padding(
                        horizontal = WeezzyTheme.spacing.lg,
                        vertical = WeezzyTheme.spacing.sm,
                    ),
            )
        }
    }
}

@Composable
fun FeedNoticeMessage(notice: FeedNotice, modifier: Modifier = Modifier) {
    WeezzyMessage(
        notice.text,
        kind = if (notice.error) WeezzyMessageKind.ERROR else WeezzyMessageKind.INFO,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
fun FeedTail(
    feed: FeedContent<*>,
    title: String,
    text: String,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
) {
    val error = feed.error
    if (error == null && !feed.exhausted) {
        WeezzyLoading()
        return
    }
    Column(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxSize()
            .padding(horizontal = WeezzyTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(
            WeezzyTheme.spacing.md,
            Alignment.CenterVertically,
        ),
    ) {
        if (error != null) {
            WeezzyMessage(error)
            WeezzyPrimaryButton(text = "Повторить", onClick = onRetry)
        } else {
            Text(title, style = WeezzyTheme.typography.titleLarge)
            Text(
                text,
                style = WeezzyTheme.typography.bodyLarge,
                color = WeezzyTheme.colors.onSurfaceVariant,
            )
            WeezzySecondaryButton(text = "Обновить", onClick = onRefresh)
        }
    }
}
