package com.example.data.repository

import android.content.Context
import com.example.data.backup.BackupCounts
import com.example.data.backup.BackupOptions
import com.example.data.backup.BackupPayload
import com.example.data.backup.BackupPreferences
import com.example.data.backup.LibraryBackupCodec
import com.example.data.backup.RestoreMode
import com.example.data.backup.RestoreResult
import com.example.data.local.ChapterEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.MangaDao
import com.example.data.local.MangaEntity
import com.example.data.model.LeaderboardPeriod
import com.example.data.model.OnlineSource
import com.example.data.remote.AsuraChapterParser
import com.example.data.remote.CatalogFetchResult
import com.example.data.remote.ChapterPagesResult
import com.example.data.remote.ImageRequestSupport
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.OnlineMangaService
import com.example.data.remote.RefererMode
import com.example.data.remote.SourceCatalogUpdate
import com.example.data.remote.SourceParsers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

class MangaRepository(
  private val mangaDao: MangaDao,
  private val scope: CoroutineScope,
  private val filesDir: File? = null,
  appContext: Context? = null,
  private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() }
) {

  private val appContextRef: Context? = appContext?.applicationContext
  private val onlineService = OnlineMangaService(appContext)
  private val upsertMutex = Mutex()
  private val asuraCacheResetMutex = Mutex()

  @Volatile
  private var asuraCacheResetChecked = false

  private val pageCacheTimestampsMemory = java.util.concurrent.ConcurrentHashMap<String, Long>()
  private val pageCachePrefs by lazy {
    appContextRef?.getSharedPreferences("kuro_page_cache_timestamps", Context.MODE_PRIVATE)
  }

  private fun getPageCacheTimestamp(chapterId: String): Long {
    pageCacheTimestampsMemory[chapterId]?.let { return it }
    val persisted = pageCachePrefs?.getLong(chapterId, 0L) ?: 0L
    if (persisted > 0L) {
      pageCacheTimestampsMemory[chapterId] = persisted
    }
    return persisted
  }

  private fun recordPageCacheTimestamp(chapterId: String, timestampMs: Long) {
    pageCacheTimestampsMemory[chapterId] = timestampMs
    pageCachePrefs?.edit()?.putLong(chapterId, timestampMs)?.apply()
  }

  private fun clearPageCacheTimestamp(chapterId: String) {
    pageCacheTimestampsMemory.remove(chapterId)
    pageCachePrefs?.edit()?.remove(chapterId)?.apply()
  }

  suspend fun invalidateChapterPageCache(chapterId: String) = withContext(Dispatchers.IO) {
    clearPageCacheTimestamp(chapterId)
  }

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
        ensureLegacyAsuraPageCacheCleared()
      } catch (e: Exception) {
        android.util.Log.e("MangaRepository", "Error cleaning legacy local catalog: ${e.message}", e)
      }
    }
  }

  private suspend fun ensureLegacyAsuraPageCacheCleared() {
    if (asuraCacheResetChecked) return
    asuraCacheResetMutex.withLock {
      if (asuraCacheResetChecked) return
      val prefs = appContextRef?.getSharedPreferences("kuro_cache_migrations", Context.MODE_PRIVATE)
      val alreadyMigrated = prefs?.getBoolean("asura_domain_migration_v3", false) == true
      if (!alreadyMigrated) {
        runCatching { mangaDao.clearCachedPageUrlsForAsura() }
        val legacyMangas = runCatching { mangaDao.getLegacyAsuraMangasSync() }.getOrDefault(emptyList())
        for (m in legacyMangas) {
          val rawSeriesUrl = m.sourceUrl.orEmpty()
          val needsSeriesRewrite = rawSeriesUrl.isNotBlank() && (
            AsuraChapterParser.isLegacyAsuraComicUrl(rawSeriesUrl) ||
              rawSeriesUrl.contains("/series/comics/", ignoreCase = true) ||
              (AsuraChapterParser.isAsuraUrl(rawSeriesUrl) && rawSeriesUrl.contains("/series/", ignoreCase = true))
            )
          val migratedSeriesUrl = if (needsSeriesRewrite) {
            AsuraChapterParser.migrateLegacySeriesUrl(rawSeriesUrl).ifBlank { rawSeriesUrl }
          } else {
            rawSeriesUrl
          }
          val updatedAlt = if (m.altTitle.contains("AsuraComic", ignoreCase = true)) {
            m.altTitle.replace(Regex("AsuraComic", RegexOption.IGNORE_CASE), "Asura Scans")
          } else m.altTitle
          val updatedSyn = if (m.synopsis.contains("AsuraComic", ignoreCase = true) &&
            OnlineMangaService.isBoilerplateSynopsis(m.synopsis)
          ) {
            m.synopsis.replace(Regex("AsuraComic", RegexOption.IGNORE_CASE), "Asura Scans")
          } else m.synopsis
          if (migratedSeriesUrl != rawSeriesUrl || updatedAlt != m.altTitle || updatedSyn != m.synopsis) {
            runCatching {
              mangaDao.updateManga(
                m.copy(
                  sourceUrl = migratedSeriesUrl.ifBlank { m.sourceUrl },
                  altTitle = updatedAlt,
                  synopsis = updatedSyn
                )
              )
            }
          }
          val chapters = runCatching { mangaDao.getChaptersForMangaSync(m.id) }.getOrDefault(emptyList())
          for (ch in chapters) {
            if (ch.isDownloaded) continue
            val chUrl = ch.sourceUrl.orEmpty()
            if (chUrl.isNotBlank() && AsuraChapterParser.isAsuraUrl(chUrl)) {
              val fixedUrl = AsuraChapterParser.normalizeAsuraChapterUrl(chUrl, migratedSeriesUrl)
              if (fixedUrl.isNotBlank() && fixedUrl != chUrl) {
                runCatching { mangaDao.updateChapter(ch.copy(sourceUrl = fixedUrl, pageUrlsJson = null)) }
              }
            }
          }
        }
        prefs?.edit()?.putBoolean("asura_domain_migration_v3", true)?.apply()
      }
      asuraCacheResetChecked = true
    }
  }

  val allManga: Flow<List<MangaEntity>> = mangaDao.getAllManga()
  val libraryManga: Flow<List<MangaEntity>> = mangaDao.getLibraryManga()
  val downloadedManga: Flow<List<MangaEntity>> = mangaDao.getDownloadedManga()
  val allDownloadedChapters: Flow<List<ChapterEntity>> = mangaDao.getAllDownloadedChapters()
  val readingHistory: Flow<List<HistoryEntity>> = mangaDao.getReadingHistory()

  fun getMangaById(id: String): Flow<MangaEntity?> = mangaDao.getMangaById(id)

  suspend fun getMangaByIdSync(id: String): MangaEntity? = mangaDao.getMangaByIdSync(id)

  fun getChaptersForManga(mangaId: String): Flow<List<ChapterEntity>> =
    mangaDao.getChaptersForManga(mangaId)

  fun getChapterById(chapterId: String): Flow<ChapterEntity?> =
    mangaDao.getChapterById(chapterId)

  suspend fun fetchLiveCatalog(
    source: OnlineSource,
    page: Int,
    query: String,
    comicType: String,
    forceRetry: Boolean = false,
    onSourceUpdate: (suspend (SourceCatalogUpdate) -> Unit)? = null
  ): CatalogFetchResult = withContext(Dispatchers.IO) {
    val result = onlineService.fetchCatalog(
      source = source,
      page = page,
      query = query,
      comicType = comicType,
      forceRetry = forceRetry,
      onSourceUpdate = if (onSourceUpdate != null) {
        { update ->
          if (update.mangas.isNotEmpty()) {
            upsertCatalogMangas(update.mangas)
          }
          onSourceUpdate.invoke(update)
        }
      } else null
    )
    if (onSourceUpdate == null && result.mangas.isNotEmpty()) {
      upsertCatalogMangas(result.mangas)
    }
    result
  }

  suspend fun fetchSingleSourceCatalog(
    source: OnlineSource,
    page: Int = 1,
    query: String = "",
    comicType: String = "ALL",
    forceRetry: Boolean = true
  ): SourceCatalogUpdate = withContext(Dispatchers.IO) {
    val update = onlineService.fetchSingleSourceCatalog(
      source = source,
      page = page,
      query = query,
      comicType = comicType,
      allowHeadless = true,
      forceRetry = forceRetry
    )
    if (update.mangas.isNotEmpty()) {
      upsertCatalogMangas(update.mangas)
    }
    update
  }

  suspend fun saveCapturedCatalogMangas(mangas: List<MangaEntity>) = withContext(Dispatchers.IO) {
    if (mangas.isNotEmpty()) {
      upsertCatalogMangas(mangas)
    }
  }

  suspend fun fetchLeaderboard(
    period: LeaderboardPeriod,
    allowHeadless: Boolean = false
  ): List<MangaEntity> = withContext(Dispatchers.IO) {
    val list = onlineService.fetchLeaderboard(period, allowHeadless = allowHeadless)
    if (list.isNotEmpty()) {
      upsertCatalogMangas(list)
    }
    list
  }

  private suspend fun upsertCatalogMangas(incomingList: List<MangaEntity>) = upsertMutex.withLock {
    for (incoming in incomingList) {
      val existing = mangaDao.getMangaByIdSync(incoming.id)
      if (existing == null) {
        mangaDao.insertMangaIgnore(incoming)
      } else {
        val isMangaDex = incoming.sourceName.equals("MANGADEX", ignoreCase = true)
        val existingAltParts = existing.altTitle.split(Regex("[•|,;/]"))
          .let { parts ->
            if (isMangaDex) parts.filter { SourceParsers.latinLetterRatio(it) >= 0.6f } else parts
          }
        val incomingAltParts = incoming.altTitle.split(Regex("[•|,;/]"))
        val combinedAltParts = if (isMangaDex) incomingAltParts + existingAltParts else existingAltParts + incomingAltParts
        val fallbackAlt = when {
          isMangaDex && incoming.altTitle.isNotBlank() -> incoming.altTitle
          isMangaDex && SourceParsers.latinLetterRatio(existing.altTitle) < 0.6f -> ""
          incoming.altTitle.length > existing.altTitle.length -> incoming.altTitle
          else -> existing.altTitle
        }
        val mergedAlts = combinedAltParts
          .map { it.trim() }
          .filter {
            it.isNotBlank() &&
              !OnlineMangaService.isBoilerplateAltText(it) &&
              !it.equals(incoming.title.ifBlank { existing.title }, ignoreCase = true)
          }
          .distinct()
          .take(10)
          .joinToString(" • ")
          .ifBlank { fallbackAlt }

        val existingSynopsisNonLatin = isMangaDex && SourceParsers.latinLetterRatio(existing.synopsis) < 0.5f
        val bestSynopsis = when {
          existingSynopsisNonLatin && incoming.synopsis.isNotBlank() -> incoming.synopsis
          isMangaDex && !OnlineMangaService.isBoilerplateSynopsis(incoming.synopsis) -> incoming.synopsis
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
      var manga = mangaDao.getMangaByIdSync(mangaId) ?: return@withContext emptyList()
      if (manga.sourceName == "LOCAL") {
        return@withContext mangaDao.getChaptersForMangaSync(mangaId)
      }
      val isAsura = manga.sourceName.equals("ASURA", ignoreCase = true) ||
        AsuraChapterParser.isAsuraUrl(manga.sourceUrl)
      if (isAsura) {
        ensureLegacyAsuraPageCacheCleared()
        mangaDao.getMangaByIdSync(mangaId)?.let { manga = it }
      }
      val hasLegacyAsuraSeries = isAsura && !manga.sourceUrl.isNullOrBlank() && (
        AsuraChapterParser.isLegacyAsuraComicUrl(manga.sourceUrl) ||
          manga.sourceUrl!!.contains("/series/", ignoreCase = true)
        )
      if (hasLegacyAsuraSeries) {
        val migrated = AsuraChapterParser.migrateLegacySeriesUrl(manga.sourceUrl.orEmpty())
        if (migrated.isNotBlank() && migrated != manga.sourceUrl) {
          manga = manga.copy(sourceUrl = migrated)
          runCatching { mangaDao.updateManga(manga) }
        }
      }

      val existing = mangaDao.getChaptersForMangaSync(mangaId)
      // Re-fetch when only 0–1 chapters exist, forceRefresh is requested, MangaMelon cached a teaser list,
      // or cached Asura chapters have legacy/malformed URLs
      val isTruncatedMelonCache = manga.sourceName.equals("MANGAMELON", ignoreCase = true) && existing.size <= 3
      val hasMalformedAsuraUrls = isAsura &&
        existing.any { AsuraChapterParser.isMalformedAsuraChapterUrl(it.sourceUrl) }
      if (hasMalformedAsuraUrls) {
        val seriesUrl = manga.sourceUrl.orEmpty()
        existing.filter { !it.isDownloaded && AsuraChapterParser.isMalformedAsuraChapterUrl(it.sourceUrl) }.forEach { ch ->
          val fixed = ch.sourceUrl?.let { AsuraChapterParser.normalizeAsuraChapterUrl(it, seriesUrl) }
          if (!fixed.isNullOrBlank() && fixed != ch.sourceUrl) {
            runCatching { mangaDao.updateChapter(ch.copy(sourceUrl = fixed, pageUrlsJson = null)) }
          }
        }
      }
      if (!forceRefresh && existing.size > 1 && !isTruncatedMelonCache && !hasMalformedAsuraUrls && !hasLegacyAsuraSeries) {
        return@withContext existing
      }

      var fetched = onlineService.fetchChapters(manga)
      if (fetched.isEmpty() && isAsura) {
        val relocated = runCatching { onlineService.findSeriesOnSource(manga, OnlineSource.ASURA) }.getOrNull()
        val relocatedUrl = relocated?.sourceUrl?.takeIf { it.isNotBlank() && it != manga.sourceUrl }
        if (relocatedUrl != null) {
          runCatching { mangaDao.updateMangaSource(mangaId, "ASURA", relocatedUrl) }
          manga = manga.copy(sourceName = "ASURA", sourceUrl = relocatedUrl)
          fetched = onlineService.fetchChapters(manga)
        }
      }
      if (fetched.isNotEmpty()) {
        if (forceRefresh || hasMalformedAsuraUrls || hasLegacyAsuraSeries || fetched.size > existing.size) {
          val existingByNumber = existing.associateBy { it.chapterNumber }
          val downloadedNumbers = existing.filter { it.isDownloaded }.map { it.chapterNumber }.toSet()
          mangaDao.deleteNonDownloadedChaptersForManga(mangaId)
          val toInsert = fetched
            .filter { it.chapterNumber !in downloadedNumbers }
            .map { ch ->
              val prev = existingByNumber[ch.chapterNumber]
              if (prev != null) {
                ch.copy(
                  isRead = prev.isRead,
                  readProgressPage = prev.readProgressPage
                )
              } else {
                ch
              }
            }
          if (toInsert.isNotEmpty()) {
            mangaDao.insertChaptersIgnore(toInsert)
          }
        } else {
          val existingNumbers = existing.map { it.chapterNumber }.toSet()
          val toInsert = fetched.filter { it.chapterNumber !in existingNumbers }
          if (toInsert.isNotEmpty()) {
            mangaDao.insertChaptersIgnore(toInsert)
          }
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
  ): List<String> = loadChapterPagesDetailed(chapter, manga, forceRefresh).pages

  suspend fun loadChapterPagesDetailed(
    chapter: ChapterEntity,
    manga: MangaEntity? = null,
    forceRefresh: Boolean = false,
    preferDataSaver: Boolean = false,
    skipOfflineFiles: Boolean = false
  ): ChapterPagesResult = withContext(Dispatchers.IO) {
    // 1. Check downloaded offline files first (must pass real image magic-byte validation)
    val offlineDir = getChapterOfflineDir(chapter.id)
    if (!skipOfflineFiles && chapter.isDownloaded && offlineDir != null && offlineDir.exists()) {
      val allFiles = offlineDir.listFiles()?.filter { it.isFile }.orEmpty()
      val validFiles = mutableListOf<File>()
      for (file in allFiles) {
        if (ImageRequestSupport.isValidLocalImageFile(file)) {
          validFiles.add(file)
        } else if (ImageRequestSupport.isFileInsideDirectory(file, offlineDir)) {
          runCatching { file.delete() }
        }
      }
      val expectedCount = chapter.pageCount
      val looksComplete = validFiles.isNotEmpty() && (expectedCount <= 0 || validFiles.size >= expectedCount)
      if (looksComplete) {
        val localUrls = validFiles.sortedBy { it.name }.map { "file://${it.absolutePath}" }
        return@withContext ChapterPagesResult(
          pages = localUrls,
          resolvedUrl = chapter.sourceUrl,
          resolvedSource = manga?.sourceName?.let { OnlineSource.fromCode(it) },
          imageCount = localUrls.size
        )
      } else {
        // Incomplete or corrupted download — clear false offline flag and fall back to streaming
        mangaDao.updateChapterDownloadStatus(chapter.id, false, 0f, 0L, 0L)
        refreshMangaDownloadStats(chapter.mangaId)
      }
    }

    var ownerManga = manga ?: mangaDao.getMangaByIdSync(chapter.mangaId)
    val isAsura = ownerManga?.sourceName.equals("ASURA", ignoreCase = true) ||
      AsuraChapterParser.isAsuraUrl(chapter.sourceUrl)

    var effectiveChapter = chapter
    var effectiveForceRefresh = forceRefresh
    val knownCoverUrls: List<String> = if (isAsura) {
      ensureLegacyAsuraPageCacheCleared()
      // Reload rows in case one-time migration updated URLs or cleared stale pageUrlsJson
      mangaDao.getMangaByIdSync(chapter.mangaId)?.let { ownerManga = it }
      mangaDao.getChapterByIdSync(chapter.id)?.let { effectiveChapter = it }
      if (AsuraChapterParser.isMalformedAsuraChapterUrl(effectiveChapter.sourceUrl)) {
        val fixedUrl = effectiveChapter.sourceUrl?.let {
          AsuraChapterParser.normalizeAsuraChapterUrl(it, ownerManga?.sourceUrl.orEmpty())
        }
        if (!fixedUrl.isNullOrBlank() && fixedUrl != effectiveChapter.sourceUrl) {
          effectiveChapter = effectiveChapter.copy(sourceUrl = fixedUrl, pageUrlsJson = null)
          clearPageCacheTimestamp(effectiveChapter.id)
          runCatching { mangaDao.updateChapter(effectiveChapter) }
          effectiveForceRefresh = true
        }
      }
      runCatching {
        mangaDao.getAllManga().first().mapNotNull { it.coverUrl }
      }.getOrDefault(emptyList())
    } else {
      emptyList()
    }

    // 2. Check cached URLs in Room unless retry/forceRefresh, poisoned cache, or TTL expired
    var hadPoisonedCache = false
    if (!effectiveForceRefresh) {
      val cached = OnlineMangaService.parseJsonStringList(effectiveChapter.pageUrlsJson)
      if (cached.isNotEmpty()) {
        val poisoned = isAsura && AsuraChapterParser.isLikelyPoisonedPageCache(
          chapterUrl = effectiveChapter.sourceUrl,
          cachedUrls = cached,
          knownCoverUrls = knownCoverUrls
        )
        val fresh = ImageRequestSupport.isCachedPageListFresh(
          cachedAtMs = getPageCacheTimestamp(effectiveChapter.id),
          nowMs = System.currentTimeMillis(),
          pageUrls = cached
        )
        if (!poisoned && fresh) {
          return@withContext ChapterPagesResult(
            pages = cached,
            resolvedUrl = effectiveChapter.sourceUrl,
            resolvedSource = ownerManga?.sourceName?.let { OnlineSource.fromCode(it) },
            imageCount = cached.size
          )
        }
        if (poisoned) {
          hadPoisonedCache = true
        }
        effectiveForceRefresh = true
      }
    }

    // 3. Fetch live from website / MangaDex API (plus automatic cross-source mirror rescue)
    val result = onlineService.fetchChapterPagesDetailed(
      chapter = effectiveChapter,
      manga = ownerManga,
      forceRefresh = effectiveForceRefresh,
      knownCoverUrls = knownCoverUrls,
      preferDataSaver = preferDataSaver
    )
    if (result.isSuccess) {
      mangaDao.updateChapterPageUrls(
        chapterId = effectiveChapter.id,
        pageUrlsJson = OnlineMangaService.toJsonStringList(result.pages),
        pageCount = result.pages.size
      )
      recordPageCacheTimestamp(effectiveChapter.id, System.currentTimeMillis())
      val healedUrl = result.resolvedUrl
      if (isAsura && result.resolvedSource == OnlineSource.ASURA &&
        !healedUrl.isNullOrBlank() && healedUrl != effectiveChapter.sourceUrl &&
        AsuraChapterParser.isChapterPageUrl(healedUrl)
      ) {
        val fresh = mangaDao.getChapterByIdSync(effectiveChapter.id)
        if (fresh != null) {
          runCatching { mangaDao.updateChapter(fresh.copy(sourceUrl = healedUrl)) }
        }
      }
    } else if (hadPoisonedCache) {
      clearPageCacheTimestamp(effectiveChapter.id)
      mangaDao.updateChapterPageUrls(
        chapterId = effectiveChapter.id,
        pageUrlsJson = "[]",
        pageCount = 0
      )
    }
    result
  }

  /**
   * Removes a corrupt local offline page file (strictly confined to the chapter's own directory)
   * and returns refreshed online chapter pages so the reader self-heals instead of looping Retry.
   */
  suspend fun repairCorruptLocalPage(
    chapter: ChapterEntity,
    manga: MangaEntity?,
    localFileUrl: String
  ): ChapterPagesResult = withContext(Dispatchers.IO) {
    val offlineDir = getChapterOfflineDir(chapter.id)
    if (offlineDir != null && localFileUrl.startsWith("file://")) {
      val target = File(localFileUrl.removePrefix("file://"))
      if (ImageRequestSupport.isFileInsideDirectory(target, offlineDir)) {
        runCatching { target.delete() }
      }
    }
    mangaDao.updateChapterDownloadStatus(chapter.id, false, 0f, 0L, 0L)
    refreshMangaDownloadStats(chapter.mangaId)
    clearPageCacheTimestamp(chapter.id)
    loadChapterPagesDetailed(
      chapter = chapter,
      manga = manga,
      forceRefresh = true,
      skipOfflineFiles = true
    )
  }

  suspend fun saveCapturedChapterPages(
    chapterId: String,
    pageUrls: List<String>,
    resolvedUrl: String? = null
  ) = withContext(Dispatchers.IO) {
    if (pageUrls.isEmpty()) return@withContext
    mangaDao.updateChapterPageUrls(
      chapterId = chapterId,
      pageUrlsJson = OnlineMangaService.toJsonStringList(pageUrls),
      pageCount = pageUrls.size
    )
    recordPageCacheTimestamp(chapterId, System.currentTimeMillis())
    if (!resolvedUrl.isNullOrBlank()) {
      val current = mangaDao.getChapterByIdSync(chapterId)
      if (current != null && current.sourceUrl != resolvedUrl) {
        runCatching { mangaDao.updateChapter(current.copy(sourceUrl = resolvedUrl)) }
      }
    }
  }

  suspend fun prefetchChapterPages(chapter: ChapterEntity) {
    withContext(Dispatchers.IO) {
      if (OnlineMangaService.parseJsonStringList(chapter.pageUrlsJson).isEmpty()) {
        val ownerManga = mangaDao.getMangaByIdSync(chapter.mangaId)
        loadChapterPageUrls(chapter, manga = ownerManga, forceRefresh = false)
      }
    }
  }

  private suspend fun findExistingMatchingManga(
    seriesUrl: String,
    cleanTitle: String
  ): MangaEntity? {
    val all = mangaDao.getAllManga().first()
    val normSeriesUrl = seriesUrl.trim().trimEnd('/').lowercase()
    val urlMatch = all.firstOrNull {
      val u = it.sourceUrl?.trim()?.trimEnd('/')?.lowercase() ?: ""
      u.isNotBlank() && (u == normSeriesUrl || OnlineMangaService.deriveSeriesUrl(u).equals(normSeriesUrl, true))
    }
    if (urlMatch != null) return urlMatch

    val titleKey = OnlineMangaService.normalizeSearchText(cleanTitle)
    val coreKey = OnlineMangaService.normalizeCoreTitleKey(cleanTitle)
    if (titleKey.length < 4) return null

    return all.firstOrNull { candidate ->
      val keys = OnlineMangaService.extractNormalizedTitleKeys(candidate)
      titleKey in keys || (coreKey.length >= 8 && coreKey in keys)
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

    val matchedExisting = findExistingMatchingManga(seriesUrl, cleanTitle)
    val mangaId = matchedExisting?.id ?: "web-${seriesUrl.hashCode().toUInt()}"

    if (matchedExisting == null) {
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
    } else if (matchedExisting.sourceUrl.isNullOrBlank()) {
      mangaDao.updateManga(matchedExisting.copy(sourceUrl = seriesUrl))
    }

    val chNum = Regex("""chapter[-/\s_]*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
      .find(pageUrl + " " + pageTitle)
      ?.groupValues?.get(1)?.toFloatOrNull() ?: 1f

    val existingChapters = mangaDao.getChaptersForMangaSync(mangaId)
    val matchedChapter = existingChapters.firstOrNull { kotlin.math.abs(it.chapterNumber - chNum) <= 0.05f }

    val chapterId = matchedChapter?.id ?: "$mangaId-ch-${pageUrl.hashCode().toUInt()}"
    val chTitle = matchedChapter?.title ?: pageTitle.take(70).ifBlank { "Chapter ${chNum.toInt()}" }

    if (matchedChapter != null) {
      mangaDao.updateChapterPageUrls(
        chapterId = matchedChapter.id,
        pageUrlsJson = OnlineMangaService.toJsonStringList(pageImageUrls),
        pageCount = pageImageUrls.size.coerceAtLeast(1)
      )
    } else {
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
    }

    // Load full chapter list if we don't already have it so Next Chapter & Library never stay stuck on 1 chapter
    if (existingChapters.size <= 1) {
      ensureChaptersLoaded(mangaId, forceRefresh = true)
    }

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

    val matchedExisting = findExistingMatchingManga(seriesUrl, cleanTitle)
    if (matchedExisting != null) {
      val updated = matchedExisting.copy(
        isFavorite = true,
        readingStatus = if (matchedExisting.readingStatus == "NONE") "READING" else matchedExisting.readingStatus,
        coverUrl = matchedExisting.coverUrl ?: coverUrl,
        sourceUrl = matchedExisting.sourceUrl ?: seriesUrl
      )
      mangaDao.updateManga(updated)
      ensureChaptersLoaded(updated.id, forceRefresh = false)
      return@withContext updated
    }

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
    val safePage = page.coerceAtLeast(1)
    val now = System.currentTimeMillis()
    val existingChapter = mangaDao.getChapterByIdSync(chapterId)
    val resolvedCompleted = isCompleted || (existingChapter?.isRead == true)

    mangaDao.updateReadingProgress(mangaId, chapterId, chapterNum, safePage, now)
    mangaDao.updateChapterReadProgress(chapterId, resolvedCompleted, safePage)

    val existingHistory = mangaDao.getHistoryForChapterSync(mangaId, chapterId)
    if (existingHistory != null) {
      mangaDao.updateHistoryProgress(existingHistory.id, safePage, now)
    } else {
      mangaDao.insertHistory(
        HistoryEntity(
          mangaId = mangaId,
          mangaTitle = mangaTitle,
          chapterId = chapterId,
          chapterNumber = chapterNum,
          page = safePage,
          readTimestamp = now,
          genres = genres
        )
      )
    }

    val manga = mangaDao.getMangaByIdSync(mangaId)
    if (manga != null && manga.readingStatus == "NONE") {
      mangaDao.updateReadingStatus(mangaId, "READING")
    }
  }

  private data class DownloadedPageOutcome(
    val bytes: ByteArray? = null,
    val extension: String = "jpg",
    val likelyExpired: Boolean = false
  )

  private suspend fun fetchVerifiedPageBytes(imageUrl: String): DownloadedPageOutcome {
    val passes = listOf(
      RefererMode.AUTO_HOST to 0L,
      RefererMode.AUTO_HOST to 450L,
      RefererMode.NO_REFERER to 250L
    )
    var sawExpired = false
    for ((mode, delayMs) in passes) {
      if (delayMs > 0L) delay(delayMs)
      try {
        val reqBuilder = Request.Builder()
          .url(imageUrl)
          .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
        if (mode == RefererMode.NO_REFERER) {
          reqBuilder.header(ImageRequestSupport.HEADER_OMIT_REFERER, "1")
        } else {
          val referer = ImageRequestSupport.resolveRefererForImageUrl(imageUrl, mode)
          if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
          }
        }
        KuroHttpClient.okHttpClient.newCall(reqBuilder.get().build()).execute().use { resp ->
          val contentType = resp.header("Content-Type")
          if (resp.isSuccessful && !ImageRequestSupport.isLikelyHtmlOrErrorContentType(contentType)) {
            val bytes = resp.body?.bytes()
            if (bytes != null && bytes.size >= ImageRequestSupport.MIN_VALID_IMAGE_BYTES.toInt()) {
              val format = ImageRequestSupport.detectImageFormat(bytes)
              if (format != null) {
                return DownloadedPageOutcome(bytes = bytes, extension = format.extension)
              }
            }
          } else if (ImageRequestSupport.isLikelyExpiredLinkHttpCode(resp.code)) {
            sawExpired = true
          }
        }
      } catch (e: Exception) {
        android.util.Log.w("MangaRepository", "Page download attempt ($mode) failed: ${e.message}")
      }
    }
    return DownloadedPageOutcome(likelyExpired = sawExpired)
  }

  suspend fun downloadChapter(chapterId: String, mangaId: String): String? {
    return withContext(Dispatchers.IO) {
      val chapter = mangaDao.getChapterByIdSync(chapterId) ?: return@withContext "Chapter not found."
      val ownerManga = mangaDao.getMangaByIdSync(mangaId)
      val dir = getChapterOfflineDir(chapterId) ?: return@withContext "Offline storage directory unavailable."

      mangaDao.updateChapterDownloadStatus(
        chapterId = chapterId,
        isDownloaded = false,
        progress = 0.08f,
        sizeBytes = 0L,
        timestamp = System.currentTimeMillis()
      )

      // Reuse already-loaded fresh URLs first; otherwise fetch fresh from source
      var urls = loadChapterPagesDetailed(
        chapter = chapter,
        manga = ownerManga,
        forceRefresh = false,
        skipOfflineFiles = true
      ).pages.filter { it.startsWith("http") }

      if (urls.isEmpty()) {
        urls = loadChapterPagesDetailed(
          chapter = chapter,
          manga = ownerManga,
          forceRefresh = true,
          skipOfflineFiles = true
        ).pages.filter { it.startsWith("http") }
      }

      if (urls.isEmpty()) {
        mangaDao.updateChapterDownloadStatus(chapterId, false, 0f, 0L, 0L)
        return@withContext "Could not fetch page images from ${ownerManga?.sourceName ?: "source"}. Try switching server or Read Clean in Browser."
      }

      if (dir.exists()) dir.deleteRecursively()
      dir.mkdirs()

      var totalBytes = 0L
      val savedIndices = mutableSetOf<Int>()
      val expiredIndices = mutableSetOf<Int>()

      urls.forEachIndexed { idx, imageUrl ->
        val outcome = fetchVerifiedPageBytes(imageUrl)
        if (outcome.bytes != null) {
          val file = File(dir, String.format("page_%03d.%s", idx + 1, outcome.extension))
          file.writeBytes(outcome.bytes)
          totalBytes += outcome.bytes.size.toLong()
          savedIndices.add(idx)
        } else if (outcome.likelyExpired) {
          expiredIndices.add(idx)
        }
        val progress = ((idx + 1).toFloat() / urls.size).coerceIn(0.1f, 0.94f)
        mangaDao.updateChapterDownloadStatus(
          chapterId = chapterId,
          isDownloaded = false,
          progress = progress,
          sizeBytes = totalBytes,
          timestamp = System.currentTimeMillis()
        )
      }

      // If any pages looked expired/missing, refresh chapter links once and retry failed pages
      if (savedIndices.size < urls.size && (expiredIndices.isNotEmpty() || savedIndices.isNotEmpty())) {
        val refreshed = loadChapterPagesDetailed(
          chapter = chapter,
          manga = ownerManga,
          forceRefresh = true,
          preferDataSaver = ownerManga?.sourceName.equals("MANGADEX", ignoreCase = true) ||
            urls.any { ImageRequestSupport.isMangaDexAtHomeUrl(it) },
          skipOfflineFiles = true
        ).pages.filter { it.startsWith("http") }

        if (refreshed.isNotEmpty()) {
          val canMapByIndex = refreshed.size == urls.size
          if (canMapByIndex) {
            urls = refreshed
            for (idx in urls.indices) {
              if (idx in savedIndices) continue
              val outcome = fetchVerifiedPageBytes(urls[idx])
              if (outcome.bytes != null) {
                val file = File(dir, String.format("page_%03d.%s", idx + 1, outcome.extension))
                file.writeBytes(outcome.bytes)
                totalBytes += outcome.bytes.size.toLong()
                savedIndices.add(idx)
              }
            }
          }
        }
      }

      val savedCount = savedIndices.size
      if (savedCount == urls.size && totalBytes > 0L) {
        mangaDao.updateChapterPageUrls(
          chapterId = chapterId,
          pageUrlsJson = OnlineMangaService.toJsonStringList(urls),
          pageCount = savedCount
        )
        recordPageCacheTimestamp(chapterId, System.currentTimeMillis())
        mangaDao.updateChapterDownloadStatus(
          chapterId = chapterId,
          isDownloaded = true,
          progress = 1.0f,
          sizeBytes = totalBytes,
          timestamp = System.currentTimeMillis()
        )
        refreshMangaDownloadStats(mangaId)
        null
      } else if (savedCount > 0) {
        val missing = urls.size - savedCount
        // Keep online URLs fresh and avoid marking an incomplete chapter as offline-ready
        mangaDao.updateChapterPageUrls(
          chapterId = chapterId,
          pageUrlsJson = OnlineMangaService.toJsonStringList(urls),
          pageCount = urls.size
        )
        recordPageCacheTimestamp(chapterId, System.currentTimeMillis())
        dir.deleteRecursively()
        mangaDao.updateChapterDownloadStatus(chapterId, false, 0f, 0L, 0L)
        refreshMangaDownloadStats(mangaId)
        "Download incomplete: $missing of ${urls.size} pages could not be saved. Try again or switch server."
      } else {
        dir.deleteRecursively()
        mangaDao.updateChapterDownloadStatus(chapterId, false, 0f, 0L, 0L)
        refreshMangaDownloadStats(mangaId)
        "Image download was blocked by ${ownerManga?.sourceName ?: "server"} CDN. Switch server or open in Web Browser."
      }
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

  suspend fun deleteHistoryEntry(historyId: Long) {
    mangaDao.deleteHistoryById(historyId)
  }

  suspend fun removeFromLibrary(mangaId: String) {
    withContext(Dispatchers.IO) {
      mangaDao.removeMangaFromLibraryAndProgress(mangaId)
      mangaDao.deleteHistoryForManga(mangaId)
    }
  }

  suspend fun clearHistory() {
    mangaDao.clearHistory()
  }

  suspend fun switchMangaSource(
    mangaId: String,
    targetSource: OnlineSource
  ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    if (targetSource == OnlineSource.ALL) return@withContext false to "Select a specific server."
    val current = mangaDao.getMangaByIdSync(mangaId) ?: return@withContext false to "Series not found."

    val remoteSeries = onlineService.findSeriesOnSource(current, targetSource)
      ?: return@withContext false to "Could not find \"${current.title}\" on ${targetSource.displayName}."

    val oldChapters = mangaDao.getChaptersForMangaSync(mangaId)
    val readProgressByNum = oldChapters
      .filter { it.isRead || it.readProgressPage > 1 }
      .associateBy { it.chapterNumber }

    val updatedManga = current.copy(
      sourceName = targetSource.code,
      sourceUrl = remoteSeries.sourceUrl,
      coverUrl = current.coverUrl ?: remoteSeries.coverUrl
    )

    val fetched = onlineService.fetchChapters(updatedManga)
    if (fetched.isEmpty()) {
      return@withContext false to "Found on ${targetSource.displayName}, but chapters could not be loaded."
    }

    mangaDao.updateMangaSource(mangaId, targetSource.code, remoteSeries.sourceUrl)
    mangaDao.deleteNonDownloadedChaptersForManga(mangaId)

    val mergedChapters = fetched.map { ch ->
      val prev = readProgressByNum[ch.chapterNumber]
      val deterministicId = "$mangaId-${targetSource.code.lowercase()}-ch-${ch.chapterNumber}"
      ch.copy(
        id = deterministicId,
        mangaId = mangaId,
        isRead = prev?.isRead ?: false,
        readProgressPage = prev?.readProgressPage ?: 1
      )
    }

    mangaDao.insertChaptersIgnore(mergedChapters)
    val allNow = mangaDao.getChaptersForMangaSync(mangaId)
    mangaDao.updateTotalChapters(mangaId, allNow.size)

    true to "Switched to ${targetSource.displayName} (${allNow.size} chapters)"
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

  suspend fun getBackupSummaryCounts(): BackupCounts = withContext(Dispatchers.IO) {
    val mangas = mangaDao.getBackupMangasSync()
    val libraryCount = mangas.count { it.isFavorite || it.readingStatus != "NONE" }
    val validIds = mangas.map { it.id }.toHashSet()
    val chapters = mangaDao.getBackupChaptersSync().count {
      it.mangaId in validIds && (it.isRead || it.readProgressPage > 1)
    }
    val history = mangaDao.getAllHistorySync().count { it.mangaId in validIds }
    BackupCounts(
      mangaCount = libraryCount,
      chapterCount = chapters,
      historyCount = history
    )
  }

  suspend fun captureBackupPayload(
    options: BackupOptions,
    preferences: BackupPreferences?,
    appVersion: String
  ): BackupPayload = withContext(Dispatchers.IO) {
    upsertMutex.withLock {
      val includeLibrary = options.includeLibrary
      val includeProgress = options.includeProgress
      val allMangas = if (includeLibrary || includeProgress) {
        mangaDao.getBackupMangasSync()
      } else {
        emptyList()
      }
      val selectedMangas = when {
        includeLibrary && includeProgress -> allMangas
        includeLibrary -> allMangas.filter { it.isFavorite || it.readingStatus != "NONE" }
        includeProgress -> allMangas
        else -> emptyList()
      }.map { manga ->
        manga.copy(
          downloadedChaptersCount = 0,
          storageSizeBytes = 0L,
          isFavorite = if (includeLibrary) manga.isFavorite else false,
          readingStatus = if (includeLibrary) manga.readingStatus else "NONE",
          lastReadChapterId = if (includeProgress) manga.lastReadChapterId else null,
          lastReadChapterNum = if (includeProgress) manga.lastReadChapterNum else null,
          lastReadPage = if (includeProgress) manga.lastReadPage.coerceAtLeast(1) else 1,
          lastReadTimestamp = if (includeProgress) manga.lastReadTimestamp.coerceAtLeast(0L) else 0L
        )
      }
      val validIds = selectedMangas.map { it.id }.toHashSet()
      val selectedChapters = if (includeProgress) {
        mangaDao.getBackupChaptersSync()
          .filter { it.mangaId in validIds }
          .map { ch ->
            ch.copy(
              pageUrlsJson = null,
              isDownloaded = false,
              downloadProgress = 0f,
              downloadSizeBytes = 0L,
              downloadTimestamp = 0L
            )
          }
      } else {
        emptyList()
      }
      val selectedHistory = if (includeProgress) {
        LibraryBackupCodec.deduplicateHistory(
          mangaDao.getAllHistorySync().filter { it.mangaId in validIds }
        )
      } else {
        emptyList()
      }
      val includePrefs = options.includePreferences && preferences != null
      BackupPayload(
        schemaVersion = LibraryBackupCodec.BACKUP_SCHEMA_VERSION,
        appName = LibraryBackupCodec.BACKUP_APP_NAME,
        appVersion = appVersion,
        exportedAt = System.currentTimeMillis(),
        includeLibrary = includeLibrary,
        includeProgress = includeProgress,
        includePreferences = includePrefs,
        mangas = selectedMangas,
        chapters = selectedChapters,
        history = selectedHistory,
        preferences = if (includePrefs) preferences else null
      )
    }
  }

  suspend fun restoreBackupPayload(
    payload: BackupPayload,
    mode: RestoreMode
  ): RestoreResult = withContext(Dispatchers.IO) {
    upsertMutex.withLock {
      val replace = mode == RestoreMode.REPLACE
      var restoredMangas = 0
      var restoredChapters = 0
      var restoredHistory = 0

      runInTransaction {
        if (replace) {
          if (payload.includeLibrary) {
            mangaDao.resetAllLibraryFlags()
          }
          if (payload.includeProgress) {
            mangaDao.resetAllMangaProgress()
            mangaDao.resetAllChapterReadProgress()
            mangaDao.clearHistory()
          }
        }

        val knownMangaIds = HashSet<String>()
        if (payload.includeLibrary || payload.includeProgress) {
          for (incoming in payload.mangas) {
            if (!payload.includeLibrary &&
              incoming.lastReadTimestamp <= 0L &&
              incoming.lastReadChapterId.isNullOrBlank()
            ) {
              // Still insert/retain parent series if referenced by restored chapters or history
              val existing = mangaDao.getMangaByIdSync(incoming.id)
              if (existing == null) {
                mangaDao.insertMangaIgnore(
                  LibraryBackupCodec.mergeManga(null, incoming, includeLibrary = false, includeProgress = false)
                )
              }
              knownMangaIds.add(incoming.id)
              continue
            }
            val existing = mangaDao.getMangaByIdSync(incoming.id)
            val resolved = if (replace) {
              LibraryBackupCodec.replaceManga(existing, incoming, payload.includeLibrary, payload.includeProgress)
            } else {
              LibraryBackupCodec.mergeManga(existing, incoming, payload.includeLibrary, payload.includeProgress)
            }
            if (existing == null) {
              mangaDao.insertMangaIgnore(resolved)
            } else {
              mangaDao.updateManga(resolved)
            }
            knownMangaIds.add(incoming.id)
            if (payload.includeLibrary && (resolved.isFavorite || resolved.readingStatus != "NONE")) {
              restoredMangas++
            }
          }
        }

        if (payload.includeProgress) {
          for (incomingCh in payload.chapters) {
            if (incomingCh.mangaId !in knownMangaIds) {
              if (mangaDao.getMangaByIdSync(incomingCh.mangaId) == null) continue
              knownMangaIds.add(incomingCh.mangaId)
            }
            val existingCh = mangaDao.getChapterByIdSync(incomingCh.id)
            val resolvedCh = LibraryBackupCodec.mergeChapter(existingCh, incomingCh, replace = replace)
            if (existingCh == null) {
              mangaDao.insertChaptersIgnore(listOf(resolvedCh))
            } else {
              mangaDao.updateChapter(resolvedCh)
            }
            if (incomingCh.isRead || incomingCh.readProgressPage > 1) {
              restoredChapters++
            }
          }

          val dedupedHistory = LibraryBackupCodec.deduplicateHistory(payload.history)
          for (entry in dedupedHistory) {
            if (entry.mangaId !in knownMangaIds) {
              if (mangaDao.getMangaByIdSync(entry.mangaId) == null) continue
              knownMangaIds.add(entry.mangaId)
            }
            if (replace) {
              mangaDao.insertHistory(entry.copy(id = 0L))
              restoredHistory++
            } else {
              val existingHist = mangaDao.getHistoryForChapterSync(entry.mangaId, entry.chapterId)
              if (existingHist == null) {
                mangaDao.insertHistory(entry.copy(id = 0L))
                restoredHistory++
              } else if (entry.readTimestamp > existingHist.readTimestamp ||
                (entry.readTimestamp == existingHist.readTimestamp && entry.page > existingHist.page)
              ) {
                mangaDao.updateHistoryProgress(existingHist.id, entry.page, entry.readTimestamp)
                restoredHistory++
              }
            }
          }
        }
      }

      RestoreResult(
        restoredMangas = restoredMangas,
        restoredChapters = restoredChapters,
        restoredHistory = restoredHistory,
        restoredPreferences = payload.includePreferences && payload.preferences != null,
        mode = mode
      )
    }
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
