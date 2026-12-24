package ru.itmo.nemat.weezzy.feed

data class FeedNotice(val text: String, val error: Boolean)

interface FeedContent<T : FeedItem> {
    val sessionId: String?
    val window: FeedWindow<T>
    val currentEntryId: String?
    val snapshotLimited: Boolean
    val error: String?
    val refreshing: Boolean
    val notice: FeedNotice?

    val cards: List<T> get() = window.cards
    val currentIndex: Int get() = window.indexOf(currentEntryId)
    val current: T? get() = cards.getOrNull(currentIndex)
    val exhausted: Boolean
        get() = sessionId != null && current == null && window.nextCursor == null &&
            error == null && !refreshing
    val loading: Boolean get() = current == null && !exhausted && error == null
}

data class FeedState<T : FeedItem>(
    override val sessionId: String? = null,
    override val window: FeedWindow<T> = FeedWindow(),
    override val currentEntryId: String? = null,
    override val snapshotLimited: Boolean = false,
    override val error: String? = null,
    override val refreshing: Boolean = false,
    override val notice: FeedNotice? = null,
) : FeedContent<T> {

    fun withSession(session: FeedSession<T>): FeedState<T> = copy(
        sessionId = session.sessionId,
        window = FeedWindow(listOf(session.page)),
        currentEntryId = session.page.items.firstOrNull()?.entryId,
        snapshotLimited = session.snapshotLimited,
    )

    fun withWindow(updated: FeedWindow<T>): FeedState<T> = copy(
        window = updated,
        currentEntryId = window.survivorFrom(currentEntryId, updated),
    )
}
