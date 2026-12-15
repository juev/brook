package org.evsyukov.brook.data.db

import android.content.Context
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.evsyukov.brook.data.db.BrookDatabase.Companion.withSearchTriggers
import org.evsyukov.brook.data.search.SearchIndex
import org.evsyukov.brook.data.translation.TranslationCache
import org.evsyukov.brook.data.translation.TranslationProvider
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A database of version 1 keeps its entries in version 2, and they become searchable (R7). */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), BrookDatabase::class.java)

    @After
    fun tearDown() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun entriesOfVersionOneAreSearchedAfterTheMigration() = runBlocking<Unit> {
        helper.createDatabase(NAME, 1).use { db ->
            db.execSQL("INSERT INTO feeds VALUES ('feed/1', 'Feed', 'https://x/feed', '', '', NULL)")
            db.execSQL(
                "INSERT INTO entries (id, feedId, title, author, url, sortTime, content, enclosuresJson, isRead, isStarred) " +
                    "VALUES (1, 'feed/1', 'Старая запись', '', '', 100, '<p>Текст до миграции</p>', '', 0, 0)",
            )
        }
        helper.runMigrationsAndValidate(NAME, 2, true).close()

        val db = Room.databaseBuilder(context, BrookDatabase::class.java, NAME).withSearchTriggers().build()
        try {
            SearchIndex(db).indexMissing()
            assertThat(db.searchDao().unindexed(0, 10)).isEmpty()
            // The SQLite of the device folds the case of Cyrillic too.
            val source = db.entryDao().searchOldestFirst(SearchIndex.matchQuery("МИГРАЦ")!!, null, null, null)
            val page = source.load(PagingSource.LoadParams.Refresh(null, 10, false)) as PagingSource.LoadResult.Page
            assertThat(page.data.map { it.id }).containsExactly(1L)

            // The triggers of the migration take a deleted entry out of the index.
            db.entryDao().delete(listOf(1L))
            val left = db.query("SELECT COUNT(*) FROM entries_fts", null).use { it.moveToFirst(); it.getInt(0) }
            assertThat(left).isEqualTo(0)
            // Nothing is sent to a connected service for favorites made before it existed.
            assertThat(db.deliveryDao().all()).isEmpty()
        } finally {
            db.close()
        }
    }

    @Test
    fun favoritesSurviveTheUpgradeAndQueueNoDelivery() = runBlocking<Unit> {
        helper.createDatabase(NAME, 3).use { db ->
            db.execSQL("INSERT INTO feeds VALUES ('feed/1', 'Feed', 'https://x/feed', '', '', NULL)")
            db.execSQL(
                "INSERT INTO entries (id, feedId, title, author, url, sortTime, content, enclosuresJson, isRead, isStarred) " +
                    "VALUES (1, 'feed/1', 'Избранная запись', '', 'https://x/1', 100, '<p>Текст</p>', '', 0, 1)",
            )
        }
        helper.runMigrationsAndValidate(NAME, 4, true).close()

        val db = Room.databaseBuilder(context, BrookDatabase::class.java, NAME).build()
        try {
            assertThat(db.entryDao().entries(listOf(1L)).single().isStarred).isTrue()
            assertThat(db.deliveryDao().all()).isEmpty()
        } finally {
            db.close()
        }
    }

    @Test
    fun versionTwoEntriesSurviveTranslationCacheMigration() = runBlocking<Unit> {
        helper.createDatabase(NAME,2).use { db ->
            db.execSQL("INSERT INTO entries (id,feedId,title,author,url,sortTime,content,enclosuresJson,isRead,isStarred,readAt,fullContent) VALUES (1,'feed/1','Original','','',100,'<p>RSS</p>','',1,1,123,'<p>Full</p>')")
        }
        helper.runMigrationsAndValidate(NAME,3,true).close()
        val db=Room.databaseBuilder(context,BrookDatabase::class.java,NAME).withSearchTriggers().build()
        try {
            val entry=db.entryDao().entryNow(1)!!
            assertThat(entry.content).isEqualTo("<p>RSS</p>")
            assertThat(entry.fullContent).isEqualTo("<p>Full</p>")
            assertThat(entry.isRead && entry.isStarred).isTrue()
            assertThat(entry.readAt).isEqualTo(123L)
            assertThat(db.translationDao().preferences()).isNull()
            assertThat(db.translationDao().read(1,false,"missing","ru")).isNull()
        } finally { db.close() }
    }

    @Test
    fun freshgoPreferencesAndCacheSurviveLibreTranslateMigration() = runBlocking<Unit> {
        helper.createDatabase(NAME, 4).use { db ->
            db.execSQL("INSERT INTO entries (id,feedId,title,author,url,sortTime,content,enclosuresJson,isRead,isStarred) VALUES (1,'feed/1','Original','','',100,'RSS','',0,0)")
            db.execSQL("INSERT INTO translation_preferences VALUES (0,'ru',1)")
            db.execSQL("INSERT INTO translations (entryId,fullText,language,format,sourceHash,reply) VALUES (1,0,'ru',1,'hash','cached')")
        }
        helper.runMigrationsAndValidate(NAME, 6, true).close()
        val db = Room.databaseBuilder(context, BrookDatabase::class.java, NAME).build()
        try {
            assertThat(db.translationDao().preferences()).isEqualTo(TranslationPreferencesEntity(language = "ru", consent = true))
            assertThat(TranslationCache(db).preferences().provider).isEqualTo(TranslationProvider.FRESHGO)
            assertThat(db.translationDao().read(1, false, "hash", "ru")).isEqualTo("cached")
        } finally { db.close() }
    }

    @Test
    fun rc5LibreTranslateAccountKeepsItsProviderAndEncryptedKey() = runBlocking<Unit> {
        helper.createDatabase(NAME, 5).use { db ->
            db.execSQL("INSERT INTO translation_preferences VALUES (0,'de',0,'https://translate.example/','encrypted')")
        }
        helper.runMigrationsAndValidate(NAME, 6, true).close()
        val db = Room.databaseBuilder(context, BrookDatabase::class.java, NAME).build()
        try {
            val prefs = TranslationCache(db).preferences()
            assertThat(prefs.provider).isEqualTo(TranslationProvider.LIBRE_TRANSLATE)
            assertThat(prefs.language).isEqualTo("de")
            assertThat(prefs.libre?.server?.toString()).isEqualTo("https://translate.example/")
            assertThat(db.translationDao().preferences()?.libreKey).isEqualTo("encrypted")
        } finally { db.close() }
    }

    @Test
    fun versionSixOfflineAccountKeepsItsRussianDefaultAndServerSettings() = runBlocking<Unit> {
        helper.createDatabase(NAME, 6).use { db ->
            db.execSQL(
                "INSERT INTO translation_preferences (key, language, consent, libreServer, libreKey, provider) " +
                    "VALUES (0,'pt-BR',1,'https://translate.example/','encrypted','ON_DEVICE')",
            )
        }
        helper.runMigrationsAndValidate(NAME, 7, true).close()
        val db = Room.databaseBuilder(context, BrookDatabase::class.java, NAME).build()
        try {
            val prefs = TranslationCache(db).preferences()
            assertThat(prefs.provider).isEqualTo(TranslationProvider.ON_DEVICE)
            assertThat(prefs.offlineLanguage).isEqualTo("ru")
            assertThat(prefs.language).isEqualTo("pt-BR")
            assertThat(prefs.consent).isTrue()
            assertThat(prefs.libre?.server?.toString()).isEqualTo("https://translate.example/")
            assertThat(db.translationDao().preferences()?.libreKey).isEqualTo("encrypted")
        } finally { db.close() }
    }

    @Test
    fun versionSevenPreservesFeedSettingsAndSyncTimeWhenAddingHistoryState() = runBlocking<Unit> {
        val lastSyncAt = 1_800_000_000_000L
        helper.createDatabase(NAME, 7).use { db ->
            db.execSQL(
                "INSERT INTO feeds (id, title, url, htmlUrl, iconUrl, categoryName) " +
                    "VALUES ('feed/1', 'Feed', 'https://x/feed', 'https://x', 'https://x/icon', 'News')",
            )
            db.execSQL("INSERT INTO feed_settings (feedId, alwaysFullText) VALUES ('feed/1', 1)")
            db.execSQL("INSERT INTO sync_state (key, newestId, lastSyncAt) VALUES (0, 1700000000000000, $lastSyncAt)")
        }
        helper.runMigrationsAndValidate(NAME, 8, true).close()

        val db = Room.databaseBuilder(context, BrookDatabase::class.java, NAME).build()
        try {
            val feed = db.treeDao().feed("feed/1")!!
            assertThat(feed.title).isEqualTo("Feed")
            assertThat(feed.url).isEqualTo("https://x/feed")
            assertThat(feed.categoryName).isEqualTo("News")
            assertThat(feed.history).isEqualTo(FeedHistory.NONE)
            assertThat(db.treeDao().feedSettings("feed/1").first()?.alwaysFullText).isTrue()
            assertThat(db.syncStateDao().get()?.lastSyncAt).isEqualTo(lastSyncAt)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
