package com.bbbbqaq.noisefloor.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ShowEntity::class,
        EpisodeEntity::class,
        BindingEntity::class,
        ProgressEntity::class,
        BookmarkEntity::class,
        RadioStationEntity::class,
        DownloadEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun libraryDao(): LibraryDao

    companion object {
        private const val CREATE_RADIO_STATIONS = """
            CREATE TABLE IF NOT EXISTS `radio_stations` (
                `id` TEXT NOT NULL PRIMARY KEY,
                `name` TEXT NOT NULL,
                `streamUrl` TEXT NOT NULL,
                `frequency` REAL NOT NULL,
                `region` TEXT NOT NULL,
                `tags` TEXT NOT NULL,
                `codec` TEXT NOT NULL,
                `homepage` TEXT NOT NULL,
                `favicon` TEXT
            )
        """

        /** v2：节目增加封面与简介（供订阅管理 / 播客主页使用） */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shows ADD COLUMN artworkUrl TEXT")
                db.execSQL("ALTER TABLE shows ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v3：移除早期内置模拟节目及其绑定、进度、书签，只保留用户真实订阅的 RSS 节目 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val presetShows = "SELECT id FROM shows WHERE feedUrl IS NULL"
                db.execSQL("DELETE FROM bookmarks WHERE showId IN ($presetShows)")
                db.execSQL("DELETE FROM progress WHERE episodeId IN (SELECT id FROM episodes WHERE showId IN ($presetShows))")
                db.execSQL("DELETE FROM bindings WHERE showId IN ($presetShows)")
                db.execSQL("DELETE FROM episodes WHERE showId IN ($presetShows)")
                db.execSQL("DELETE FROM shows WHERE feedUrl IS NULL")
            }
        }

        /** v4：调频FM无线广播电台订阅表 */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_RADIO_STATIONS)
            }
        }

        /** v5：清除早期预置的模拟电台数据，调频FM 只保留用户自己订阅的真实电台 */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM radio_stations WHERE id LIKE 'rb-preset-%'")
            }
        }

        /** v6：频点绑定收敛为 bindings 单表 —— 回填旧 presetFrequency，重建 shows 去掉 presetBand / presetFrequency 两列 */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "INSERT OR IGNORE INTO bindings (showId, frequency, updatedAt) " +
                        "SELECT id, presetFrequency, addedAt FROM shows WHERE presetFrequency IS NOT NULL"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shows_new` (
                        `id` TEXT NOT NULL,
                        `showName` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `categoryTag` TEXT NOT NULL,
                        `isQueued` INTEGER NOT NULL,
                        `queueAddedAt` INTEGER NOT NULL,
                        `hasNewUpdate` INTEGER NOT NULL,
                        `feedUrl` TEXT,
                        `artworkUrl` TEXT,
                        `summary` TEXT NOT NULL DEFAULT '',
                        `sortOrder` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO `shows_new` (`id`,`showName`,`host`,`category`,`categoryTag`,`isQueued`," +
                        "`queueAddedAt`,`hasNewUpdate`,`feedUrl`,`artworkUrl`,`summary`,`sortOrder`,`addedAt`) " +
                        "SELECT `id`,`showName`,`host`,`category`,`categoryTag`,`isQueued`," +
                        "`queueAddedAt`,`hasNewUpdate`,`feedUrl`,`artworkUrl`,`summary`,`sortOrder`,`addedAt` FROM `shows`"
                )
                db.execSQL("DROP TABLE `shows`")
                db.execSQL("ALTER TABLE `shows_new` RENAME TO `shows`")
            }
        }

        /** v7：单集封面（RSS item 级 itunes:image）；旧数据为 NULL，展示时回退到所属节目封面 */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN artworkUrl TEXT")
            }
        }

        /** v8：单集发布时间与首次收录时间（支撑「最近 7 天更新 + 订阅后新出现」的表盘自动入选）；旧数据收录时间按订阅时间回填 */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN publishedAt INTEGER")
                db.execSQL("ALTER TABLE episodes ADD COLUMN firstSeenAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE episodes SET firstSeenAt = COALESCE((SELECT addedAt FROM shows WHERE shows.id = episodes.showId), 0)"
                )
            }
        }

        private const val CREATE_DOWNLOADS = """
            CREATE TABLE IF NOT EXISTS `downloads` (
                `episodeId` TEXT NOT NULL PRIMARY KEY,
                `showId` TEXT NOT NULL,
                `audioUrl` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `sizeBytes` INTEGER NOT NULL,
                `downloadedAt` INTEGER NOT NULL
            )
        """

        private const val CREATE_DOWNLOADS_INDEX =
            "CREATE INDEX IF NOT EXISTS `index_downloads_showId` ON `downloads` (`showId`)"

        /** v9：单集离线下载记录（本机文件元数据，独立于备份） */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_DOWNLOADS)
                db.execSQL(CREATE_DOWNLOADS_INDEX)
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "noise_floor.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
