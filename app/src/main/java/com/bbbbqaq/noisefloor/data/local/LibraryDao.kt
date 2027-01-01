package com.bbbbqaq.noisefloor.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface LibraryDao {

    @Query("SELECT * FROM shows ORDER BY sortOrder ASC, addedAt ASC")
    suspend fun allShows(): List<ShowEntity>

    @Query("SELECT * FROM shows WHERE id = :showId LIMIT 1")
    suspend fun showById(showId: String): ShowEntity?

    @Query("SELECT * FROM episodes ORDER BY showId ASC, sortOrder ASC")
    suspend fun allEpisodes(): List<EpisodeEntity>

    @Query("SELECT * FROM bindings")
    suspend fun allBindings(): List<BindingEntity>

    @Query("SELECT * FROM progress")
    suspend fun allProgress(): List<ProgressEntity>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC, rowid DESC")
    suspend fun allBookmarks(): List<BookmarkEntity>

    @Query("SELECT COUNT(*) FROM shows")
    suspend fun showCount(): Int

    @Query("SELECT MIN(sortOrder) FROM shows")
    suspend fun minSortOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShow(show: ShowEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShows(shows: List<ShowEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(episodes: List<EpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBinding(binding: BindingEntity)

    @Query("DELETE FROM bindings WHERE showId = :showId")
    suspend fun deleteBinding(showId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: ProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: String)

    @Query("DELETE FROM shows WHERE id = :showId")
    suspend fun deleteShow(showId: String)

    @Query("DELETE FROM episodes WHERE showId = :showId")
    suspend fun deleteEpisodesForShow(showId: String)

    @Query("DELETE FROM progress WHERE episodeId IN (SELECT id FROM episodes WHERE showId = :showId)")
    suspend fun deleteProgressForShow(showId: String)

    @Query("DELETE FROM bookmarks WHERE showId = :showId")
    suspend fun deleteBookmarksForShow(showId: String)

    @Query("SELECT * FROM radio_stations ORDER BY frequency ASC")
    suspend fun allRadioStations(): List<RadioStationEntity>

    @Query("SELECT COUNT(*) FROM radio_stations")
    suspend fun radioStationCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadioStation(station: RadioStationEntity)

    @Query("DELETE FROM radio_stations WHERE id = :stationId")
    suspend fun deleteRadioStation(stationId: String)

    // —— 单集离线下载记录 ——

    @Query("SELECT * FROM downloads ORDER BY downloadedAt DESC")
    suspend fun allDownloads(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE showId = :showId")
    suspend fun downloadsForShow(showId: String): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(download: DownloadEntity)

    @Query("DELETE FROM downloads WHERE episodeId = :episodeId")
    suspend fun deleteDownload(episodeId: String)

    @Query("DELETE FROM downloads WHERE showId = :showId")
    suspend fun deleteDownloadsForShow(showId: String)

    // —— 备份恢复：整库清空 + 批量写入（在调用方事务内执行） ——

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBindings(bindings: List<BindingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgressList(progress: List<ProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmarks(bookmarks: List<BookmarkEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadioStations(stations: List<RadioStationEntity>)

    @Query("DELETE FROM shows")
    suspend fun clearShows()

    @Query("DELETE FROM episodes")
    suspend fun clearEpisodes()

    @Query("DELETE FROM bindings")
    suspend fun clearBindings()

    @Query("DELETE FROM progress")
    suspend fun clearProgress()

    @Query("DELETE FROM bookmarks")
    suspend fun clearBookmarks()

    @Query("DELETE FROM radio_stations")
    suspend fun clearRadioStations()
}
