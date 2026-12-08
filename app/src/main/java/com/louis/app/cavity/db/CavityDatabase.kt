package com.louis.app.cavity.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.annotation.VisibleForTesting
import com.louis.app.cavity.db.dao.*
import com.louis.app.cavity.model.*

@Database(
    entities = [
        County::class,
        Wine::class,
        Bottle::class,
        Grape::class,
        Review::class,
        QGrape::class,
        FReview::class,
        HistoryEntry::class,
        Friend::class,
        Tag::class,
        Tasting::class,
        TastingXFriend::class,
        HistoryXFriend::class,
        TastingAction::class,
        TagXBottle::class
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
    ]

)
abstract class CavityDatabase : RoomDatabase() {
    abstract fun countyDao(): CountyDao
    abstract fun wineDao(): WineDao
    abstract fun bottleDao(): BottleDao
    abstract fun grapeDao(): GrapeDao
    abstract fun qGrapeDao(): QuantifiedGrapeDao
    abstract fun reviewDao(): ReviewDao
    abstract fun fReviewDao(): FilledReviewDao
    abstract fun historyDao(): HistoryDao
    abstract fun historyXFriendDao(): HistoryXFriendDao
    abstract fun friendDao(): FriendDao
    abstract fun statsDao(): StatsDao
    abstract fun tastingDao(): TastingDao
    abstract fun tastingXFriendDao(): TastingXFriendDao
    abstract fun tastingActionDao(): TastingActionDao
    abstract fun tagDao(): TagDao
    abstract fun tagXBottleDao(): TagXBottleDao

    companion object {
        @Volatile
        private var instance: CavityDatabase? = null

        fun getInstance(context: Context): CavityDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context).also { instance = it }
            }
        }

        @VisibleForTesting(otherwise = VisibleForTesting.NONE)
        fun installInstanceForTesting(database: CavityDatabase) {
            synchronized(this) {
                instance = database
            }
        }

        private fun buildDatabase(context: Context): CavityDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CavityDatabase::class.java,
                "cavity.db"
            )
                .addMigrations(MIGRATION_4_5)
                .build()
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val legacyBottleIds = mutableListOf<Long>()
                db.query("SELECT id FROM bottle WHERE id < 0").use { cursor ->
                    while (cursor.moveToNext()) {
                        legacyBottleIds += cursor.getLong(0)
                    }
                }

                legacyBottleIds.forEach { legacyBottleId ->
                    db.execSQL(
                        """
                            INSERT INTO bottle (
                                wine_id, vintage, apogee, is_favorite, price, currency,
                                other_info, buy_location, buy_date, tasting_taste_comment,
                                bottle_size, pdf_path, storage_location, alcohol, consumed, tasting_id
                            )
                            SELECT
                                wine_id, vintage, apogee, is_favorite, price, currency,
                                other_info, buy_location, buy_date, tasting_taste_comment,
                                bottle_size, pdf_path, storage_location, alcohol, consumed, tasting_id
                            FROM bottle WHERE id = ?
                        """.trimIndent(),
                        arrayOf(legacyBottleId)
                    )

                    val generatedBottleId = db.query("SELECT last_insert_rowid()").use { cursor ->
                        check(cursor.moveToFirst())
                        cursor.getLong(0)
                    }

                    listOf(
                        "q_grape",
                        "f_review",
                        "history_entry",
                        "tasting_action",
                        "tag_bottle_xref"
                    ).forEach { table ->
                        db.execSQL(
                            "UPDATE $table SET bottle_id = ? WHERE bottle_id = ?",
                            arrayOf(generatedBottleId, legacyBottleId)
                        )
                    }
                    db.execSQL("DELETE FROM bottle WHERE id = ?", arrayOf(legacyBottleId))
                }
            }
        }
    }
}
