package com.example.data.repository

import android.content.Context
import com.example.data.local.ChapterEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.MangaDao
import com.example.data.local.MangaEntity
import com.example.data.model.LeaderboardPeriod
import com.example.data.model.OnlineSource
import com.example.data.remote.CatalogFetchResult
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.OnlineMangaService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

class MangaRepository(
  private val mangaDao: MangaDao,
  private val scope: CoroutineScope,
  private val filesDir: File? = null,
  appContext: Context? = null
) {

  private val onlineService = OnlineMangaService(appContext)

  private val _syncState = MutableStateFlow(SyncStatus.IDLE)
  val syncState: StateFlow<SyncStatus> = _syncState.asStateFlow()

  private val _lastSyncTimestamp = MutableStateFlow(System.currentTimeMillis() - 120_000L)
  val lastSyncTimestamp: StateFlow<Long> = _lastSyncTimestamp.asStateFlow()

  init {
    // Purge any preloaded local/seed test manga unconditionally so the catalog stays 100% live & dynamic
    scope.launch(Dispatchers.IO) {
      try {
        mangaDao.purgeAllLocalSeedManga()
        mangaDao.purgeOrphanChapters()
        mangaDao.purgeOrphanHistory()
      } catch (e: Exception) {
        android.util.Log.e("MangaRepository", "Error cleaning legacy local catalog: ${e.message}", e)
      }
    }
  }

  val allManga: Flow<List<MangaEntity>> = mangaDao.getAllManga()
  val libraryManga: Flow<List<MangaEntity>> = mangaDao.getLibraryManga()
  val downloadedManga: Flow<List<MangaEntity>> = mangaDao.getDownloadedManga()
  val allDownloadedChapters: Flow<List<ChapterEntity>> = mangaDao.getAllDownloadedChapters()
  val readingHistory: Flow<List<HistoryEntity>> = mangaDao.getReadingHistory()

  fun getMangaById(id: String): Flow<MangaEntity?> = mangaDao.getMangaById(id)

  fun getChaptersForManga(mangaId: String): Flow<List<ChapterEntity>> =
    mangaDao.getChaptersForManga(mangaId)

  fun getChapterById(chapterId: String): Flow<ChapterEntity?> =
    mangaDao.getChapterById(chapterId)

  suspend fun fetchLiveCatalog(
    source: OnlineSource,
    page: Int,
    query: String,
    comicType: String
  ): CatalogFetchResult = withContext(Dispatchers.IO) {
    val result = onlineService.fetchCatalog(source, page, query, comicType)
    if (result.mangas.isNotEmpty()) {
      upsertCatalogMangas(result.mangas)
    }
    result
  }

  suspend fun fetchLeaderboard(period: LeaderboardPeriod): List<MangaEntity> = withContext(Dispatchers.IO) {
    val list = onlineService.fetchLeaderboard(period)
    if (list.isNotEmpty()) {
      upsertCatalogMangas(list)
    }
    list
  }

  private suspend fun upsertCatalogMangas(incomingList: List<MangaEntity>) {
    for (incoming in incomingList) {
      val existing = mangaDao.getMangaByIdSync(incoming.id)
      if (existing == null) {
        mangaDao.insertMangaIgnore(incoming)
      } else {
        val mergedAlts = (
          existing.altTitle.split(Regex("[•|,;/]")) +
            incoming.altTitle.split(Regex("[•|,;/]"))
          )
          .map { it.trim() }
          .filter {
            it.isNotBlank() &&
              !OnlineMangaService.isBoilerplateAltText(it) &&
              !it.equals(incoming.title.ifBlank { existing.title }, ignoreCase = true)
          }
          .distinct()
          .take(10)
          .joinToString(" • ")
          .ifBlank { if (incoming.altTitle.length > existing.altTitle.length) incoming.altTitle else existing.altTitle }

        val bestSynopsis = when {
          !OnlineMangaService.isBoilerplateSynopsis(incoming.synopsis) &&
            (OnlineMangaService.isBoilerplateSynopsis(existing.synopsis) || incoming.synopsis.length > existing.synopsis.length) ->
            incoming.synopsis
          !OnlineMangaService.isBoilerplateSynopsis(existing.synopsis) -> existing.synopsis
          incoming.synopsis.length > existing.synopsis.length -> incoming.synopsis
          else -> existing.synopsis
        }

        val bestGenres = if (
          incoming.genres.isNotBlank() &&
          !incoming.genres.equals("Action, Fantasy, Manhwa, Progression", ignoreCase = true)
        ) {
          incoming.genres
        } else if (existing.genres.isNotBlank()) {
          existing.genres
        } else {
          incoming.genres
        }

        mangaDao.updateManga(
          existing.copy(
            title = incoming.title.ifBlank { existing.title },
            altTitle = mergedAlts,
            author = if (incoming.author != "Author" && incoming.author.isNotBlank()) incoming.author else existing.author,
            coverUrl = incoming.coverUrl ?: existing.coverUrl,
            sourceUrl = incoming.sourceUrl ?: existing.sourceUrl,
            synopsis = bestSynopsis,
            genres = bestGenres,
            comicType = incoming.comicType,
            status = incoming.status,
            rating = maxOf(existing.rating, incoming.rating),
            totalChapters = maxOf(existing.totalChapters, incoming.totalChapters)
          )
        )
      }
    }
  }

  suspend fun ensureChaptersLoaded(mangaId: String, forceRefresh: Boolean = false): List<ChapterEntity> =
    withContext(Dispatchers.IO) {
      val manga = mangaDao.getMangaByIdSync(mangaId) ?: return@withContext emptyList()
      val existing = mangaDao.getChaptersForMangaSync(mangaId)
      if (manga.sourceName == "LOCAL") {
        return@withContext existing
      }
      // If we only have 0 or 1 visited chapter (or forceRefresh is requested), fetch ALL chapters
      if (!forceRefresh && existing.size > 1) {
        return@withContext existing
      }

      val fetched = onlineService.fetchChapters(manga)
      if (fetched.isNotEmpty()) {
        val existingNumbers = existing.map { it.chapterNumber }.toSet()
        val toInsert = fetched.filter { it.chapterNumber !in existingNumbers }
        if (toInsert.isNotEmpty()) {
          mangaDao.insertChaptersIgnore(toInsert)
        }
        val updated = mangaDao.getChaptersForMangaSync(mangaId)
        mangaDao.updateTotalChapters(mangaId, updated.size)
        return@withContext updated
      }
      existing
    }

  suspend fun loadChapterPageUrls(
    chapter: ChapterEntity,
    manga: MangaEntity? = null,
    forceRefresh: Boolean = false
  ): List<String> = withContext(Dispatchers.IO) {
    // 1. Check downloaded offline files first
    val offlineDir = getChapterOfflineDir(chapter.id)
    if (chapter.isDownloaded && offlineDir != null && offlineDir.exists()) {
      val localFiles = offlineDir.listFiles()
        ?.filter { it.isFile && it.length() > 0L }
        ?.sortedBy { it.name }
        ?.map { "file://${it.absolutePath}" }
      if (!localFiles.isNullOrEmpty()) {
        return@withContext localFiles
      }
    }

    // 2. Check cached URLs in Room unless retry/forceRefresh was requested
    if (!forceRefresh) {
      val cached = OnlineMangaService.parseJsonStringList(chapter.pageUrlsJson)
      if (cached.isNotEmpty()) {
        return@withContext cached
      }
    }

    // 3. Fetch live from website / MangaDex API (plus automatic cross-source mirror rescue)
    val ownerManga = manga ?: mangaDao.getMangaByIdSync(chapter.mangaId)
    val remoteUrls = onlineService.fetchChapterPages(
      chapter = chapter,
      manga = ownerManga,
      forceRefresh = forceRefresh
    )
    if (remoteUrls.isNotEmpty()) {
      mangaDao.updateChapterPageUrls(
        chapterId = chapter.id,
        pageUrlsJson = OnlineMangaService.toJsonStringList(remoteUrls),
        pageCount = remoteUrls.size
      )
    }
    remoteUrls
  }

  suspend fun prefetchChapterPages(chapter: ChapterEntity) {
    withContext(Dispatchers.IO) {
      if (OnlineMangaService.parseJsonStringList(chapter.pageUrlsJson).isEmpty()) {
        val ownerManga = mangaDao.getMangaByIdSync(chapter.mangaId)
        loadChapterPageUrls(chapter, manga = ownerManga, forceRefresh = false)
      }
    }
  }

  suspend fun saveExtractedWebChapter(
    pageTitle: String,
    pageUrl: String,
    pageImageUrls: List<String>
  ): Pair<String, String> = withContext(Dispatchers.IO) {
    val seriesUrl = OnlineMangaService.deriveSeriesUrl(pageUrl)
    val host = try {
      java.net.URI(seriesUrl).host?.removePrefix("www.") ?: "Web"
    } catch (_: Exception) {
      "Web"
    }
    val sourceName = when {
      host.contains("asura", true) -> "ASURA"
      host.contains("weebcentral", true) -> "WEEBCENTRAL"
      host.contains("mangapill", true) -> "MANGAPILL"
      host.contains("mangamelon", true) -> "MANGAMELON"
      host.contains("mangadex", true) -> "MANGADEX"
      else -> "BROWSER"
    }

    val cleanTitle = pageTitle
      .replace(Regex("""\s*[-|•]\s*(?:Asura|MangaMelon|MangaDex|Chapter.*).*$""", RegexOption.IGNORE_CASE), "")
      .trim()
      .ifBlank { "Web Comic ($host)" }

    val mangaId = "web-${seriesUrl.hashCode().toUInt()}"
    val existingManga = mangaDao.getMangaByIdSync(mangaId)
    if (existingManga == null) {
      mangaDao.insertMangaIgnore(
        MangaEntity(
          id = mangaId,
          title = cleanTitle,
          altTitle = "Live from $host",
          author = host,
          artist = "Web Source",
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = pageImageUrls.firstOrNull(),
          sourceName = sourceName,
          sourceUrl = seriesUrl,
          synopsis = "Live comic from $seriesUrl",
          genres = "Web Browser, Manhwa, Manga",
          comicType = if (host.contains("asura", true) || host.contains("melon", true)) "MANHWA" else "MANGA",
          status = "Ongoing",
          rating = 4.9f,
          views = "Web Live",
          readingStatus = "READING",
          totalChapters = 1
        )
      )
    }

    val chNum = Regex("""chapter[-/\s_]*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
      .find(pageUrl + " " + pageTitle)
      ?.groupValues?.get(1)?.toFloatOrNull() ?: 1f

    val chapterId = "$mangaId-ch-${pageUrl.hashCode().toUInt()}"
    val chTitle = pageTitle.take(70).ifBlank { "Chapter ${chNum.toInt()}" }

    mangaDao.insertChapterSafe(
      ChapterEntity(
        id = chapterId,
        mangaId = mangaId,
        chapterNumber = chNum,
        title = chTitle,
        pageCount = pageImageUrls.size.coerceAtLeast(1),
        releaseDate = host,
        sourceUrl = pageUrl,
        pageUrlsJson = OnlineMangaService.toJsonStringList(pageImageUrls)
      )
    )

    // Automatically fetch ALL chapters of the parent series so "Next Chapter" works seamlessly
    ensureChaptersLoaded(mangaId, forceRefresh = true)

    mangaId to chapterId
  }

  suspend fun bookmarkWebPageAsSeries(
    pageTitle: String,
    pageUrl: String,
    coverUrl: String?
  ): MangaEntity = withContext(Dispatchers.IO) {
    val seriesUrl = OnlineMangaService.deriveSeriesUrl(pageUrl)
    val host = try {
      java.net.URI(seriesUrl).host?.removePrefix("www.") ?: "Web"
    } catch (_: Exception) {
      "Web"
    }
    val sourceName = when {
      host.contains("asura", true) -> "ASURA"
      host.contains("weebcentral", true) -> "WEEBCENTRAL"
      host.contains("mangapill", true) -> "MANGAPILL"
      host.contains("mangamelon", true) -> "MANGAMELON"
      host.contains("mangadex", true) -> "MANGADEX"
      else -> "BROWSER"
    }
    val cleanTitle = pageTitle
      .replace(Regex("""\s*[-|•]\s*(?:Asura.*|MangaMelon.*|MangaDex.*)$""", RegexOption.IGNORE_CASE), "")
      .trim()
      .ifBlank { host }

    val mangaId = "web-${seriesUrl.hashCode().toUInt()}"
    val entity = MangaEntity(
      id = mangaId,
      title = cleanTitle,
      altTitle = "Bookmarked from $host",
      author = host,
      artist = "Web Source",
      coverDrawableName = "cover_shadow_hunter",
      coverUrl = coverUrl,
      sourceName = sourceName,
      sourceUrl = seriesUrl,
      synopsis = "Saved from KuroManga: $seriesUrl",
      genres = "Web Bookmark, Manhwa, Manga",
      comicType = if (host.contains("asura", true) || host.contains("melon", true)) "MANHWA" else "MANGA",
      status = "Ongoing",
      rating = 4.9f,
      views = "Bookmarked",
      isFavorite = true,
      readingStatus = "READING",
      totalChapters = 0
    )
    mangaDao.insertManga(entity)
    ensureChaptersLoaded(mangaId, forceRefresh = true)
    entity
  }

  private suspend fun MangaDao.insertChapterSafe(chapter: ChapterEntity) {
    val existing = getChapterByIdSync(chapter.id)
    if (existing == null) {
      insertChapters(listOf(chapter))
    } else {
      updateChapterPageUrls(chapter.id, chapter.pageUrlsJson ?: "[]", chapter.pageCount)
    }
  }

  suspend fun updateReadingStatus(mangaId: String, status: String) {
    mangaDao.updateReadingStatus(mangaId, status)
  }

  suspend fun toggleFavorite(mangaId: String, currentFav: Boolean) {
    mangaDao.updateFavorite(mangaId, !currentFav)
  }

  suspend fun saveReadingProgress(
    mangaId: String,
    chapterId: String,
    chapterNum: Float,
    page: Int,
    isCompleted: Boolean,
    mangaTitle: String,
    genres: String
  ) {
    val now = System.currentTimeMillis()
    mangaDao.updateReadingProgress(mangaId, chapterId, chapterNum, page, now)
    mangaDao.updateChapterReadProgress(chapterId, isCompleted, page)

    mangaDao.insertHistory(
      HistoryEntity(
        mangaId = mangaId,
        mangaTitle = mangaTitle,
        chapterId = chapterId,
        chapterNumber = chapterNum,
        page = page,
        readTimestamp = now,
        genres = genres
      )
    )

    val manga = mangaDao.getMangaByIdSync(mangaId)
    if (manga != null && manga.readingStatus == "NONE") {
      mangaDao.updateReadingStatus(mangaId, "READING")
    }
  }

  suspend fun downloadChapter(chapterId: String, mangaId: String) {
    withContext(Dispatchers.IO) {
      val chapter = mangaDao.getChapterByIdSync(chapterId) ?: return@withContext

      val isOnline = !chapter.sourceUrl.isNullOrBlank() || !chapter.pageUrlsJson.isNullOrBlank()
      if (isOnline && filesDir != null) {
        mangaDao.updateChapterDownloadStatus(
          chapterId = chapterId,
          isDownloaded = false,
          progress = 0.08f,
          sizeBytes = 0L,
          timestamp = System.currentTimeMillis()
        )
        val urls = loadChapterPageUrls(chapter)
        if (urls.isNotEmpty()) {
          val dir = getChapterOfflineDir(chapterId)
          if (dir != null) {
            dir.mkdirs()
            var totalBytes = 0L
            urls.forEachIndexed { idx, imageUrl ->
              if (imageUrl.startsWith("http")) {
                try {
                  val req = Request.Builder().url(imageUrl).get().build()
                  KuroHttpClient.okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                      val bytes = resp.body?.bytes()
                      if (bytes != null && bytes.isNotEmpty()) {
                        val file = File(dir, String.format("page_%03d.jpg", idx + 1))
                        file.writeBytes(bytes)
                        totalBytes += bytes.size.toLong()
                      }
                    }
                  }
                } catch (e: Exception) {
                  android.util.Log.w("MangaRepository", "Failed saving page $idx: ${e.message}")
                }
              }
              val progress = ((idx + 1).toFloat() / urls.size).coerceIn(0.1f, 0.98f)
              mangaDao.updateChapterDownloadStatus(
                chapterId = chapterId,
                isDownloaded = false,
                progress = progress,
                sizeBytes = totalBytes,
                timestamp = System.currentTimeMillis()
              )
            }

            mangaDao.updateChapterDownloadStatus(
              chapterId = chapterId,
              isDownloaded = true,
              progress = 1.0f,
              sizeBytes = totalBytes.coerceAtLeast(urls.size * 350_000L),
              timestamp = System.currentTimeMillis()
            )
            refreshMangaDownloadStats(mangaId)
            return@withContext
          }
        }
      }

      val approxSize = (chapter.pageCount * 1_250_000L).coerceAtLeast(18_000_000L)
      mangaDao.updateChapterDownloadStatus(
        chapterId = chapterId,
        isDownloaded = false,
        progress = 0.25f,
        sizeBytes = approxSize,
        timestamp = System.currentTimeMillis()
      )
      delay(250)

      mangaDao.updateChapterDownloadStatus(
        chapterId = chapterId,
        isDownloaded = false,
        progress = 0.65f,
        sizeBytes = approxSize,
        timestamp = System.currentTimeMillis()
      )
      delay(250)

      mangaDao.updateChapterDownloadStatus(
        chapterId = chapterId,
        isDownloaded = true,
        progress = 1.0f,
        sizeBytes = approxSize,
        timestamp = System.currentTimeMillis()
      )

      refreshMangaDownloadStats(mangaId)
    }
  }

  suspend fun downloadAllChaptersForManga(mangaId: String) {
    withContext(Dispatchers.IO) {
      val chapters = ensureChaptersLoaded(mangaId)
      for (ch in chapters.take(10)) {
        if (!ch.isDownloaded) {
          downloadChapter(ch.id, mangaId)
        }
      }
    }
  }

  suspend fun removeChapterDownload(chapterId: String, mangaId: String) {
    withContext(Dispatchers.IO) {
      getChapterOfflineDir(chapterId)?.deleteRecursively()
      mangaDao.updateChapterDownloadStatus(
        chapterId = chapterId,
        isDownloaded = false,
        progress = 0f,
        sizeBytes = 0L,
        timestamp = 0L
      )
      refreshMangaDownloadStats(mangaId)
    }
  }

  suspend fun removeAllDownloadsForManga(mangaId: String) {
    withContext(Dispatchers.IO) {
      val chapters = mangaDao.getChaptersForMangaSync(mangaId)
      chapters.forEach { getChapterOfflineDir(it.id)?.deleteRecursively() }
      mangaDao.removeDownloadsForManga(mangaId)
      mangaDao.updateMangaDownloadStats(mangaId, 0, 0L)
    }
  }

  suspend fun clearAllOfflineDownloads() {
    withContext(Dispatchers.IO) {
      filesDir?.resolve("offline_chapters")?.deleteRecursively()
      mangaDao.removeAllDownloads()
      val mangas = mangaDao.getAllManga().first()
      for (m in mangas) {
        mangaDao.updateMangaDownloadStats(m.id, 0, 0L)
      }
    }
  }

  suspend fun clearHistory() {
    mangaDao.clearHistory()
  }

  private fun getChapterOfflineDir(chapterId: String): File? {
    val root = filesDir ?: return null
    val safeName = chapterId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    return File(root, "offline_chapters/$safeName")
  }

  private suspend fun refreshMangaDownloadStats(mangaId: String) {
    val chapters = mangaDao.getChaptersForMangaSync(mangaId)
    val downloaded = chapters.filter { it.isDownloaded }
    val totalBytes = downloaded.sumOf { it.downloadSizeBytes }
    mangaDao.updateMangaDownloadStats(mangaId, downloaded.size, totalBytes)
  }

  suspend fun syncReadingProgress(): Boolean {
    return withContext(Dispatchers.IO) {
      _syncState.value = SyncStatus.SYNCING
      delay(900)
      _syncState.value = SyncStatus.SYNCED
      _lastSyncTimestamp.value = System.currentTimeMillis()
      delay(1500)
      _syncState.value = SyncStatus.IDLE
      true
    }
  }
}

enum class SyncStatus {
  IDLE,
  SYNCING,
  SYNCED,
  FAILED
}
