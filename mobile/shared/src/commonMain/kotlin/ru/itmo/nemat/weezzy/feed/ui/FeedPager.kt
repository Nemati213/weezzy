package ru.itmo.nemat.weezzy.feed.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.abs
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.feed.FeedContent
import ru.itmo.nemat.weezzy.feed.FeedItem
import ru.itmo.nemat.weezzy.feed.FeedWindow

@Composable
fun FeedFrame(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(
                WeezzyTheme.shapes.large.copy(
                    topStart = CornerSize(0.dp),
                    topEnd = CornerSize(0.dp),
                ),
            )
            .background(WeezzyTheme.colors.surfaceContainerLowest),
        contentAlignment = Alignment.TopCenter,
        content = content,
    )
}

@Composable
fun <T : FeedItem> FeedPager(
    feed: FeedContent<T>,
    onCardSettled: (String?) -> Unit,
    onCardVisible: (String?) -> Unit,
    tail: @Composable () -> Unit,
    card: @Composable (T) -> Unit,
) {
    val latest by rememberUpdatedState(feed)
    val currentOnCardSettled by rememberUpdatedState(onCardSettled)
    val currentOnCardVisible by rememberUpdatedState(onCardVisible)
    val pager = remember { PagerState(currentPage = feed.currentIndex) { latest.cards.size + 1 } }
    var onTail by remember { mutableStateOf(feed.currentEntryId == null) }

    SideEffect {
        if (onTail && feed.currentEntryId != null) pager.requestScrollToPage(feed.currentIndex)
        onTail = feed.currentEntryId == null
    }
    LaunchedEffect(feed.currentEntryId) {
        pager.animateScrollToPage(latest.currentIndex)
    }
    LaunchedEffect(pager) {
        snapshotFlow { if (pager.isScrollInProgress) null else pager.nearestKey() }
            .filterNotNull()
            .collect { key ->
                if (!key.isTailKey()) {
                    currentOnCardSettled(key)
                } else if (key == latest.window.tailKey()) {
                    currentOnCardSettled(null)
                }
            }
    }
    val visibleEntryId by remember {
        derivedStateOf { pager.nearestKey()?.takeUnless { it.isTailKey() } }
    }
    LifecycleResumeEffect(visibleEntryId) {
        currentOnCardVisible(visibleEntryId)
        onPauseOrDispose { currentOnCardVisible(null) }
    }

    VerticalPager(
        state = pager,
        key = { page -> latest.cards.getOrNull(page)?.entryId ?: latest.window.tailKey() },
        beyondViewportPageCount = 1,
        flingBehavior = PagerDefaults.flingBehavior(
            state = pager,
            snapPositionalThreshold = SWIPE_THRESHOLD,
        ),
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val item = feed.cards.getOrNull(page)
            if (item == null) tail() else card(item)
        }
    }
}

private fun PagerState.nearestKey(): String? =
    layoutInfo.visiblePagesInfo.minByOrNull { abs(it.offset) }?.key as? String

private fun FeedWindow<*>.tailKey() = TAIL_KEY_PREFIX + cards.lastOrNull()?.entryId.orEmpty()

private fun String.isTailKey() = startsWith(TAIL_KEY_PREFIX)

private const val TAIL_KEY_PREFIX = "tail:"
private const val SWIPE_THRESHOLD = 0.17f
