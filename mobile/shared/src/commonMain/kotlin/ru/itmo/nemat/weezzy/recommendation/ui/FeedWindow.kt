package ru.itmo.nemat.weezzy.recommendation.ui

import ru.itmo.nemat.weezzy.recommendation.RecommendationSessionItemResponse
import ru.itmo.nemat.weezzy.recommendation.RecommendationSessionPageResponse

enum class FeedDirection { FORWARD, BACKWARD }

data class FeedPage(
    val cursor: String,
    val nextCursor: String?,
    val previousCursor: String?,
    val items: List<RecommendationSessionItemResponse>,
)

data class FeedWindow(val pages: List<FeedPage> = emptyList()) {
    val cards: List<RecommendationSessionItemResponse> = pages.flatMap { it.items }
    val nextCursor: String? get() = pages.lastOrNull()?.nextCursor
    val previousCursor: String? get() = pages.firstOrNull()?.previousCursor

    operator fun contains(entryId: String?): Boolean = cards.any { it.entryId == entryId }

    fun card(entryId: String): RecommendationSessionItemResponse? =
        cards.firstOrNull { it.entryId == entryId }

    fun indexOf(entryId: String?): Int =
        cards.indexOfFirst { it.entryId == entryId }.takeIf { it >= 0 } ?: cards.size

    fun extend(page: FeedPage, direction: FeedDirection): FeedWindow = when {
        pages.isEmpty() -> FeedWindow(listOf(page))
        direction == FeedDirection.FORWARD ->
            if (page.items.isEmpty()) {
                FeedWindow(pages.dropLast(1) + pages.last().copy(nextCursor = page.nextCursor))
            } else {
                FeedWindow(pages + page)
            }
        else ->
            if (page.items.isEmpty()) {
                val first = pages.first().copy(previousCursor = page.previousCursor)
                FeedWindow(listOf(first) + pages.drop(1))
            } else {
                FeedWindow(listOf(page) + pages)
            }
    }

    fun trim(
        entryId: String?,
        direction: FeedDirection,
        maxPages: Int,
        keepAround: Int,
    ): FeedWindow {
        var window = this
        while (window.pages.size > maxPages) {
            val index = window.indexOf(entryId)
            val trimmed = if (direction == FeedDirection.FORWARD) {
                val before = index - window.pages.first().items.size
                if (before <= keepAround) return window
                window.pages.drop(1)
            } else {
                val after = window.cards.size - window.pages.last().items.size - index - 1
                if (after <= keepAround) return window
                window.pages.dropLast(1)
            }
            window = FeedWindow(trimmed)
        }
        return window
    }

    fun replaceItems(cursor: String, items: List<RecommendationSessionItemResponse>): FeedWindow =
        FeedWindow(pages.map { if (it.cursor == cursor) it.copy(items = items) else it })

    fun updateCard(
        entryId: String,
        change: (RecommendationSessionItemResponse) -> RecommendationSessionItemResponse,
    ): FeedWindow = FeedWindow(
        pages.map { page ->
            page.copy(items = page.items.map { if (it.entryId == entryId) change(it) else it })
        },
    )

    fun remove(entryId: String): FeedWindow =
        FeedWindow(pages.map { page -> page.copy(items = page.items.filter { it.entryId != entryId }) })

    fun survivorFrom(entryId: String?, updated: FeedWindow): String? =
        cards.drop(indexOf(entryId)).firstOrNull { it.entryId in updated }?.entryId
}

fun RecommendationSessionPageResponse.toFeedPage() =
    FeedPage(pageCursor, nextCursor, previousCursor, items)
