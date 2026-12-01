package org.evsyukov.brook.sync

import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import org.evsyukov.brook.data.db.BrookDatabase
import org.evsyukov.brook.data.db.CategoryEntity
import org.evsyukov.brook.data.db.EntryLabelEntity
import org.evsyukov.brook.data.db.FeedEntity
import org.evsyukov.brook.data.db.FeedHistory
import org.evsyukov.brook.data.db.LabelEntity
import org.evsyukov.brook.data.db.PendingActionEntity
import org.evsyukov.brook.data.db.PendingKind
import org.evsyukov.brook.data.db.SyncStateEntity
import org.evsyukov.brook.data.remote.ReaderApi
import org.evsyukov.brook.data.remote.Streams
import org.evsyukov.brook.data.search.SearchIndex
import java.util.concurrent.TimeUnit

/** What a sync changed: unread entries that came in, for the "N new" banner and notifications, and entries dropped. */
data class SyncResult(val newEntries: Int, val deletedIds: List<Long>)

/**
 * Brings one account's database in line with the server:
 *
 * 1. send the queued changes; when that fails, nothing else runs, so the server state read next
 *    already has them;
 * 2. replace the tree of categories, labels and feeds;
 * 3. fetch entries the feeds added or changed since the start of the last successful sync;
 * 4. read the sets of unread and starred identifiers, apply them to entries without queued
 *    changes, and fetch the unread and starred entries that are not here yet;
 * 5. fill the offline history of new feeds or feeds whose archive is incomplete;
 * 6. drop expired read entries outside a feed's recent history and remove entries of gone feeds;
 * 7. index the changes and commit the incremental cursor.
 *
 * Changes made on other devices arrive through step 4: `ot` does not select entries whose state
 * the user changed (freshgo A18).
 */
