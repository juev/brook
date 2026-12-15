package org.evsyukov.brook.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.cachedIn
import androidx.paging.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.evsyukov.brook.data.Filter
import org.evsyukov.brook.data.Scope
import org.evsyukov.brook.data.ScopeQuery
import org.evsyukov.brook.data.account.AccountSession
import org.evsyukov.brook.data.db.EntryListItem
import org.evsyukov.brook.data.db.FeedEntity
import org.evsyukov.brook.data.db.FeedSettingsEntity
import org.evsyukov.brook.data.db.UnreadCount
import org.evsyukov.brook.data.search.SearchIndex
import org.evsyukov.brook.ui.list.EntryRow
import org.evsyukov.brook.ui.list.toRow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the list shows. Unread by default: what a reader opens the app for. */
data class Selection(val scope: Scope = Scope.All, val filter: Filter = Filter.UNREAD, val newestFirst: Boolean = false)

/** Whether the bulk read has work in [selection]; the pair keeps a count with the selection it counted. */
data class BulkAvailability(val selection: Selection, val canMark: Boolean)

/** The entries next to an open one in its list: [previous] above it, [next] below; null at an end. */
data class Neighbours(val previous: Long? = null, val next: Long? = null)

/** The tree, the selection and the list of one account. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HomeViewModel(
    session: AccountSession,
    private val onFullTextChanged: () -> Unit,
    /** Emits each time a sync of this account ends. */
    syncEnded: Flow<Unit> = emptyFlow(),
    newestFirst: Flow<Boolean> = emptyFlow(),
) : ViewModel() {
    private val tree = session.db.treeDao()
    private val entries = session.db.entryDao()
    private val actions = session.actions
    private val search = SearchIndex(session.db)

    // One Room query carries the feeds and both counts, so the picker never pairs a feed with a
    // count of another state. The total is the sum of the same rows, not a separate emission.
    private val treeFromDb: Flow<NavTree> = combine(
        tree.categories(),
        tree.feedCounts(),
        tree.labels(),
        tree.unreadByLabel(),
    ) { categories, counts, labels, byLabel ->
        val feeds = counts.map { FeedEntity(it.id, it.title, it.url, it.htmlUrl, it.iconUrl, it.categoryName) }
        buildNavTree(
            categories = categories,
            feeds = feeds,
            labels = labels,
            unreadByFeed = counts.map { UnreadCount(it.id, it.unread) },
            unreadByLabel = byLabel,
            unreadTotal = counts.sumOf { it.unread },
            starredByFeed = counts.map { UnreadCount(it.id, it.starred) },
        )
    }
        // Removing the account closes the database while the screen may still be listening.
        .catch { }

    val navTree: StateFlow<NavTree> = treeFromDb.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NavTree())

    private val _selection = MutableStateFlow(Selection())
    val selection: StateFlow<Selection> = _selection.asStateFlow()

    private val _query = MutableStateFlow<String?>(null)

    /** What the search field holds; null while the list is not searched. */
    val query: StateFlow<String?> = _query.asStateFlow()

    init {
        viewModelScope.launch {
            newestFirst.collect { newest -> _selection.update { it.copy(newestFirst = newest) } }
        }
        // A category, feed or label renamed or deleted, here or elsewhere, takes the list back to all.
        viewModelScope.launch {
            treeFromDb.collect { navTree -> if (!navTree.has(_selection.value.scope)) select(Scope.All) }
        }
        // A new Room PagingSource starts watching its tables on a coroutine of its own after it is
        // made (room-paging 2.8.5). The first sync after a sign-in can write the whole account
        // before that, and the list then stays empty until something else writes (#57). Every sync
        // that ends reads the list again.
        viewModelScope.launch {
            syncEnded.collect { listSource?.invalidate() }
        }
    }

    private var listSelection: Selection? = null
    private var listFlow: Flow<PagingData<EntryRow>> = emptyFlow()
    private var listScope: CoroutineScope? = null

    @Volatile
    private var listSource: PagingSource<Int, EntryListItem>? = null

    /**
     * The list of [selection], straight from Room: it works without the network.
     * Every selection gets a flow of its own, so the screen never shows the rows of the last one
     * under the new; the pages of the last one are dropped. An unread list keeps the entries opened
     * from it until [forgetReadOnTheWay]: the open one stays in place, and the reader finds what it
     * just read.
     */
    fun list(selection: Selection): Flow<PagingData<EntryRow>> {
        if (selection == listSelection) return listFlow
        listScope?.cancel()
        val scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
        val q = ScopeQuery(selection.scope)
        val load = if (selection.newestFirst) entries::listNewestFirst else entries::listOldestFirst
        listFlow = Pager(PagingConfig(pageSize = 50, enablePlaceholders = false)) {
            // Read when the source is made: marking the opened entry read invalidates it.
            val keep = openedHere.value
            load(
                q.feedId, q.category, q.label,
                selection.filter == Filter.UNREAD, selection.filter == Filter.STARRED, keep.toList(),
            ).also { source ->
                listSource = source
                // A forget between reading the entries and here invalidated the source before this one.
                if (openedHere.value != keep) source.invalidate()
            }
        }.flow.map { page -> page.map { it.toRow() } }.cachedIn(scope)
        listSelection = selection
        listScope = scope
        return listFlow
    }

    /**
     * Entries of the scope that match what is typed, whatever the filter (R7). A flow of its own, so
     * the list keeps its pages and place while a search runs.
     */
    val searchResults: Flow<PagingData<EntryRow>> = combine(_selection, _query.debounce { if (it.isNullOrBlank()) 0 else 250 }) { selection, query ->
        selection to query?.let(SearchIndex::matchQuery)
    }
        .flatMapLatest { (selection, match) ->
            if (match == null) {
                flowOf(PagingData.empty())
            } else {
                val q = ScopeQuery(selection.scope)
                val load = if (selection.newestFirst) entries::searchNewestFirst else entries::searchOldestFirst
                flow {
                    // Entries whose text changed since the last sync are indexed first.
                    search.indexMissing()
                    emitAll(Pager(PagingConfig(pageSize = 50, enablePlaceholders = false)) { load(match, q.feedId, q.category, q.label) }.flow)
                }.map { page -> page.map { it.toRow() } }
            }
        }
        .cachedIn(viewModelScope)

    /** Starts a search with [text], changes it, or with null ends it. */
    fun setQuery(text: String?) = _query.update { text }

    /** Entries opened since the selection changed: read now, yet still in an unread list for moving through it. */
    private val openedHere = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * Whether the bulk action has anything to do: unread entries of the scope and filter, or read
     * entries retained by the current unread reading session. The second part keeps #49's
     * zero-newly-marked cleanup reachable: the list may hold only entries read on the way, and the
     * bulk still has to take them out.
     */
    val bulkAvailability: StateFlow<BulkAvailability?> = _selection.flatMapLatest { selection ->
        val q = ScopeQuery(selection.scope)
        // The count and the retained rows are combined inside the selection, so a count of the old
        // scope can never pair with a new selection on its way in.
        combine(
            entries.unreadCount(q.feedId, q.category, q.label, onlyStarred = selection.filter == Filter.STARRED),
            openedHere,
        ) { unread, opened ->
            BulkAvailability(
                selection = selection,
                canMark = unread > 0 || (selection.filter == Filter.UNREAD && opened.isNotEmpty()),
            )
        }
    }
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The entry on screen, if any; it outlives [forgetReadOnTheWay]. */
    @Volatile
    private var shown: Long? = null

    /** Counts reading sessions: a change of selection starts another one. */
    @Volatile
    private var readingSession = 0L

    /** When each retained entry was last opened: a bulk read tells a reopening from the first open. */
    private val openTokens = ConcurrentHashMap<Long, Long>()
    private val openCounter = AtomicLong()

    /** The entry [id] is on screen. */
    fun opened(id: Long) {
        shown = id
        openTokens[id] = openCounter.incrementAndGet()
        openedHere.update { it + id }
    }

    /** The entry [id] has left the screen: back on the phone, the list shows it no longer open. */
    fun closed(id: Long) {
        if (shown == id) shown = null
    }

    /**
     * Entries read on the way leave an unread list and the reader's way through it, all but the one
     * on screen: the reader still finds its place. The screen calls it on coming back from the
     * background and on a pull to refresh.
     */
    fun forgetReadOnTheWay() {
        val keep = setOfNotNull(shown)
        if (openedHere.value == keep) return
        openTokens.keys.removeIf { it !in keep }
        openedHere.value = keep
        // The source read the entries to keep when it was made.
        listSource?.invalidate()
    }

    /**
     * The entries above and below [id] in the list it was opened from: the search results while
     * searching, the selection otherwise. Entries read on the way keep their places in an unread list.
     */
    fun neighbours(id: Long): Flow<Neighbours> = combine(
        entries.entry(id).map { it?.sortTime }.distinctUntilChanged(),
        _selection,
        _query.map { it?.let(SearchIndex::matchQuery) },
        openedHere,
    ) { time, selection, match, opened -> NeighbourQuery(time, selection, match, opened) }
        .distinctUntilChanged()
        .flatMapLatest { n ->
            val time = n.time ?: return@flatMapLatest flowOf(Neighbours())
            val q = ScopeQuery(n.selection.scope)
            fun side(older: Boolean): Flow<Long?> = if (n.match != null) {
                entries.searchNeighbour(time, id, older, n.match, q.feedId, q.category, q.label)
            } else {
                entries.neighbour(
                    time, id, older, q.feedId, q.category, q.label,
                    onlyUnread = n.selection.filter == Filter.UNREAD,
                    onlyStarred = n.selection.filter == Filter.STARRED,
                    keep = n.opened.toList(),
                )
            }
            combine(side(older = !n.selection.newestFirst), side(older = n.selection.newestFirst)) { previous, next ->
                Neighbours(previous, next)
            }
        }
        .catch { }

    private data class NeighbourQuery(val time: Long?, val selection: Selection, val match: String?, val opened: Set<Long>)

    /** Whether the feed in the selection always shows full text; null when no feed is selected. */
    val feedFullText: StateFlow<Boolean?> = _selection
        .flatMapLatest { selection ->
            val feed = selection.scope as? Scope.Feed
            if (feed == null) flowOf(null) else tree.feedSettings(feed.feedId).map { it?.alwaysFullText ?: false }
        }
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Sets the feed of the selection to always show full text, downloaded ahead with the pictures (R9). */
    fun setFeedFullText(on: Boolean) {
        val feed = _selection.value.scope as? Scope.Feed ?: return
        viewModelScope.launch {
            tree.upsertFeedSettings(FeedSettingsEntity(feed.feedId, alwaysFullText = on))
            if (on) onFullTextChanged()
        }
    }

    fun select(scope: Scope) {
        readingSession++
        shown = null
        openTokens.clear()
        openedHere.value = emptySet()
        _selection.update { it.copy(scope = scope) }
    }

    fun select(filter: Filter) {
        readingSession++
        shown = null
        openTokens.clear()
        openedHere.value = emptySet()
        _selection.update { it.copy(filter = filter) }
    }

    fun toggleRead(row: EntryRow) {
        viewModelScope.launch { actions.setRead(listOf(row.id), !row.isRead) }
    }

    fun toggleStar(row: EntryRow) {
        viewModelScope.launch { actions.setStarred(row.id, !row.isStarred) }
    }

    /** Marks read rows the reader scrolled past. */
    fun markRead(rows: List<EntryRow>) {
        viewModelScope.launch { actions.setRead(rows.map { it.id }, true) }
    }

    /** Marks read the entries of the list above [row] when [above], below it otherwise. */
    fun markBeside(row: EntryRow, above: Boolean) {
        val selection = _selection.value
        viewModelScope.launch {
            actions.markReadBeside(selection.scope, selection.filter, row.time, row.id, newer = above == selection.newestFirst)
        }
    }

    /**
     * Marks read what the list shows now. The entries read on the way leave an unread list too, even
     * when the bulk marks nothing new; an entry opened while it runs keeps its place.
     */
    fun markAllRead(expected: Selection? = null): Job {
        val selection = _selection.value
        val session = readingSession
        val before = openedHere.value.associateWith { openTokens[it] }
        return viewModelScope.launch {
            // The view model owns the selection. A confirmation opened for an older one must not mark
            // the scope it has moved to, so the target is checked here, before any row is written.
            if (expected != null && expected != _selection.value) return@launch
            actions.markAllRead(selection.scope, selection.filter)
            // The reader moved to another selection while the bulk ran: it keeps what it opened there.
            if (selection.filter != Filter.UNREAD || readingSession != session) return@launch
            // The bulk is a cleanup boundary for what was on the way before it. An entry opened again
            // while it ran has another token and keeps its place, the open entry included.
            val open = shown
            if (open != null && before[open] != null && openTokens[open] == before[open]) shown = null
            openedHere.update { ids ->
                ids.filterNot { id -> before[id] != null && openTokens[id] == before[id] }.toSet()
            }
            openTokens.keys.removeIf { it !in openedHere.value }
            // Nothing new may have been marked, so Room may not have invalidated the list.
            listSource?.invalidate()
        }
    }
}
