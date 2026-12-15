package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [HighScoreRecord::class, CareerProfile::class, PurchaseLedgerRecord::class],
    version = 6,
    exportSchema = true
)
abstract class AtomStrikeDatabase : RoomDatabase() {
    abstract fun highScoreDao(): HighScoreDao
    abstract fun careerProfileDao(): CareerProfileDao
    abstract fun purchaseLedgerDao(): PurchaseLedgerDao

    companion object {
        const val DATABASE_NAME = "atom_strike_local.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN selectedMapName TEXT NOT NULL DEFAULT 'NEO_TOKYO'"
                )
                db.execSQL(
                    "ALTER TABLE high_scores ADD COLUMN mapName TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN reducedMotionEnabled INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN dailyBountyEpochDay INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN dailyBountyProgress INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN dailyBountyClaimed INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN loginStreakDays INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN sfxVolume REAL NOT NULL DEFAULT 1.0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN reducedFlashAndShake INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN atomCoresBalance INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN removeAdsOwned INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN starterBundleClaimed INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN purchasedSkinIds TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE career_profile ADD COLUMN bonusDraftRerolls INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_ledger` (
                        `purchaseToken` TEXT NOT NULL,
                        `productId` TEXT NOT NULL,
                        `orderId` TEXT NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `state` TEXT NOT NULL,
                        `coresGranted` INTEGER NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        PRIMARY KEY(`purchaseToken`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Explicit Room schema migration registry. Every future schema version bump must
         * append a verified [Migration] here instead of dropping tables.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6
        )

        @Volatile
        private var INSTANCE: AtomStrikeDatabase? = null

        fun getInstance(context: Context): AtomStrikeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AtomStrikeDatabase::class.java,
                    DATABASE_NAME
                ).addMigrations(*MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
