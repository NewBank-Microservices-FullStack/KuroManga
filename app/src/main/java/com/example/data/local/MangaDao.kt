package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaDao {

  @Query("SELECT * FROM mangas ORDER BY rating DESC")
  fun getAllManga(): Flow<List<MangaEntity>>

  @Query("SELECT * FROM mangas WHERE id = :id")
  fun getMangaById(id: String): Flow<MangaEntity?>

  @Query("SELECT * FROM mangas WHERE id = :id")
  suspend fun getMangaByIdSync(id: String): MangaEntity?

  @Query("SELECT * FROM mangas WHERE isFavorite = 1 OR readingStatus != 'NONE' ORDER BY lastReadTimestamp DESC")
  fun getLibraryManga(): Flow<List<MangaEntity>>

  @Query("SELECT * FROM mangas WHERE downloadedChaptersCount > 0")
  fun getDownloadedManga(): Flow<List<MangaEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMangas(mangas: List<MangaEntity>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertMangasIgnore(mangas: List<MangaEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertManga(manga: MangaEntity)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertMangaIgnore(manga: MangaEntity)

  @Update
  suspend fun updateManga(manga: MangaEntity)

  @Query("DELETE FROM mangas WHERE sourceName = 'LOCAL' OR sourceName = 'COMICK'")
  suspend fun purgeAllLocalSeedManga()

  @Query("DELETE FROM chapters WHERE mangaId NOT IN (SELECT id FROM mangas)")
  suspend fun purgeOrphanChapters()

  @Query("DELETE FROM reading_history WHERE mangaId NOT IN (SELECT id FROM mangas)")
  suspend fun purgeOrphanHistory()

  @Query("UPDATE mangas SET totalChapters = :totalChapters WHERE id = :mangaId")
  suspend fun updateTotalChapters(mangaId: String, totalChapters: Int)

  @Query("UPDATE mangas SET readingStatus = :status WHERE id = :id")
  suspend fun updateReadingStatus(id: String, status: String)

  @Query("UPDATE mangas SET isFavorite = :isFavorite WHERE id = :id")
  suspend fun updateFavorite(id: String, isFavorite: Boolean)

  @Query("UPDATE mangas SET lastReadChapterId = :chapterId, lastReadChapterNum = :chapterNum, lastReadPage = :page, lastReadTimestamp = :timestamp WHERE id = :mangaId")
  suspend fun updateReadingProgress(
    mangaId: String,
    chapterId: String,
    chapterNum: Float,
    page: Int,
    timestamp: Long
  )

  @Query("UPDATE mangas SET downloadedChaptersCount = :count, storageSizeBytes = :storageBytes WHERE id = :mangaId")
  suspend fun updateMangaDownloadStats(mangaId: String, count: Int, storageBytes: Long)

  // Chapters
  @Query("SELECT * FROM chapters WHERE mangaId = :mangaId ORDER BY chapterNumber ASC")
  fun getChaptersForManga(mangaId: String): Flow<List<ChapterEntity>>

  @Query("SELECT * FROM chapters WHERE mangaId = :mangaId ORDER BY chapterNumber ASC")
  suspend fun getChaptersForMangaSync(mangaId: String): List<ChapterEntity>

  @Query("SELECT * FROM chapters WHERE id = :chapterId")
  fun getChapterById(chapterId: String): Flow<ChapterEntity?>

  @Query("SELECT * FROM chapters WHERE id = :chapterId")
  suspend fun getChapterByIdSync(chapterId: String): ChapterEntity?

  @Query("SELECT * FROM chapters WHERE isDownloaded = 1")
  fun getAllDownloadedChapters(): Flow<List<ChapterEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChapters(chapters: List<ChapterEntity>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertChaptersIgnore(chapters: List<ChapterEntity>)

  @Update
  suspend fun updateChapter(chapter: ChapterEntity)

  @Query("UPDATE chapters SET pageUrlsJson = :pageUrlsJson, pageCount = :pageCount WHERE id = :chapterId")
  suspend fun updateChapterPageUrls(chapterId: String, pageUrlsJson: String, pageCount: Int)

  @Query("UPDATE chapters SET pageUrlsJson = NULL WHERE isDownloaded = 0 AND (sourceUrl LIKE '%asuracomic%' OR sourceUrl LIKE '%asurascans%' OR id LIKE 'asura-%')")
  suspend fun clearCachedPageUrlsForAsura()

  @Query("SELECT * FROM mangas WHERE sourceName = 'ASURA' OR sourceUrl LIKE '%asuracomic%' OR sourceUrl LIKE '%/series/comics/%'")
  suspend fun getLegacyAsuraMangasSync(): List<MangaEntity>

  @Query("UPDATE chapters SET isRead = :isRead, readProgressPage = :page WHERE id = :chapterId")
  suspend fun updateChapterReadProgress(chapterId: String, isRead: Boolean, page: Int)

  @Query("UPDATE chapters SET isDownloaded = :isDownloaded, downloadProgress = :progress, downloadSizeBytes = :sizeBytes, downloadTimestamp = :timestamp WHERE id = :chapterId")
  suspend fun updateChapterDownloadStatus(
    chapterId: String,
    isDownloaded: Boolean,
    progress: Float,
    sizeBytes: Long,
    timestamp: Long
  )

  @Query("UPDATE chapters SET isDownloaded = 0, downloadProgress = 0, downloadSizeBytes = 0 WHERE mangaId = :mangaId")
  suspend fun removeDownloadsForManga(mangaId: String)

  @Query("UPDATE chapters SET isDownloaded = 0, downloadProgress = 0, downloadSizeBytes = 0")
  suspend fun removeAllDownloads()

  @Query("UPDATE mangas SET sourceName = :sourceName, sourceUrl = :sourceUrl WHERE id = :mangaId")
  suspend fun updateMangaSource(mangaId: String, sourceName: String, sourceUrl: String?)

  @Query("DELETE FROM chapters WHERE mangaId = :mangaId AND isDownloaded = 0")
  suspend fun deleteNonDownloadedChaptersForManga(mangaId: String)

  @Query("UPDATE mangas SET isFavorite = 0, readingStatus = 'NONE', lastReadChapterId = NULL, lastReadChapterNum = NULL, lastReadPage = 1, lastReadTimestamp = 0 WHERE id = :mangaId")
  suspend fun removeMangaFromLibraryAndProgress(mangaId: String)

  // Reading History
  @Query("SELECT * FROM reading_history ORDER BY readTimestamp DESC LIMIT 100")
  fun getReadingHistory(): Flow<List<HistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(history: HistoryEntity)

  @Query("SELECT * FROM reading_history WHERE mangaId = :mangaId AND chapterId = :chapterId ORDER BY readTimestamp DESC LIMIT 1")
  suspend fun getHistoryForChapterSync(mangaId: String, chapterId: String): HistoryEntity?

  @Query("UPDATE reading_history SET page = :page, readTimestamp = :timestamp WHERE id = :historyId")
  suspend fun updateHistoryProgress(historyId: Long, page: Int, timestamp: Long)

  @Query("DELETE FROM reading_history WHERE id = :historyId")
  suspend fun deleteHistoryById(historyId: Long)

  @Query("DELETE FROM reading_history WHERE mangaId = :mangaId")
  suspend fun deleteHistoryForManga(mangaId: String)

  @Query("DELETE FROM reading_history")
  suspend fun clearHistory()

  // Backup & Restore helpers
  @Query(
    """
    SELECT * FROM mangas
    WHERE sourceName NOT IN ('LOCAL', 'COMICK')
      AND (
        isFavorite = 1
        OR readingStatus != 'NONE'
        OR lastReadTimestamp > 0
        OR id IN (SELECT mangaId FROM reading_history)
        OR id IN (SELECT mangaId FROM chapters WHERE isRead = 1 OR readProgressPage > 1)
      )
    ORDER BY lastReadTimestamp DESC
    """
  )
  suspend fun getBackupMangasSync(): List<MangaEntity>

  @Query(
    """
    SELECT * FROM chapters
    WHERE isRead = 1
      OR readProgressPage > 1
      OR id IN (SELECT chapterId FROM reading_history)
      OR id IN (SELECT lastReadChapterId FROM mangas WHERE lastReadChapterId IS NOT NULL)
    """
  )
  suspend fun getBackupChaptersSync(): List<ChapterEntity>

  @Query("SELECT * FROM reading_history ORDER BY readTimestamp DESC LIMIT 500")
  suspend fun getAllHistorySync(): List<HistoryEntity>

  @Query("UPDATE mangas SET isFavorite = 0, readingStatus = 'NONE'")
  suspend fun resetAllLibraryFlags()

  @Query("UPDATE mangas SET lastReadChapterId = NULL, lastReadChapterNum = NULL, lastReadPage = 1, lastReadTimestamp = 0")
  suspend fun resetAllMangaProgress()

  @Query("UPDATE chapters SET isRead = 0, readProgressPage = 0")
  suspend fun resetAllChapterReadProgress()
}
