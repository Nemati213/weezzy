package ru.itmo.nemat.weezzy.feed

interface FeedItem {
    val entryId: String
}

enum class FeedDirection { FORWARD, BACKWARD }

data class FeedPage<T : FeedItem>(
    val cursor: String,
    val nextCursor: String?,
    val previousCursor: String?,
    val items: List<T>,
)

data class FeedWindow<T : FeedItem>(val pages: List<FeedPage<T>> = emptyList()) {
    val cards: List<T> = pages.flatMap { it.items }
    val nextCursor: String? get() = pages.lastOrNull()?.nextCursor
    val previousCursor: String? get() = pages.firstOrNull()?.previousCursor

    operator fun contains(entryId: String?): Boolean = cards.any { it.entryId == entryId }

    fun card(entryId: String): T? =
        cards.firstOrNull { it.entryId == entryId }

    fun indexOf(entryId: String?): Int =
        cards.indexOfFirst { it.entryId == entryId }.takeIf { it >= 0 } ?: cards.size

    fun extend(page: FeedPage<T>, direction: FeedDirection): FeedWindow<T> = when {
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
    ): FeedWindow<T> {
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

    fun replaceItems(cursor: String, items: List<T>): FeedWindow<T> =
        FeedWindow(pages.map { if (it.cursor == cursor) it.copy(items = items) else it })

    fun updateCard(
        entryId: String,
        change: (T) -> T,
    ): FeedWindow<T> = FeedWindow(
        pages.map { page ->
            page.copy(items = page.items.map { if (it.entryId == entryId) change(it) else it })
        },
    )

    fun remove(entryId: String): FeedWindow<T> =
        FeedWindow(pages.map { page -> page.copy(items = page.items.filter { it.entryId != entryId }) })

    fun survivorFrom(entryId: String?, updated: FeedWindow<T>): String? =
        cards.drop(indexOf(entryId)).firstOrNull { it.entryId in updated }?.entryId
}