class SyncEngine(
    private val db: BrookDatabase,
    private val api: ReaderApi,
    private val retentionMillis: suspend () -> Long = { TimeUnit.DAYS.toMillis(30) },
    private val now: () -> Long = System::currentTimeMillis,
    private val keepFullArchive: suspend () -> Boolean = { false },
) {
    private val mutex = Mutex()
    private val entries = db.entryDao()
    private val outbox = db.outboxDao()
    private val search = SearchIndex(db)

    /** Runs a sync, or waits for the one already running and runs another after it. */
    suspend fun sync(): SyncResult = mutex.withLock {
        val fullArchive = keepFullArchive()
        val syncState = db.syncStateDao()
        val previous = syncState.get()?.lastSyncAt ?: 0L
        val started = now()
        pushOutbox()
        val tree = syncTree()
        var newEntries = 0
        if (previous > 0) {
            val since = (minOf(previous, started) / 1000 - CURSOR_OVERLAP_SECONDS).coerceAtLeast(1)
            val newFeeds = tree.feeds.filter { it.history == FeedHistory.NONE }.map(FeedEntity::id).toSet()
            for (stream in tree.readingStreams) {
                newEntries += fetchChangedSince(stream, since, tree.labelNames, fullArchive, newFeeds)
            }
        }
        newEntries += reconcile(tree)
        newEntries += fillHistory(tree, fullArchive)
        val deleted = prune(fullArchive)
        search.indexMissing()
        syncState.put(SyncStateEntity(lastSyncAt = started))
        SyncResult(newEntries, deleted)
    }

    /** Sends the queued changes and nothing else, so a mark reaches the server before the next sync. */
    suspend fun sendQueued() = mutex.withLock { pushOutbox() }

    private suspend fun pushOutbox() {
        val actions = outbox.all()
        if (actions.isEmpty()) return
        val groups = actions.groupBy { it.kind to it.argument }
        for ((key, group) in groups) {
            val (kind, argument) = key
            val ids = group.map { it.entryId }.distinct()
            for (chunk in ids.chunked(EDIT_CHUNK)) {
                when (kind) {
                    PendingKind.READ -> api.editTag(chunk, add = listOf(Streams.READ))
                    PendingKind.UNREAD -> api.editTag(chunk, remove = listOf(Streams.READ))
                    PendingKind.STAR -> api.editTag(chunk, add = listOf(Streams.STARRED))
                    PendingKind.UNSTAR -> api.editTag(chunk, remove = listOf(Streams.STARRED))
                    PendingKind.LABEL_ADD -> api.editTag(chunk, add = listOf(Streams.label(argument)))
                    PendingKind.LABEL_REMOVE -> api.editTag(chunk, remove = listOf(Streams.label(argument)))
                }
            }
            // Only the rows sent: a change queued while this ran stays for the next sync.
            outbox.delete(group.map(PendingActionEntity::id))
        }
    }

    private data class ServerTree(
        val labelNames: Set<String>,
        val feeds: List<FeedEntity>,
        val readingStreams: List<String>,
    )

    private suspend fun syncTree(): ServerTree {
        val tags = api.tagList()
        val subscriptions = api.subscriptions()
        val categories = tags.filter { it.type == "folder" }.mapNotNull { Streams.labelName(it.id) }
        val labels = tags.filter { it.type == "tag" }.mapNotNull { Streams.labelName(it.id) }
        val feeds = db.treeDao().replaceTree(
            categories = categories.map(::CategoryEntity),
            labels = labels.map(::LabelEntity),
            feeds = subscriptions.map { it.toEntity() },
        )
        // freshgo leaves feeds marked "only in feed" out of the account reading list.
        val feedsOnly = subscriptions.filter { it.priority == JsonPrimitive("feed") }.map { it.id }
        val streams = listOf(Streams.READING_LIST) + feedsOnly
        return ServerTree(labels.toSet(), feeds, streams)
    }

    private suspend fun fetchChangedSince(
        stream: String,
        since: Long,
        labelNames: Set<String>,
        fullArchive: Boolean,
        newFeeds: Set<String>,
    ): Int {
        var added = 0
        var continuation: String? = null
        do {
            val page = api.streamContents(stream, count = PAGE, continuation = continuation, newerThanSeconds = since)
            val items = page.items.mapNotNull { it.toMapped(labelNames, now()) }
            val eligible = if (fullArchive) items else filterIncrementalReads(items, since * 1000, newFeeds)
            added += store(eligible, keepLocalState = true)
            continuation = page.continuation?.takeIf { it.isNotEmpty() && page.items.isNotEmpty() }
        } while (continuation != null)
        return added
    }

    // Let history fill new subscriptions and update old read items only if they are still cached.
    private suspend fun filterIncrementalReads(
        items: List<MappedItem>,
        sinceMillis: Long,
        newFeeds: Set<String>,
    ): List<MappedItem> {
        val readIds = items.filter {
            it.entry.isRead && !it.entry.isStarred &&
                ((it.addedAtMillis ?: sinceMillis) < sinceMillis || it.entry.feedId in newFeeds)
        }.map { it.entry.id }
        if (readIds.isEmpty()) return items
        val missing = readIds.toHashSet().apply { removeAll(entries.existingIds(readIds).toSet()) }
        return items.filterNot { it.entry.id in missing }
    }

    private suspend fun reconcile(tree: ServerTree): Int {
        val unread = tree.readingStreams.flatMap { api.allItemIds(it, exclude = Streams.READ) }.toHashSet()
        val starred = api.allItemIds(Streams.STARRED).toHashSet()

        db.withTransaction {
            val pending = outbox.pendingEntryIds().toHashSet()
            // Only what differs is written, so lists on screen are not invalidated for nothing.
            val local = entries.states().filterNot { it.id in pending }
            val becameRead = local.filter { !it.isRead && it.id !in unread }.map { it.id }
            val becameUnread = local.filter { it.isRead && it.id in unread }.map { it.id }
            val becameStarred = local.filter { !it.isStarred && it.id in starred }.map { it.id }
            val becameUnstarred = local.filter { it.isStarred && it.id !in starred }.map { it.id }
            becameRead.chunked(SQL_CHUNK).forEach { entries.setRead(it, true, now()) }
            becameUnread.chunked(SQL_CHUNK).forEach { entries.setRead(it, false, now()) }
            becameStarred.chunked(SQL_CHUNK).forEach { entries.setStarred(it, true) }
            becameUnstarred.chunked(SQL_CHUNK).forEach { entries.setStarred(it, false) }
        }

        val missing = (unread + starred).toMutableSet()
        missing.removeAll(entries.allIds().toSet())
        var added = 0
        for (chunk in missing.sortedDescending().chunked(PAGE)) {
            added += store(api.itemContents(chunk).mapNotNull { it.toMapped(tree.labelNames, now()) }, keepLocalState = false)
        }
        return added
    }

    private suspend fun fillHistory(tree: ServerTree, fullArchive: Boolean): Int {
        var added = 0
        for (feed in tree.feeds) {
            if (feed.history == FeedHistory.FULL || (!fullArchive && feed.history == FeedHistory.RECENT)) continue
            var continuation: String? = null
            do {
                val page = api.streamContents(
                    feed.id,
                    count = if (fullArchive) ARCHIVE_PAGE else RECENT_READ_PER_FEED,
                    continuation = continuation,
                    include = if (fullArchive) null else Streams.READ,
                )
                added += store(page.items.mapNotNull { it.toMapped(tree.labelNames, now()) }, keepLocalState = true)
                continuation = page.continuation?.takeIf { fullArchive && it.isNotEmpty() && page.items.isNotEmpty() }
            } while (continuation != null)
            db.treeDao().setHistory(feed.id, if (fullArchive) FeedHistory.FULL else FeedHistory.RECENT)
        }
        return added
    }

    /**
     * Inserts new entries and refreshes the texts of known ones. With [keepLocalState] the read and
     * starred state of known entries stays as it is here: reconcile owns it. Returns the number of
     * unread entries inserted.
     */
    private suspend fun store(items: List<MappedItem>, keepLocalState: Boolean): Int {
        if (items.isEmpty()) return 0
        return db.withTransaction {
            val inserted = entries.insertIgnore(items.map { it.entry })
            var count = 0
            items.forEachIndexed { i, item ->
                val e = item.entry
                if (inserted[i] != -1L) {
                    if (!e.isRead) count++
                    entries.insertLabels(item.labels.map { EntryLabelEntity(e.id, it) })
                } else {
                    entries.updateFromServer(e.id, e.feedId, e.title, e.author, e.url, e.sortTime, e.content, e.enclosuresJson)
                    if (!keepLocalState) {
                        entries.setRead(listOf(e.id), e.isRead, now())
                        entries.setStarred(listOf(e.id), e.isStarred)
                    }
                }
            }
            count
        }
    }

    private suspend fun prune(fullArchive: Boolean): List<Long> {
        val before = if (fullArchive) null else now() - retentionMillis()
        return db.withTransaction {
            val expired = if (before == null) emptyList() else entries.expiredIds(before, RECENT_READ_PER_FEED)
            val ids = (entries.orphanIds() + expired).distinct()
            ids.chunked(SQL_CHUNK).forEach {
                entries.deleteLabelsOf(it)
                entries.delete(it)
            }
            if (before != null) db.treeDao().replaceHistory(FeedHistory.FULL, FeedHistory.RECENT)
            ids
        }
    }

    private companion object {
        const val RECENT_READ_PER_FEED = 20
        const val ARCHIVE_PAGE = 50
        const val CURSOR_OVERLAP_SECONDS = 60
        const val PAGE = 250
        const val EDIT_CHUNK = 250
        const val SQL_CHUNK = 500
    }
}
