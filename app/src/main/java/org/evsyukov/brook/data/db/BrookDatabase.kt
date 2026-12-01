package org.evsyukov.brook.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteColumn
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase
import org.evsyukov.brook.data.social.Delivery
import org.evsyukov.brook.data.social.DeliveryDao

/** The data of one account; every account has a file of its own (`brook-<accountId>.db`). */
@Database(
    entities = [
        CategoryEntity::class,
        LabelEntity::class,
        FeedEntity::class,
        FeedSettingsEntity::class,
        EntryEntity::class,
        EntryLabelEntity::class,
        PendingActionEntity::class,
        SyncStateEntity::class,
        EntryFtsEntity::class,
        TranslationEntity::class,
        TranslationPreferencesEntity::class,
        Delivery::class,
    ],
    version = 8,
    autoMigrations = [
        AutoMigration(from = 1, to = 2, spec = BrookDatabase.SearchMigration::class),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8, spec = BrookDatabase.HistoryMigration::class),
    ],
)
abstract class BrookDatabase : RoomDatabase() {
    abstract fun translationDao(): TranslationDao
    abstract fun treeDao(): TreeDao
    abstract fun entryDao(): EntryDao
    abstract fun outboxDao(): OutboxDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun searchDao(): SearchDao
    abstract fun deliveryDao(): DeliveryDao

    /** Version 2 adds the search index; it fills from the entries already here on first use. */
    class SearchMigration : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) = createSearchTriggers(db)
    }

    @DeleteColumn(tableName = "sync_state", columnName = "newestId")
    class HistoryMigration : AutoMigrationSpec

    companion object {
        fun fileName(accountId: String) = "brook-$accountId.db"

        fun open(context: Context, accountId: String): BrookDatabase =
            Room.databaseBuilder(context, BrookDatabase::class.java, fileName(accountId)).withSearchTriggers().build()

        /** Room knows nothing of triggers: every builder of the database, tests included, adds them here. */
        fun <T : RoomDatabase> RoomDatabase.Builder<T>.withSearchTriggers(): RoomDatabase.Builder<T> =
            addCallback(
                object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) = createSearchTriggers(db)
                },
            )

        /** An entry that goes, or whose text changes, leaves the index until it is indexed again. */
        private fun createSearchTriggers(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS entries_fts_delete AFTER DELETE ON entries " +
                    "BEGIN DELETE FROM entries_fts WHERE rowid = old.id; END",
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS entries_fts_update AFTER UPDATE OF title, content, fullContent ON entries " +
                    "WHEN old.title IS NOT new.title OR old.content IS NOT new.content OR old.fullContent IS NOT new.fullContent " +
                    "BEGIN DELETE FROM entries_fts WHERE rowid = old.id; END",
            )
        }
    }
}
