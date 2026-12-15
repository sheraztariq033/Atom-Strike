package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HighScoreRecord::class,
        CareerProfile::class,
        DailyContractRecord::class,
        DailyOperationRecord::class
    ],
    version = 6,
    exportSchema = true
)
abstract class AtomStrikeDatabase : RoomDatabase() {
    abstract fun highScoreDao(): HighScoreDao
    abstract fun careerProfileDao(): CareerProfileDao
    abstract fun dailyOpsDao(): DailyOpsDao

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
                db.execSQL("ALTER TABLE career_profile ADD COLUMN commandCredits INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN currentStreak INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN bestStreak INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN lastStreakEpochDay INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN lastStreakRewardClaimedEpochDay INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN completedContractsTotal INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN completedDailyOpsTotal INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE career_profile ADD COLUMN unlockedBadges TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_contracts` (
                        `id` TEXT NOT NULL,
                        `epochDay` INTEGER NOT NULL,
                        `slotIndex` INTEGER NOT NULL,
                        `templateId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `metricType` TEXT NOT NULL,
                        `targetMapName` TEXT,
                        `targetValue` INTEGER NOT NULL,
                        `progress` INTEGER NOT NULL,
                        `rewardCredits` INTEGER NOT NULL,
                        `isClaimed` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_operations` (
                        `epochDay` INTEGER NOT NULL,
                        `codeName` TEXT NOT NULL,
                        `seed` INTEGER NOT NULL,
                        `seedDisplayCode` TEXT NOT NULL,
                        `mapName` TEXT NOT NULL,
                        `difficultyName` TEXT NOT NULL,
                        `modifierId` TEXT NOT NULL,
                        `modifierLabel` TEXT NOT NULL,
                        `scoreBonusPercent` INTEGER NOT NULL,
                        `rewardCredits` INTEGER NOT NULL,
                        `bestScore` INTEGER NOT NULL,
                        `bestWave` INTEGER NOT NULL,
                        `attempts` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `completionRewardClaimed` INTEGER NOT NULL,
                        PRIMARY KEY(`epochDay`)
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
