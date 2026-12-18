package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.data.backup.BackupFeedback
import com.example.data.backup.BackupOptions
import com.example.data.backup.BackupParseResult
import com.example.data.backup.BackupPayload
import com.example.data.backup.BackupPreferences
import com.example.data.backup.BackupUiState
import com.example.data.backup.LibraryBackupCodec
import com.example.data.backup.LibraryBackupStore
import com.example.data.backup.PendingBackupImport
import com.example.data.backup.RestoreMode
import com.example.data.backup.RestoreResult
import com.example.data.local.ChapterEntity
import com.example.data.local.CookieMangaDatabase
import com.example.data.local.HistoryEntity
import com.example.data.local.MangaEntity
import com.example.data.model.LeaderboardPeriod
import com.example.data.model.MangaRecommendation
import com.example.data.model.OnlineSource
import com.example.data.model.PageTransitionStyle
import com.example.data.model.ReaderBackground
import com.example.data.model.ReaderMode
import com.example.data.model.ReaderProgressHelper
import com.example.data.model.ReaderSeekRequest
import com.example.data.model.ReadingStats
import com.example.data.model.TargetLanguage
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateState
import com.example.data.remote.AsuraChapterParser
import com.example.data.remote.ChapterFetchFailure
import com.example.data.remote.ChapterPagesResult
import com.example.data.remote.ChapterVerifyRequest
import com.example.data.remote.HeadlessWebScraper
import com.example.data.remote.ImageRequestSupport
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.OnlineMangaService
import com.example.data.remote.SourceDiagnostic
import com.example.data.remote.SourceDiagnosticsFormatter
import com.example.data.remote.SourceFetchMethod
import com.example.data.remote.SourceFetchState
import com.example.data.remote.SourceParsers
import com.example.data.remote.SourceVerifyRequest
import com.example.data.repository.MangaRepository
import com.example.data.repository.SyncStatus
import com.example.recommendation.RecommendationEngine
import com.example.voice.VoiceEngineMode
import com.example.voice.VoiceReaderController
import com.example.voice.VoiceReaderSettings
import com.example.voice.VoiceReaderUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppScreen {
  BROWSE,
  WEB_BROWSER,
  RECOMMENDATIONS,
  LIBRARY,
  DOWNLOADS_HISTORY,
  MANGA_DETAILS,
  READER
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MangaViewModel(application: Application) : AndroidViewModel(application) {

  private val database = CookieMangaDatabase.getDatabase(application)
  private val repository = MangaRepository(
    mangaDao = database.mangaDao(),
    scope = viewModelScope,
    filesDir = application.filesDir,
    appContext = application.applicationContext,
    runInTransaction = { block -> database.withTransaction { block() } }
  )
  private val backupStore = LibraryBackupStore(application.applicationContext)
  private val _backupUiState = MutableStateFlow(BackupUiState())
  val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()
  private val recommendationEngine = RecommendationEngine()

  init {
    viewModelScope.launch(Dispatchers.IO) {
      val lastTs = backupStore.getLastBackupTimestamp()
      val snapTs = backupStore.getSafetySnapshotTimestamp()
      _backupUiState.update {
        it.copy(lastBackupTimestamp = lastTs, safetySnapshotTimestamp = snapTs)
      }
    }
  }

  // Navigation stack & current screen
  private val _currentScreen = MutableStateFlow(AppScreen.BROWSE)
  val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

  private val screenHistory = mutableListOf<AppScreen>()

  // Built-in Ad-Free Web Browser state
  private val _browserTargetUrl = MutableStateFlow<String?>(null)
  val browserTargetUrl: StateFlow<String?> = _browserTargetUrl.asStateFlow()

  private val _adsBlockedCount = MutableStateFlow(0)
  val adsBlockedCount: StateFlow<Int> = _adsBlockedCount.asStateFlow()

  private val _browserToastMessage = MutableStateFlow<String?>(null)
  val browserToastMessage: StateFlow<String?> = _browserToastMessage.asStateFlow()

  // Search & Filter
  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _selectedGenre = MutableStateFlow("All")
  val selectedGenre: StateFlow<String> = _selectedGenre.asStateFlow()

  private val _selectedComicType = MutableStateFlow("ALL")
  val selectedComicType: StateFlow<String> = _selectedComicType.asStateFlow()

  private val _selectedOnlineSource = MutableStateFlow(OnlineSource.ALL)
  val selectedOnlineSource: StateFlow<OnlineSource> = _selectedOnlineSource.asStateFlow()

  private val _libraryFilter = MutableStateFlow("All")
  val libraryFilter: StateFlow<String> = _libraryFilter.asStateFlow()

  // Live Online Loading State ("Load as you go")
  private val _currentCatalogPage = MutableStateFlow(1)
  private val _isLoadingCatalog = MutableStateFlow(false)
  val isLoadingCatalog: StateFlow<Boolean> = _isLoadingCatalog.asStateFlow()

  private val _isLoadingChapters = MutableStateFlow(false)
  val isLoadingChapters: StateFlow<Boolean> = _isLoadingChapters.asStateFlow()

  private val _isLoadingPages = MutableStateFlow(false)
  val isLoadingPages: StateFlow<Boolean> = _isLoadingPages.asStateFlow()

  private val _catalogStatusMessage = MutableStateFlow<String?>(null)
  val catalogStatusMessage: StateFlow<String?> = _catalogStatusMessage.asStateFlow()

  private val _sourceDiagnostics = MutableStateFlow<Map<OnlineSource, SourceDiagnostic>>(emptyMap())
  val sourceDiagnostics: StateFlow<Map<OnlineSource, SourceDiagnostic>> = _sourceDiagnostics.asStateFlow()

  private val _activeVerifyRequest = MutableStateFlow<SourceVerifyRequest?>(null)
  val activeVerifyRequest: StateFlow<SourceVerifyRequest?> = _activeVerifyRequest.asStateFlow()

  private val _showDiagnosticsSheet = MutableStateFlow(false)
  val showDiagnosticsSheet: StateFlow<Boolean> = _showDiagnosticsSheet.asStateFlow()

  private val dismissedVerifySources = mutableSetOf<OnlineSource>()

  private val _activeChapterPages = MutableStateFlow<List<String>>(emptyList())
  val activeChapterPages: StateFlow<List<String>> = _activeChapterPages.asStateFlow()

  private val _readerPageError = MutableStateFlow<String?>(null)
  val readerPageError: StateFlow<String?> = _readerPageError.asStateFlow()

  private val _readerPageDebugDetail = MutableStateFlow<String?>(null)
  val readerPageDebugDetail: StateFlow<String?> = _readerPageDebugDetail.asStateFlow()

  private val _readerFailureKind = MutableStateFlow<ChapterFetchFailure?>(null)
  val readerFailureKind: StateFlow<ChapterFetchFailure?> = _readerFailureKind.asStateFlow()

  private val _readerResolvedChapterUrl = MutableStateFlow<String?>(null)
  val readerResolvedChapterUrl: StateFlow<String?> = _readerResolvedChapterUrl.asStateFlow()

  private val _activeChapterVerifyRequest = MutableStateFlow<ChapterVerifyRequest?>(null)
  val activeChapterVerifyRequest: StateFlow<ChapterVerifyRequest?> = _activeChapterVerifyRequest.asStateFlow()

  private val _readerStatusMessage = MutableStateFlow<String?>(null)
  val readerStatusMessage: StateFlow<String?> = _readerStatusMessage.asStateFlow()

  private val _detailsStatusMessage = MutableStateFlow<String?>(null)
  val detailsStatusMessage: StateFlow<String?> = _detailsStatusMessage.asStateFlow()

  private val _isSwitchingServer = MutableStateFlow(false)
  val isSwitchingServer: StateFlow<Boolean> = _isSwitchingServer.asStateFlow()

  private val _isRefreshingChapterLinks = MutableStateFlow(false)
  val isRefreshingChapterLinks: StateFlow<Boolean> = _isRefreshingChapterLinks.asStateFlow()

  private val _pageRefreshGeneration = MutableStateFlow(0)
  val pageRefreshGeneration: StateFlow<Int> = _pageRefreshGeneration.asStateFlow()

  private var chapterLinkRefreshInFlightId: String? = null
  private val lastChapterLinkRefreshAtMs = mutableMapOf<String, Long>()
  private val chapterRefreshAttempts = mutableMapOf<String, Int>()
  private val corruptLocalRepairInFlight = mutableSetOf<String>()

  private val _liveResultIds = MutableStateFlow<Set<String>>(emptySet())
  private val _lastFetchedQuery = MutableStateFlow("")

  private val _leaderboardPeriod = MutableStateFlow(LeaderboardPeriod.WEEKLY)
  val leaderboardPeriod: StateFlow<LeaderboardPeriod> = _leaderboardPeriod.asStateFlow()

  private val _leaderboardMangas = MutableStateFlow<List<MangaEntity>>(emptyList())
  val leaderboardMangas: StateFlow<List<MangaEntity>> = _leaderboardMangas.asStateFlow()

  private val _isLoadingLeaderboard = MutableStateFlow(false)
  val isLoadingLeaderboard: StateFlow<Boolean> = _isLoadingLeaderboard.asStateFlow()

  private var catalogFetchJob: Job? = null
  private var activeCatalogRequestKey: CatalogRequestKey? = null
  private var leaderboardFetchJob: Job? = null
  private var updateCheckJob: Job? = null

  // GitHub Release App Update State
  private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
  val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

  private val _dismissedUpdateTag = MutableStateFlow<String?>(null)
  val dismissedUpdateTag: StateFlow<String?> = _dismissedUpdateTag.asStateFlow()

  // Reader Settings
  private val _readerMode = MutableStateFlow(ReaderMode.WEBTOON)
  val readerMode: StateFlow<ReaderMode> = _readerMode.asStateFlow()

  private val _readerBackground = MutableStateFlow(ReaderBackground.AMOLED_BLACK)
  val readerBackground: StateFlow<ReaderBackground> = _readerBackground.asStateFlow()

  private val _readerBrightness = MutableStateFlow(1.0f)
  val readerBrightness: StateFlow<Float> = _readerBrightness.asStateFlow()

  private val _pageTransitionStyle = MutableStateFlow(PageTransitionStyle.PAGE_CURL_3D)
  val pageTransitionStyle: StateFlow<PageTransitionStyle> = _pageTransitionStyle.asStateFlow()

  private val _targetTranslationLang = MutableStateFlow(TargetLanguage.ENGLISH)
  val targetTranslationLang: StateFlow<TargetLanguage> = _targetTranslationLang.asStateFlow()

  private val _isTranslationOverlayActive = MutableStateFlow(false)
  val isTranslationOverlayActive: StateFlow<Boolean> = _isTranslationOverlayActive.asStateFlow()

  private val _amoledModeEnabled = MutableStateFlow(true)
  val amoledModeEnabled: StateFlow<Boolean> = _amoledModeEnabled.asStateFlow()

  private val _isOfflineOnlyMode = MutableStateFlow(false)
  val isOfflineOnlyMode: StateFlow<Boolean> = _isOfflineOnlyMode.asStateFlow()

  // Selected Manga & Chapter Details
  private val _selectedMangaId = MutableStateFlow<String?>(null)
  val selectedMangaId: StateFlow<String?> = _selectedMangaId.asStateFlow()

  private val _selectedChapterId = MutableStateFlow<String?>(null)
  val selectedChapterId: StateFlow<String?> = _selectedChapterId.asStateFlow()

  private val _readerCurrentPage = MutableStateFlow(1)
  val readerCurrentPage: StateFlow<Int> = _readerCurrentPage.asStateFlow()

  private val _readerOpenToken = MutableStateFlow(0L)
  val readerOpenToken: StateFlow<Long> = _readerOpenToken.asStateFlow()

  private val _readerSeekRequest = MutableStateFlow<ReaderSeekRequest?>(null)
  val readerSeekRequest: StateFlow<ReaderSeekRequest?> = _readerSeekRequest.asStateFlow()

  private val _isResolvingReaderTarget = MutableStateFlow(false)
  val isResolvingReaderTarget: StateFlow<Boolean> = _isResolvingReaderTarget.asStateFlow()

  private val _isRestoringReaderPage = MutableStateFlow(false)
  val isRestoringReaderPage: StateFlow<Boolean> = _isRestoringReaderPage.asStateFlow()

  private var seekTokenCounter = 0L
  private var openReaderJob: Job? = null
  private var progressSaveJob: Job? = null
  private var pendingProgressSave: PendingProgressSave? = null

  private val voiceReaderController = VoiceReaderController(
    context = application.applicationContext,
    scope = viewModelScope,
    onSeekToPage = { page, fractionY ->
      seekReaderPage(page = page, scrollFractionY = fractionY, saveImmediately = false)
    },
    onRequestNextChapter = { nextChapter() }
  )
  val voiceReaderState: StateFlow<VoiceReaderUiState> = voiceReaderController.uiState

  // Data streams from repository (exclude any legacy LOCAL seed or retired COMICK rows)
  val allMangas: StateFlow<List<MangaEntity>> = repository.allManga
    .map { list -> list.filterNot { it.sourceName.equals("LOCAL", true) || it.sourceName.equals("COMICK", true) } }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val libraryMangas: StateFlow<List<MangaEntity>> = repository.libraryManga
    .map { list -> list.filterNot { it.sourceName.equals("LOCAL", true) || it.sourceName.equals("COMICK", true) } }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadedMangas: StateFlow<List<MangaEntity>> = repository.downloadedManga
    .map { list -> list.filterNot { it.sourceName.equals("LOCAL", true) || it.sourceName.equals("COMICK", true) } }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val readingHistory: StateFlow<List<HistoryEntity>> = repository.readingHistory
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val syncState: StateFlow<SyncStatus> = repository.syncState
  val lastSyncTimestamp: StateFlow<Long> = repository.lastSyncTimestamp

  val recommendations: StateFlow<List<MangaRecommendation>> = combine(
    allMangas,
    readingHistory,
    libraryMangas
  ) { all, hist, lib ->
    recommendationEngine.generateRecommendations(all, hist, lib)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val tasteProfile: StateFlow<ReadingStats> = combine(
    allMangas,
    readingHistory,
    libraryMangas
  ) { all, hist, lib ->
    recommendationEngine.calculateTasteProfile(all, hist, lib)
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5000),
    ReadingStats(
      totalChaptersRead = 0,
      readingMinutes = 0,
      streakDays = 0,
      completedMangaCount = 0,
      topGenres = emptyList(),
      formatBreakdown = listOf("Manhwa 🇰🇷" to 0, "Manga 🇯🇵" to 0, "Manhua 🇨🇳" to 0),
      lastReadTimestamp = 0L
    )
  )

  private val baseFilterInputs = combine(
    searchQuery,
    selectedGenre,
    selectedComicType,
    selectedOnlineSource,
    _liveResultIds
  ) { query, genre, type, source, liveIds ->
    FilterCriteria(query, genre, type, source, liveIds)
  }

  val filteredMangas: StateFlow<List<MangaEntity>> = combine(
    allMangas,
    baseFilterInputs,
    _lastFetchedQuery
  ) { mangas, criteria, lastFetchedQ ->
    val q = criteria.query.trim()
    val candidatePool = if (criteria.source == OnlineSource.ALL) {
      OnlineMangaService.consolidateUnifiedResults(mangas)
    } else {
      mangas
    }

    val filtered = candidatePool.filter { manga ->
      val isFromActiveLiveQuery = q.isNotEmpty() &&
        q.equals(lastFetchedQ, ignoreCase = true) &&
        manga.id in criteria.liveIds

      val matchesQuery = q.isEmpty() ||
        isFromActiveLiveQuery ||
        OnlineMangaService.matchesSearchQuery(manga, q) ||
        manga.author.contains(q, ignoreCase = true) ||
        manga.genres.contains(q, ignoreCase = true)

      // Don't let an active genre pill hide explicit search results
      val matchesGenre = q.isNotEmpty() || criteria.genre == "All" ||
        manga.genres.split(",").any { it.trim().equals(criteria.genre, ignoreCase = true) }

      val matchesType = criteria.type == "ALL" || manga.comicType.equals(criteria.type, ignoreCase = true)

      val matchesSource = when (criteria.source) {
        OnlineSource.ALL -> true
        else -> manga.sourceName.equals(criteria.source.code, ignoreCase = true)
      }

      matchesQuery && matchesGenre && matchesType && matchesSource
    }

    if (q.isNotEmpty()) {
      filtered.sortedByDescending { OnlineMangaService.scoreSearchMatch(it, q) }
    } else {
      filtered.sortedWith(
        compareByDescending<MangaEntity> { OnlineMangaService.sourcePriority(it.sourceName) }
          .thenByDescending { it.rating }
      )
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val selectedManga: StateFlow<MangaEntity?> = combine(
    allMangas,
    _selectedMangaId
  ) { list, id ->
    list.find { it.id == id }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  val chaptersForSelected: StateFlow<List<ChapterEntity>> = _selectedMangaId
    .flatMapLatest { id ->
      if (id != null) repository.getChaptersForManga(id)
      else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val currentReaderChapter: StateFlow<ChapterEntity?> = combine(
    chaptersForSelected,
    _selectedMangaId,
    _selectedChapterId,
    _isResolvingReaderTarget
  ) { chapters, mangaId, chId, resolving ->
    if (resolving || mangaId == null) {
      null
    } else {
      val owned = chapters.filter { it.mangaId == mangaId }
      if (chId != null) owned.find { it.id == chId } else owned.firstOrNull()
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  val hasNextChapter: StateFlow<Boolean> = combine(
    chaptersForSelected,
    currentReaderChapter
  ) { chapters, current ->
    if (current == null || chapters.isEmpty()) false
    else {
      val idx = chapters.indexOfFirst { it.id == current.id }
      idx != -1 && idx + 1 < chapters.size
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val hasPrevChapter: StateFlow<Boolean> = combine(
    chaptersForSelected,
    currentReaderChapter
  ) { chapters, current ->
    if (current == null || chapters.isEmpty()) false
    else {
      val idx = chapters.indexOfFirst { it.id == current.id }
      idx > 0
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  init {
    // Load live primary catalog & HTTP-only Weekly Leaderboard immediately so startup never starves WebView
    loadLiveCatalog(resetPage = true)
    loadLeaderboard(LeaderboardPeriod.WEEKLY, allowHeadless = false)
    checkForAppUpdates(manual = false)

    // Automatically search live online sources dynamically as the user types!
    viewModelScope.launch {
      _searchQuery
        .map { it.trim() }
        .debounce(400L)
        .distinctUntilChanged()
        .collectLatest { trimmed ->
          if (trimmed.length >= 2) {
            loadLiveCatalog(resetPage = true)
          } else if (trimmed.isEmpty()) {
            _liveResultIds.value = emptySet()
            _lastFetchedQuery.value = ""
          }
        }
    }

    // Automatically load chapter pages + prefetch next chapter whenever active chapter identity/open token changes
    viewModelScope.launch {
      combine(currentReaderChapter, _readerOpenToken) { chapter, token -> chapter to token }
        .distinctUntilChanged { old, new ->
          old.first?.id == new.first?.id &&
            old.first?.sourceUrl == new.first?.sourceUrl &&
            old.second == new.second
        }
        .collectLatest { (chapter, _) ->
          if (chapter == null) {
            _activeChapterPages.value = emptyList()
            clearReaderErrorState()
            _readerResolvedChapterUrl.value = null
            _isLoadingPages.value = false
            return@collectLatest
          }
          val hasExternalOrLocalPages = !chapter.sourceUrl.isNullOrBlank() ||
            !chapter.pageUrlsJson.isNullOrBlank() ||
            chapter.isDownloaded
          if (hasExternalOrLocalPages) {
            val ownerManga = selectedManga.value ?: repository.getMangaByIdSync(chapter.mangaId)
            val expectedSource = ownerManga?.sourceName?.let { OnlineSource.fromCode(it) }
            val sourceLabel = expectedSource?.takeIf { it != OnlineSource.ALL }?.displayName
              ?: ownerManga?.sourceName ?: "web"
            _isLoadingPages.value = true
            clearReaderErrorState()
            val result = repository.loadChapterPagesDetailed(
              chapter = chapter,
              manga = ownerManga,
              forceRefresh = false
            )
            applyChapterPagesResult(result, sourceLabel, expectedSource)
            _isLoadingPages.value = false

            // Prefetch next chapter pages silently so "Next Page / Next Chapter" is instant
            val chapters = chaptersForSelected.value
            val idx = chapters.indexOfFirst { it.id == chapter.id }
            if (idx != -1 && idx + 1 < chapters.size) {
              launch { repository.prefetchChapterPages(chapters[idx + 1]) }
            }
          } else {
            _activeChapterPages.value = emptyList()
            clearReaderErrorState()
            _readerResolvedChapterUrl.value = null
            _isLoadingPages.value = false
          }
        }
    }

    // Keep Voice Reader synced with the active manga, chapter, pages, and reading direction
    viewModelScope.launch {
      combine(
        selectedManga,
        currentReaderChapter,
        activeChapterPages,
        readerMode
      ) { manga, chapter, pages, mode ->
        VoiceContextSnapshot(manga, chapter, pages, mode)
      }.collect { snap ->
        val total = if (snap.pages.isNotEmpty()) {
          snap.pages.size
        } else {
          snap.chapter?.pageCount?.coerceAtLeast(1) ?: 1
        }
        voiceReaderController.updateChapterContext(
          manga = snap.manga,
          chapter = snap.chapter,
          pageUrls = snap.pages,
          totalPages = total,
          readerMode = snap.mode
        )
      }
    }
  }

  // Live Catalog Loading ("Load As You Go") with progressive per-source streaming
  fun loadLiveCatalog(resetPage: Boolean = true, forceRetry: Boolean = false) {
    val source = _selectedOnlineSource.value
    if (!resetPage && _isLoadingCatalog.value) return

    val targetPage = if (resetPage) 1 else _currentCatalogPage.value + 1
    val querySnapshot = _searchQuery.value.trim()
    val comicTypeSnapshot = _selectedComicType.value
    val requestKey = CatalogRequestKey(source, querySnapshot.lowercase(), comicTypeSnapshot, targetPage)

    if (!forceRetry && catalogFetchJob?.isActive == true && activeCatalogRequestKey == requestKey) {
      return
    }

    if (resetPage) {
      catalogFetchJob?.cancel()
    }
    if (forceRetry) {
      HeadlessWebScraper.clearAllCooldowns()
      if (source == OnlineSource.ALL) dismissedVerifySources.clear() else dismissedVerifySources.remove(source)
    }

    val targetSources = if (source == OnlineSource.ALL) {
      SourceDiagnosticsFormatter.concreteSources
    } else {
      listOf(source)
    }

    activeCatalogRequestKey = requestKey
    _sourceDiagnostics.update { current ->
      val mutable = current.toMutableMap()
      val now = System.currentTimeMillis()
      for (src in targetSources) {
        mutable[src] = (mutable[src] ?: SourceDiagnostic(src)).copy(
          state = SourceFetchState.LOADING,
          summary = if (querySnapshot.isNotBlank()) "Searching \"$querySnapshot\"..." else "Fetching catalog...",
          updatedAtMs = now
        )
      }
      mutable
    }
    if (resetPage) {
      _liveResultIds.value = emptySet()
      _lastFetchedQuery.value = querySnapshot
    }
    _isLoadingCatalog.value = true
    _catalogStatusMessage.value = buildLiveStatusSummary(
      targetSources = targetSources,
      query = querySnapshot,
      isFinished = false,
      totalLoaded = 0
    )

    catalogFetchJob = viewModelScope.launch {
      val thisJob = coroutineContext[Job]
      try {
        val result = repository.fetchLiveCatalog(
          source = source,
          page = targetPage,
          query = querySnapshot,
          comicType = comicTypeSnapshot,
          forceRetry = forceRetry,
          onSourceUpdate = { update ->
            _sourceDiagnostics.update { it + (update.source to update.diagnostic) }
            if (update.mangas.isNotEmpty()) {
              val incomingIds = update.mangas.map { it.id }.toSet()
              _liveResultIds.update { it + incomingIds }
              _currentCatalogPage.value = targetPage
              _lastFetchedQuery.value = querySnapshot
              if (querySnapshot.isBlank() &&
                (update.source == OnlineSource.ASURA || update.source == OnlineSource.MANGAMELON)
              ) {
                maybeRefreshLeaderboardFromCatalog(update.mangas)
              }
            }
            _catalogStatusMessage.value = buildLiveStatusSummary(
              targetSources = targetSources,
              query = querySnapshot,
              isFinished = false,
              totalLoaded = _liveResultIds.value.size
            )
            if (source != OnlineSource.ALL &&
              update.source == source &&
              update.diagnostic.state == SourceFetchState.NEEDS_VERIFICATION &&
              source !in dismissedVerifySources &&
              _activeVerifyRequest.value == null
            ) {
              _activeVerifyRequest.value = SourceVerifyRequest(
                source = source,
                url = SourceParsers.verifyUrlFor(source, querySnapshot),
                query = querySnapshot,
                comicType = comicTypeSnapshot,
                reason = update.diagnostic.summary.ifBlank { "Complete security check or wait for titles to load" }
              )
            }
          }
        )
        if (result.diagnostics.isNotEmpty()) {
          _sourceDiagnostics.update { it + result.diagnostics }
        }
        if (result.mangas.isNotEmpty()) {
          _currentCatalogPage.value = targetPage
          val resultIds = result.mangas.map { it.id }.toSet()
          _liveResultIds.update { it + resultIds }
          _lastFetchedQuery.value = querySnapshot
        }
        _catalogStatusMessage.value = buildLiveStatusSummary(
          targetSources = targetSources,
          query = querySnapshot,
          isFinished = true,
          totalLoaded = maxOf(result.mangas.size, _liveResultIds.value.size)
        ) ?: result.errorMessage
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        val msg = e.message?.take(120) ?: "Network error"
        _catalogStatusMessage.value = "Failed loading ${source.displayName}: $msg"
      } finally {
        if (catalogFetchJob === thisJob) {
          _isLoadingCatalog.value = false
          activeCatalogRequestKey = null
        }
      }
    }
  }

  private fun buildLiveStatusSummary(
    targetSources: List<OnlineSource>,
    query: String,
    isFinished: Boolean,
    totalLoaded: Int
  ): String? {
    val map = _sourceDiagnostics.value
    if (targetSources.size == 1) {
      val src = targetSources.first()
      val d = map[src]
      return when {
        !isFinished -> if (query.isNotBlank()) "Searching ${src.displayName}..." else "Loading ${src.displayName}..."
        d == null -> null
        else -> "${src.displayName}: ${d.summary}"
      }
    }

    val entries = targetSources.map { it to (map[it] ?: SourceDiagnostic(it)) }
    val pending = entries.filter { it.second.state == SourceFetchState.LOADING }.map { it.first.displayName }
    if (!isFinished && pending.isNotEmpty()) {
      val doneCount = targetSources.size - pending.size
      val waiting = pending.take(2).joinToString(", ") + if (pending.size > 2) " +${pending.size - 2}" else ""
      return "$doneCount/${targetSources.size} checked • Loading $waiting..."
    }

    val succeeded = entries.filter { it.second.state == SourceFetchState.SUCCESS }
    val verifyNeeded = entries.count { it.second.state == SourceFetchState.NEEDS_VERIFICATION }
    val errors = entries.count { it.second.state == SourceFetchState.ERROR }
    val count = maxOf(totalLoaded, succeeded.sumOf { it.second.itemCount })
    val base = if (succeeded.isNotEmpty()) {
      val names = succeeded.joinToString(", ") { it.first.displayName }
      if (query.isNotBlank()) "Found $count for \"$query\" ($names)" else "Loaded $count ($names)"
    } else {
      if (query.isNotBlank()) "No matches for \"$query\"" else "No live comics loaded"
    }
    val issues = buildList {
      if (verifyNeeded > 0) add(if (verifyNeeded == 1) "1 needs verify" else "$verifyNeeded need verify")
      if (errors > 0) add("$errors failed")
    }
    return if (issues.isEmpty()) base else "$base • ${issues.joinToString(", ")}"
  }

  private fun maybeRefreshLeaderboardFromCatalog(incoming: List<MangaEntity>) {
    if (incoming.isEmpty()) return
    val current = _leaderboardMangas.value
    val hasPrimary = current.any {
      it.sourceName.equals("ASURA", true) || it.sourceName.equals("MANGAMELON", true)
    }
    if (current.size < 6 || !hasPrimary) {
      val combined = (current + incoming)
        .distinctBy { it.id }
        .sortedWith(
          compareByDescending<MangaEntity> { OnlineMangaService.sourcePriority(it.sourceName) }
            .thenByDescending { it.rating }
        )
        .take(10)
      if (combined.isNotEmpty()) {
        _leaderboardMangas.value = combined
      }
    }
  }

  fun openDiagnosticsSheet() {
    _showDiagnosticsSheet.value = true
  }

  fun dismissDiagnosticsSheet() {
    _showDiagnosticsSheet.value = false
  }

  fun getDiagnosticsLog(): String {
    return SourceDiagnosticsFormatter.formatReport(_sourceDiagnostics.value)
  }

  fun openVerifyPopup(
    source: OnlineSource,
    url: String? = null,
    reason: String? = null
  ) {
    if (source == OnlineSource.ALL) return
    dismissedVerifySources.remove(source)
    val querySnapshot = _searchQuery.value.trim()
    val diag = _sourceDiagnostics.value[source]
    _showDiagnosticsSheet.value = false
    _activeVerifyRequest.value = SourceVerifyRequest(
      source = source,
      url = url?.takeIf { it.isNotBlank() } ?: SourceParsers.verifyUrlFor(source, querySnapshot),
      query = querySnapshot,
      comicType = _selectedComicType.value,
      reason = reason?.takeIf { it.isNotBlank() }
        ?: diag?.summary?.takeIf { it.isNotBlank() }
        ?: "Complete any security check or wait for titles to load"
    )
  }

  fun dismissVerifyPopup() {
    KuroHttpClient.flushCookies()
    val req = _activeVerifyRequest.value
    if (req != null) {
      dismissedVerifySources.add(req.source)
      _catalogStatusMessage.value = "Closed ${req.source.displayName} verify popup. Tap Verify anytime to retry."
    }
    _activeVerifyRequest.value = null
  }

  fun onVerifyPopupCaptured(
    source: OnlineSource,
    mangas: List<MangaEntity>,
    finalUrl: String?
  ) {
    KuroHttpClient.flushCookies()
    HeadlessWebScraper.clearAllCooldowns()
    dismissedVerifySources.remove(source)
    _activeVerifyRequest.value = null
    if (mangas.isEmpty()) return

    val querySnapshot = _searchQuery.value.trim()
    val matched = if (querySnapshot.isNotBlank()) {
      SourceParsers.filterSearchCandidates(mangas, listOf(querySnapshot))
    } else {
      mangas
    }
    viewModelScope.launch {
      repository.saveCapturedCatalogMangas(mangas)
      if (querySnapshot.isNotBlank() && matched.isEmpty()) {
        dismissedVerifySources.add(source)
        _catalogStatusMessage.value = "Verified ${source.displayName} • retrying \"$querySnapshot\"..."
        retrySingleSource(source)
        return@launch
      }
      _liveResultIds.update { it + matched.map { m -> m.id }.toSet() }
      _lastFetchedQuery.value = querySnapshot
      _sourceDiagnostics.update { current ->
        current + (
          source to SourceDiagnostic(
            source = source,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.VERIFY_POPUP,
            itemCount = matched.size,
            httpStatus = 200,
            finalUrl = finalUrl,
            summary = "Captured ${matched.size} titles via verify popup",
            updatedAtMs = System.currentTimeMillis()
          )
          )
      }
      _catalogStatusMessage.value = "Verified ${source.displayName} • ${matched.size} titles loaded"
      if (querySnapshot.isBlank() &&
        (source == OnlineSource.ASURA || source == OnlineSource.MANGAMELON)
      ) {
        maybeRefreshLeaderboardFromCatalog(mangas)
      }
    }
  }

  fun onVerifyPopupRetry(source: OnlineSource) {
    KuroHttpClient.flushCookies()
    HeadlessWebScraper.clearAllCooldowns()
    dismissedVerifySources.remove(source)
    _activeVerifyRequest.value = null
    retrySingleSource(source)
  }

  fun retrySingleSource(source: OnlineSource) {
    if (source == OnlineSource.ALL) {
      loadLiveCatalog(resetPage = true, forceRetry = true)
      return
    }
    if (_selectedOnlineSource.value == source) {
      loadLiveCatalog(resetPage = true, forceRetry = true)
      return
    }
    HeadlessWebScraper.clearAllCooldowns()
    dismissedVerifySources.remove(source)
    val querySnapshot = _searchQuery.value.trim()
    val comicTypeSnapshot = _selectedComicType.value
    _sourceDiagnostics.update { current ->
      current + (
        source to (current[source] ?: SourceDiagnostic(source)).copy(
          state = SourceFetchState.LOADING,
          summary = if (querySnapshot.isNotBlank()) "Searching \"$querySnapshot\"..." else "Retrying catalog...",
          updatedAtMs = System.currentTimeMillis()
        )
        )
    }
    viewModelScope.launch {
      val update = runCatching {
        repository.fetchSingleSourceCatalog(
          source = source,
          page = 1,
          query = querySnapshot,
          comicType = comicTypeSnapshot,
          forceRetry = true
        )
      }.getOrElse { e ->
        com.example.data.remote.SourceCatalogUpdate(
          source = source,
          mangas = emptyList(),
          diagnostic = SourceDiagnostic(
            source = source,
            state = SourceFetchState.ERROR,
            summary = e.message?.take(100) ?: "Retry failed"
          )
        )
      }
      _sourceDiagnostics.update { it + (source to update.diagnostic) }
      if (update.mangas.isNotEmpty()) {
        _liveResultIds.update { it + update.mangas.map { m -> m.id }.toSet() }
        if (querySnapshot.isBlank() &&
          (source == OnlineSource.ASURA || source == OnlineSource.MANGAMELON)
        ) {
          maybeRefreshLeaderboardFromCatalog(update.mangas)
        }
      }
      val targets = if (_selectedOnlineSource.value == OnlineSource.ALL) {
        SourceDiagnosticsFormatter.concreteSources
      } else {
        listOf(_selectedOnlineSource.value)
      }
      _catalogStatusMessage.value = buildLiveStatusSummary(
        targetSources = targets,
        query = querySnapshot,
        isFinished = true,
        totalLoaded = _liveResultIds.value.size
      )
    }
  }

  fun loadMoreLiveCatalog() {
    loadLiveCatalog(resetPage = false)
  }

  fun selectLeaderboardPeriod(period: LeaderboardPeriod) {
    _leaderboardPeriod.value = period
    loadLeaderboard(period, allowHeadless = true)
  }

  fun refreshLeaderboard() {
    loadLeaderboard(_leaderboardPeriod.value, allowHeadless = true)
  }

  private fun loadLeaderboard(period: LeaderboardPeriod, allowHeadless: Boolean = false) {
    leaderboardFetchJob?.cancel()
    leaderboardFetchJob = viewModelScope.launch {
      _isLoadingLeaderboard.value = true
      val live = runCatching { repository.fetchLeaderboard(period, allowHeadless = allowHeadless) }.getOrDefault(emptyList())
      if (live.isNotEmpty()) {
        _leaderboardMangas.value = live
      } else if (_leaderboardMangas.value.isEmpty()) {
        _leaderboardMangas.value = allMangas.value
          .sortedWith(
            compareByDescending<MangaEntity> { OnlineMangaService.sourcePriority(it.sourceName) }
              .thenByDescending { it.rating }
          )
          .take(10)
      }
      _isLoadingLeaderboard.value = false
    }
  }

  fun selectOnlineSource(source: OnlineSource) {
    _selectedOnlineSource.value = source
    loadLiveCatalog(resetPage = true, forceRetry = false)
  }

  // Navigation Actions
  fun navigateTo(screen: AppScreen) {
    if (_currentScreen.value != screen) {
      if (_currentScreen.value == AppScreen.READER) {
        onReaderExit()
      }
      screenHistory.add(_currentScreen.value)
      _currentScreen.value = screen
    }
  }

  fun navigateBack(): Boolean {
    if (_currentScreen.value == AppScreen.READER) {
      onReaderExit()
    }
    if (screenHistory.isNotEmpty()) {
      _currentScreen.value = screenHistory.removeAt(screenHistory.lastIndex)
      return true
    }
    if (_currentScreen.value != AppScreen.BROWSE) {
      _currentScreen.value = AppScreen.BROWSE
      return true
    }
    return false
  }

  fun openBrowser(url: String? = null) {
    _browserTargetUrl.value = url
    navigateTo(AppScreen.WEB_BROWSER)
  }

  fun setBrowserTargetUrl(url: String?) {
    _browserTargetUrl.value = url
  }

  fun incrementAdsBlocked() {
    _adsBlockedCount.value += 1
  }

  fun clearBrowserToast() {
    _browserToastMessage.value = null
  }

  fun clearReaderStatusMessage() {
    _readerStatusMessage.value = null
  }

  fun clearDetailsStatusMessage() {
    _detailsStatusMessage.value = null
  }

  fun openExtractedWebChapter(title: String, pageUrl: String, pageUrls: List<String>) {
    if (pageUrls.isEmpty()) {
      _browserToastMessage.value = "No comic panels found on this page yet. Scroll down to let images load first!"
      return
    }
    viewModelScope.launch {
      flushPendingProgressSave()
      voiceReaderController.stop()
      val (mangaId, chapterId) = repository.saveExtractedWebChapter(title, pageUrl, pageUrls)
      _isResolvingReaderTarget.value = false
      _isRestoringReaderPage.value = true
      _readerSeekRequest.value = null
      _selectedMangaId.value = mangaId
      _selectedChapterId.value = chapterId
      _readerCurrentPage.value = 1
      _activeChapterPages.value = pageUrls
      clearReaderErrorState()
      _readerResolvedChapterUrl.value = pageUrl
      _readerOpenToken.update { it + 1 }
      navigateTo(AppScreen.READER)
    }
  }

  fun bookmarkWebPage(title: String, pageUrl: String, coverUrl: String?) {
    viewModelScope.launch {
      repository.bookmarkWebPageAsSeries(title, pageUrl, coverUrl)
      _browserToastMessage.value = "Saved \"$title\" to your Library!"
    }
  }

  fun openMangaDetails(mangaId: String) {
    _selectedMangaId.value = mangaId
    _detailsStatusMessage.value = null
    navigateTo(AppScreen.MANGA_DETAILS)
    viewModelScope.launch {
      _isLoadingChapters.value = true
      repository.ensureChaptersLoaded(mangaId)
      _isLoadingChapters.value = false
    }
  }

  fun refreshChaptersForSelected() {
    val mangaId = _selectedMangaId.value ?: return
    viewModelScope.launch {
      _isLoadingChapters.value = true
      repository.ensureChaptersLoaded(mangaId, forceRefresh = true)
      _isLoadingChapters.value = false
    }
  }

  private fun clearReaderErrorState() {
    _readerPageError.value = null
    _readerPageDebugDetail.value = null
    _readerFailureKind.value = null
    _activeChapterVerifyRequest.value = null
  }

  private fun applyChapterPagesResult(
    result: ChapterPagesResult,
    fallbackSourceLabel: String,
    expectedSource: OnlineSource?
  ) {
    _activeChapterPages.value = result.pages
    if (!result.resolvedUrl.isNullOrBlank()) {
      _readerResolvedChapterUrl.value = result.resolvedUrl
    }
    if (result.isSuccess) {
      clearReaderErrorState()
      val rescued = result.resolvedSource
      if (rescued != null && rescued != OnlineSource.ALL && expectedSource != null && rescued != expectedSource) {
        _readerStatusMessage.value = "Loaded from ${rescued.displayName}"
      }
    } else {
      _readerFailureKind.value = result.failureKind
      _readerPageError.value = result.userMessage
        ?: "Could not load pages from $fallbackSourceLabel. Tap Retry Fetch or open Verify & Capture Chapter."
      _readerPageDebugDetail.value = result.debugDetail
    }
  }

  fun openChapterVerifyPopup() {
    val chapter = currentReaderChapter.value ?: return
    val manga = selectedManga.value
    val rawUrl = _readerResolvedChapterUrl.value?.takeIf { it.isNotBlank() } ?: chapter.sourceUrl ?: return
    val isAsura = manga?.sourceName.equals("ASURA", ignoreCase = true) || AsuraChapterParser.isAsuraUrl(rawUrl)
    val targetUrl = if (isAsura) {
      AsuraChapterParser.normalizeAsuraChapterUrl(rawUrl, manga?.sourceUrl.orEmpty()).ifBlank { rawUrl }
    } else {
      rawUrl
    }
    if (!targetUrl.startsWith("http://", ignoreCase = true) && !targetUrl.startsWith("https://", ignoreCase = true)) {
      _readerStatusMessage.value = "This chapter cannot be opened in the browser capture popup."
      return
    }
    val source = when {
      isAsura -> OnlineSource.ASURA
      manga != null -> OnlineSource.fromCode(manga.sourceName)
      else -> OnlineSource.ALL
    }
    val reason = _readerFailureKind.value?.headline ?: "Verify or capture chapter pages"
    viewModelScope.launch {
      val covers = withContext(Dispatchers.IO) {
        if (isAsura) {
          runCatching { repository.allManga.first().mapNotNull { it.coverUrl } }.getOrDefault(emptyList())
        } else {
          listOfNotNull(manga?.coverUrl)
        }
      }
      _activeChapterVerifyRequest.value = ChapterVerifyRequest(
        chapterId = chapter.id,
        mangaId = chapter.mangaId,
        chapterTitle = chapter.title,
        chapterNumber = chapter.chapterNumber,
        source = source,
        url = targetUrl,
        seriesUrl = manga?.sourceUrl.orEmpty(),
        knownCoverUrls = covers,
        reason = reason
      )
    }
  }

  fun dismissChapterVerifyPopup() {
    _activeChapterVerifyRequest.value = null
  }

  fun onChapterVerifyCaptured(request: ChapterVerifyRequest, rawPages: List<String>, finalUrl: String?) {
    _activeChapterVerifyRequest.value = null
    KuroHttpClient.flushCookies()
    HeadlessWebScraper.clearAllCooldowns()
    val isAsura = request.source == OnlineSource.ASURA || AsuraChapterParser.isAsuraUrl(finalUrl ?: request.url)
    val filtered = if (isAsura) {
      AsuraChapterParser.filterExtractedPages(rawPages, request.knownCoverUrls)
    } else {
      rawPages.distinct()
    }
    if (filtered.isEmpty()) {
      _readerStatusMessage.value = "No comic panel pages were captured. Try scrolling the chapter and capturing again."
      return
    }
    val resolvedUrl = finalUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
    viewModelScope.launch {
      repository.saveCapturedChapterPages(request.chapterId, filtered, resolvedUrl)
      if (_selectedChapterId.value == request.chapterId || currentReaderChapter.value?.id == request.chapterId) {
        _activeChapterPages.value = filtered
        if (resolvedUrl != null) _readerResolvedChapterUrl.value = resolvedUrl
        clearReaderErrorState()
        _isLoadingPages.value = false
        _readerStatusMessage.value = "Captured ${filtered.size} pages"
      }
    }
  }

  fun onChapterVerifyRetry() {
    KuroHttpClient.flushCookies()
    HeadlessWebScraper.clearAllCooldowns()
    _activeChapterVerifyRequest.value = null
    retryLoadActiveChapterPages()
  }

  fun retryLoadActiveChapterPages() {
    val mangaId = _selectedMangaId.value
    viewModelScope.launch {
      _isLoadingPages.value = true
      clearReaderErrorState()
      HeadlessWebScraper.clearAllCooldowns()

      val ownerManga = selectedManga.value
      var chapter = currentReaderChapter.value
      if (chapter == null && mangaId != null) {
        val refreshed = repository.ensureChaptersLoaded(mangaId, forceRefresh = true)
        chapter = refreshed.find { it.id == _selectedChapterId.value } ?: refreshed.firstOrNull()
        if (chapter != null) {
          _selectedChapterId.value = chapter.id
        }
      }

      if (chapter == null) {
        _isLoadingPages.value = false
        _readerFailureKind.value = ChapterFetchFailure.NOT_FOUND_OR_REDIRECT
        _readerPageError.value = "Could not load the chapter metadata from the source yet. Please go back and refresh chapters."
        return@launch
      }

      val expectedSource = ownerManga?.sourceName?.let { OnlineSource.fromCode(it) }
      val sourceLabel = expectedSource?.takeIf { it != OnlineSource.ALL }?.displayName
        ?: ownerManga?.sourceName ?: "web"
      val result = repository.loadChapterPagesDetailed(
        chapter = chapter,
        manga = ownerManga,
        forceRefresh = true
      )
      applyChapterPagesResult(result, sourceLabel, expectedSource)
      _isLoadingPages.value = false
    }
  }

  /**
   * Coordinated chapter-link refresh used when individual pages fail after auto-retries.
   * Throttles automatic requests per chapter so many failing pages trigger only one source refresh.
   */
  fun refreshChapterLinksIfNeeded(
    triggerUrl: String? = null,
    manual: Boolean = false
  ) {
    val chapter = currentReaderChapter.value ?: return
    val ownerManga = selectedManga.value
    val chapterId = chapter.id
    val now = System.currentTimeMillis()
    val lastRefresh = lastChapterLinkRefreshAtMs[chapterId] ?: 0L
    val cooldownMs = 15_000L

    if (chapterLinkRefreshInFlightId == chapterId) return
    if (!manual && (now - lastRefresh) < cooldownMs) return

    chapterLinkRefreshInFlightId = chapterId
    lastChapterLinkRefreshAtMs[chapterId] = now
    val priorAttempts = chapterRefreshAttempts[chapterId] ?: 0
    chapterRefreshAttempts[chapterId] = priorAttempts + 1

    val isMangaDex = ownerManga?.sourceName.equals("MANGADEX", ignoreCase = true) ||
      chapter.sourceUrl?.startsWith("mangadex://") == true ||
      ImageRequestSupport.isMangaDexAtHomeUrl(triggerUrl)
    val preferDataSaver = isMangaDex && (priorAttempts >= 1 || !manual)

    viewModelScope.launch {
      _isRefreshingChapterLinks.value = true
      if (manual) {
        HeadlessWebScraper.clearAllCooldowns()
      }
      try {
        repository.invalidateChapterPageCache(chapterId)
        val result = repository.loadChapterPagesDetailed(
          chapter = chapter,
          manga = ownerManga,
          forceRefresh = true,
          preferDataSaver = preferDataSaver,
          skipOfflineFiles = true
        )
        if (result.isSuccess && _selectedChapterId.value == chapterId) {
          _activeChapterPages.value = result.pages
          if (!result.resolvedUrl.isNullOrBlank()) {
            _readerResolvedChapterUrl.value = result.resolvedUrl
          }
          clearReaderErrorState()
          _pageRefreshGeneration.update { it + 1 }
          _readerStatusMessage.value = if (preferDataSaver && isMangaDex) {
            "Refreshed chapter links (data-saver)"
          } else {
            "Refreshed chapter links"
          }
        } else if (manual && _selectedChapterId.value == chapterId) {
          _readerStatusMessage.value = result.userMessage ?: "Could not refresh chapter links right now."
        }
      } finally {
        if (chapterLinkRefreshInFlightId == chapterId) {
          chapterLinkRefreshInFlightId = null
        }
        _isRefreshingChapterLinks.value = false
      }
    }
  }

  /**
   * Self-heals a corrupt offline page file by deleting only that file inside the chapter's
   * offline folder and switching back to freshly fetched online streaming URLs.
   */
  fun handleCorruptLocalPage(localFileUrl: String) {
    val chapter = currentReaderChapter.value ?: return
    val ownerManga = selectedManga.value
    val repairKey = "${chapter.id}:$localFileUrl"
    if (!corruptLocalRepairInFlight.add(repairKey)) return

    viewModelScope.launch {
      _isRefreshingChapterLinks.value = true
      try {
        val result = repository.repairCorruptLocalPage(
          chapter = chapter,
          manga = ownerManga,
          localFileUrl = localFileUrl
        )
        if (result.isSuccess && _selectedChapterId.value == chapter.id) {
          _activeChapterPages.value = result.pages
          clearReaderErrorState()
          _pageRefreshGeneration.update { it + 1 }
          _readerStatusMessage.value = "Repaired offline page — streaming online"
        } else if (_selectedChapterId.value == chapter.id) {
          _readerStatusMessage.value = "Saved page was unreadable. Tap Refresh links to stream online."
        }
      } finally {
        corruptLocalRepairInFlight.remove(repairKey)
        _isRefreshingChapterLinks.value = false
      }
    }
  }

  fun openReader(mangaId: String, chapterId: String? = null, initialPage: Int? = null) {
    flushPendingProgressSave()
    voiceReaderController.stop()
    openReaderJob?.cancel()

    _isResolvingReaderTarget.value = true
    _isRestoringReaderPage.value = true
    _isLoadingChapters.value = true
    _isLoadingPages.value = true
    _activeChapterPages.value = emptyList()
    clearReaderErrorState()
    _readerResolvedChapterUrl.value = null
    _readerStatusMessage.value = null
    _readerSeekRequest.value = null
    _selectedMangaId.value = mangaId
    _selectedChapterId.value = chapterId
    navigateTo(AppScreen.READER)

    openReaderJob = viewModelScope.launch {
      val manga = repository.getMangaByIdSync(mangaId)
      val chapters = repository.ensureChaptersLoaded(mangaId)

      val targetChapter = chapters.find { it.id == chapterId }
        ?: chapters.find { it.id == manga?.lastReadChapterId }
        ?: chapters.find { !it.isRead }
        ?: chapters.firstOrNull()

      val resolvedPage = if (targetChapter != null) {
        ReaderProgressHelper.resolveResumePage(
          requestedPage = initialPage,
          targetChapterId = targetChapter.id,
          targetChapterReadProgress = targetChapter.readProgressPage,
          targetChapterIsRead = targetChapter.isRead,
          targetChapterPageCount = targetChapter.pageCount,
          mangaLastReadChapterId = manga?.lastReadChapterId,
          mangaLastReadPage = manga?.lastReadPage ?: 1
        )
      } else {
        (initialPage ?: 1).coerceAtLeast(1)
      }

      _readerCurrentPage.value = resolvedPage
      _selectedChapterId.value = targetChapter?.id
      _readerOpenToken.update { it + 1 }
      _isLoadingChapters.value = false
      if (targetChapter == null) {
        _isLoadingPages.value = false
        _isRestoringReaderPage.value = false
      }
      _isResolvingReaderTarget.value = false
    }
  }

  fun setSearchQuery(q: String) {
    _searchQuery.value = q
    if (q.isNotBlank() && _selectedGenre.value != "All") {
      _selectedGenre.value = "All"
    }
  }

  fun searchOnlineSources() {
    loadLiveCatalog(resetPage = true, forceRetry = true)
  }

  fun setSelectedGenre(g: String) {
    _selectedGenre.value = g
  }

  fun setSelectedComicType(t: String) {
    _selectedComicType.value = t
    loadLiveCatalog(resetPage = true)
  }

  fun setLibraryFilter(f: String) {
    _libraryFilter.value = f
  }

  fun updateReadingStatus(mangaId: String, status: String) {
    viewModelScope.launch {
      repository.updateReadingStatus(mangaId, status)
    }
  }

  fun toggleFavorite(mangaId: String) {
    viewModelScope.launch {
      val current = allMangas.value.find { it.id == mangaId }?.isFavorite ?: false
      repository.toggleFavorite(mangaId, current)
    }
  }

  fun downloadChapter(chapterId: String, mangaId: String) {
    viewModelScope.launch {
      val errorMsg = repository.downloadChapter(chapterId, mangaId)
      if (errorMsg != null) {
        _detailsStatusMessage.value = errorMsg
      }
    }
  }

  fun downloadAllChapters(mangaId: String) {
    viewModelScope.launch {
      repository.downloadAllChaptersForManga(mangaId)
    }
  }

  fun removeDownload(chapterId: String, mangaId: String) {
    viewModelScope.launch {
      repository.removeChapterDownload(chapterId, mangaId)
    }
  }

  fun clearAllDownloads() {
    viewModelScope.launch {
      repository.clearAllOfflineDownloads()
    }
  }

  fun deleteHistoryEntry(historyId: Long) {
    viewModelScope.launch {
      repository.deleteHistoryEntry(historyId)
    }
  }

  fun removeFromLibrary(mangaId: String) {
    viewModelScope.launch {
      repository.removeFromLibrary(mangaId)
    }
  }

  fun clearHistory() {
    viewModelScope.launch {
      repository.clearHistory()
    }
  }

  fun switchMangaServer(mangaId: String, targetSource: OnlineSource) {
    if (_isSwitchingServer.value) return
    viewModelScope.launch {
      _isSwitchingServer.value = true
      _detailsStatusMessage.value = "Searching ${targetSource.displayName}..."
      val previousChapterNum = currentReaderChapter.value?.chapterNumber

      val (success, msg) = repository.switchMangaSource(mangaId, targetSource)
      _detailsStatusMessage.value = msg
      _isSwitchingServer.value = false

      if (success && _currentScreen.value == AppScreen.READER) {
        val chapters = repository.ensureChaptersLoaded(mangaId, forceRefresh = false)
        val matching = if (previousChapterNum != null) {
          chapters.minByOrNull { kotlin.math.abs(it.chapterNumber - previousChapterNum) }
        } else {
          chapters.firstOrNull()
        }
        if (matching != null) {
          flushPendingProgressSave()
          voiceReaderController.stop()
          _isRestoringReaderPage.value = true
          _readerSeekRequest.value = null
          _selectedChapterId.value = matching.id
          _readerCurrentPage.value = 1
          _readerOpenToken.update { it + 1 }
          val updatedManga = repository.getMangaById(mangaId).first()
          _isLoadingPages.value = true
          clearReaderErrorState()
          val result = repository.loadChapterPagesDetailed(
            chapter = matching,
            manga = updatedManga,
            forceRefresh = true
          )
          applyChapterPagesResult(result, targetSource.displayName, targetSource)
          _isLoadingPages.value = false
          if (result.isSuccess && result.resolvedSource == targetSource) {
            _readerStatusMessage.value = "Loaded from ${targetSource.displayName}"
          }
        }
      } else if (!success && _currentScreen.value == AppScreen.READER) {
        _readerStatusMessage.value = msg
      }
    }
  }

  fun syncProgress() {
    viewModelScope.launch {
      repository.syncReadingProgress()
    }
  }

  fun onReaderRestoreComplete(restoredPage: Int) {
    val total = activeEffectiveTotalPages()
    _readerCurrentPage.value = ReaderProgressHelper.clampPage(restoredPage, total)
    _isRestoringReaderPage.value = false
  }

  /**
   * Programmatic seek triggered by the page slider release, Prev/Next Page buttons,
   * or the Voice Reader auto-turn / scroll-to-bubble actions.
   */
  fun seekReaderPage(page: Int, scrollFractionY: Float? = null, saveImmediately: Boolean = false) {
    val total = activeEffectiveTotalPages()
    val clamped = ReaderProgressHelper.clampPage(page, total)
    _readerCurrentPage.value = clamped
    seekTokenCounter += 1L
    _readerSeekRequest.value = ReaderSeekRequest(
      page = clamped,
      token = seekTokenCounter,
      scrollFractionY = scrollFractionY
    )
    if (saveImmediately) {
      snapshotAndScheduleProgressSave(clamped, immediate = true)
    } else {
      snapshotAndScheduleProgressSave(clamped, immediate = false)
    }
  }

  /**
   * Passive page update reported while the user naturally scrolls or swipes.
   * Ignored while resolving the initial chapter or restoring the saved page so
   * mount-time emissions never overwrite saved history with page 1.
   */
  fun updateReaderPage(page: Int) {
    if (_isResolvingReaderTarget.value || _isRestoringReaderPage.value || _isLoadingChapters.value || _isLoadingPages.value) {
      return
    }
    val total = activeEffectiveTotalPages()
    val clamped = ReaderProgressHelper.clampPage(page, total)
    if (_readerCurrentPage.value == clamped && pendingProgressSave == null) {
      return
    }
    _readerCurrentPage.value = clamped
    snapshotAndScheduleProgressSave(clamped, immediate = false)
  }

  fun onReaderExit() {
    flushPendingProgressSave()
    voiceReaderController.stop()
  }

  private fun activeEffectiveTotalPages(): Int {
    val chapter = currentReaderChapter.value
    val urls = _activeChapterPages.value
    return if (urls.isNotEmpty()) urls.size else (chapter?.pageCount ?: 1).coerceAtLeast(1)
  }

  private fun snapshotAndScheduleProgressSave(page: Int, immediate: Boolean) {
    val manga = selectedManga.value ?: return
    val chapter = currentReaderChapter.value ?: return
    if (chapter.mangaId != manga.id) return
    val total = activeEffectiveTotalPages()
    val safePage = ReaderProgressHelper.clampPage(page, total)
    val isCompleted = chapter.isRead || (total > 0 && safePage >= total)
    val payload = PendingProgressSave(
      mangaId = manga.id,
      chapterId = chapter.id,
      chapterNum = chapter.chapterNumber,
      page = safePage,
      isCompleted = isCompleted,
      mangaTitle = manga.title,
      genres = manga.genres
    )
    pendingProgressSave = payload
    progressSaveJob?.cancel()
    progressSaveJob = viewModelScope.launch {
      if (!immediate) {
        delay(400L)
      }
      val toWrite = pendingProgressSave ?: return@launch
      pendingProgressSave = null
      persistProgress(toWrite)
    }
  }

  private fun flushPendingProgressSave() {
    progressSaveJob?.cancel()
    progressSaveJob = null
    val pending = pendingProgressSave
    pendingProgressSave = null
    if (pending != null) {
      viewModelScope.launch { persistProgress(pending) }
      return
    }
    if (_currentScreen.value == AppScreen.READER &&
      !_isResolvingReaderTarget.value &&
      !_isRestoringReaderPage.value &&
      !_isLoadingChapters.value &&
      !_isLoadingPages.value
    ) {
      val manga = selectedManga.value ?: return
      val chapter = currentReaderChapter.value ?: return
      if (chapter.mangaId != manga.id) return
      val total = activeEffectiveTotalPages()
      val safePage = ReaderProgressHelper.clampPage(_readerCurrentPage.value, total)
      val payload = PendingProgressSave(
        mangaId = manga.id,
        chapterId = chapter.id,
        chapterNum = chapter.chapterNumber,
        page = safePage,
        isCompleted = chapter.isRead || (total > 0 && safePage >= total),
        mangaTitle = manga.title,
        genres = manga.genres
      )
      viewModelScope.launch { persistProgress(payload) }
    }
  }

  private suspend fun persistProgress(payload: PendingProgressSave) {
    withContext(Dispatchers.IO + NonCancellable) {
      repository.saveReadingProgress(
        mangaId = payload.mangaId,
        chapterId = payload.chapterId,
        chapterNum = payload.chapterNum,
        page = payload.page,
        isCompleted = payload.isCompleted,
        mangaTitle = payload.mangaTitle,
        genres = payload.genres
      )
    }
  }

  fun nextChapter() {
    val active = currentReaderChapter.value ?: return
    val chapters = chaptersForSelected.value
    val currentIndex = chapters.indexOfFirst { it.id == active.id }
    if (currentIndex != -1 && currentIndex + 1 < chapters.size) {
      flushPendingProgressSave()
      val next = chapters[currentIndex + 1]
      _isRestoringReaderPage.value = true
      _isLoadingPages.value = true
      _activeChapterPages.value = emptyList()
      clearReaderErrorState()
      _readerResolvedChapterUrl.value = null
      _readerSeekRequest.value = null
      _selectedChapterId.value = next.id
      _readerCurrentPage.value = 1
      _readerOpenToken.update { it + 1 }
      _readerStatusMessage.value = null
      return
    }

    // Try refreshing chapters dynamically from the source in case more chapters exist
    val mangaId = _selectedMangaId.value ?: return
    viewModelScope.launch {
      _isLoadingChapters.value = true
      val refreshed = repository.ensureChaptersLoaded(mangaId, forceRefresh = true)
      _isLoadingChapters.value = false
      val updatedIdx = refreshed.indexOfFirst { it.id == active.id }
      if (updatedIdx != -1 && updatedIdx + 1 < refreshed.size) {
        flushPendingProgressSave()
        _isRestoringReaderPage.value = true
        _isLoadingPages.value = true
        _activeChapterPages.value = emptyList()
        clearReaderErrorState()
        _readerResolvedChapterUrl.value = null
        _readerSeekRequest.value = null
        _selectedChapterId.value = refreshed[updatedIdx + 1].id
        _readerCurrentPage.value = 1
        _readerOpenToken.update { it + 1 }
      } else {
        _readerStatusMessage.value = "You are on the latest available chapter (Ch. ${active.chapterNumber.toInt()})."
      }
    }
  }

  fun prevChapter() {
    val active = currentReaderChapter.value ?: return
    val chapters = chaptersForSelected.value
    val currentIndex = chapters.indexOfFirst { it.id == active.id }
    if (currentIndex > 0) {
      flushPendingProgressSave()
      val prev = chapters[currentIndex - 1]
      _isRestoringReaderPage.value = true
      _isLoadingPages.value = true
      _activeChapterPages.value = emptyList()
      clearReaderErrorState()
      _readerResolvedChapterUrl.value = null
      _readerSeekRequest.value = null
      _selectedChapterId.value = prev.id
      _readerCurrentPage.value = 1
      _readerOpenToken.update { it + 1 }
      _readerStatusMessage.value = null
    } else {
      _readerStatusMessage.value = "Already on the first chapter."
    }
  }

  fun setReaderMode(mode: ReaderMode) {
    _readerMode.value = mode
  }

  fun setReaderBackground(bg: ReaderBackground) {
    _readerBackground.value = bg
  }

  fun setReaderBrightness(brightness: Float) {
    _readerBrightness.value = brightness
  }

  fun setPageTransitionStyle(style: PageTransitionStyle) {
    _pageTransitionStyle.value = style
  }

  fun setTargetTranslationLang(lang: TargetLanguage) {
    _targetTranslationLang.value = lang
  }

  fun toggleTranslationOverlay() {
    _isTranslationOverlayActive.value = !_isTranslationOverlayActive.value
  }

  fun setTranslationOverlayActive(active: Boolean) {
    _isTranslationOverlayActive.value = active
  }

  fun toggleAmoledMode() {
    _amoledModeEnabled.value = !_amoledModeEnabled.value
  }

  fun toggleOfflineMode() {
    _isOfflineOnlyMode.value = !_isOfflineOnlyMode.value
  }

  fun checkForAppUpdates(manual: Boolean = true) {
    if (updateCheckJob?.isActive == true && !manual) return
    updateCheckJob?.cancel()
    updateCheckJob = viewModelScope.launch {
      if (manual) {
        _dismissedUpdateTag.value = null
      }
      _appUpdateState.value = AppUpdateState.Checking
      val result = AppUpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
      if (!manual && result !is AppUpdateState.UpdateAvailable) {
        // Keep silent on background startup unless an actual update is available
        _appUpdateState.value = AppUpdateState.Idle
      } else {
        _appUpdateState.value = result
      }
    }
  }

  fun dismissUpdateDialog(tagName: String) {
    _dismissedUpdateTag.value = tagName
  }

  // Local Backup & Restore (SAF Export / Import)
  fun openBackupSheet() {
    _backupUiState.update {
      it.copy(isSheetOpen = true, feedback = null, pendingImport = null)
    }
    viewModelScope.launch(Dispatchers.IO) {
      val counts = runCatching { repository.getBackupSummaryCounts() }.getOrDefault(
        _backupUiState.value.currentCounts
      )
      val lastTs = backupStore.getLastBackupTimestamp()
      val snapTs = backupStore.getSafetySnapshotTimestamp()
      _backupUiState.update {
        it.copy(
          currentCounts = counts,
          lastBackupTimestamp = lastTs,
          safetySnapshotTimestamp = snapTs
        )
      }
    }
  }

  fun dismissBackupSheet() {
    if (_backupUiState.value.isBusy) return
    _backupUiState.update {
      it.copy(isSheetOpen = false, pendingImport = null, feedback = null)
    }
  }

  fun updateBackupOptions(options: BackupOptions) {
    if (_backupUiState.value.isBusy) return
    _backupUiState.update { it.copy(exportOptions = options, feedback = null) }
  }

  fun suggestedBackupFileName(): String = LibraryBackupCodec.suggestedFileName()

  fun reportBackupError(message: String) {
    _backupUiState.update { it.copy(feedback = BackupFeedback(message, isError = true)) }
  }

  fun exportBackupToUri(uri: Uri) {
    val state = _backupUiState.value
    if (state.isBusy) return
    val options = state.exportOptions
    if (!options.hasAnySelection) {
      reportBackupError("Select at least one section to export.")
      return
    }
    viewModelScope.launch {
      _backupUiState.update {
        it.copy(isBusy = true, busyMessage = "Creating backup…", feedback = null)
      }
      try {
        flushPendingProgressSaveNow()
        val prefsSnapshot = currentBackupPreferences()
        val payload = repository.captureBackupPayload(
          options = options,
          preferences = prefsSnapshot,
          appVersion = BuildConfig.VERSION_NAME
        )
        val json = withContext(Dispatchers.Default) { LibraryBackupCodec.encode(payload) }
        withContext(Dispatchers.IO) {
          val resolver = getApplication<Application>().contentResolver
          val stream = try {
            resolver.openOutputStream(uri, "wt")
          } catch (_: Exception) {
            resolver.openOutputStream(uri)
          } ?: throw java.io.IOException("Could not open destination file.")
          stream.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
          }
          backupStore.setLastBackupTimestamp(payload.exportedAt)
        }
        val counts = repository.getBackupSummaryCounts()
        _backupUiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            currentCounts = counts,
            lastBackupTimestamp = payload.exportedAt,
            feedback = BackupFeedback(formatExportFeedback(payload), isError = false)
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        _backupUiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            feedback = BackupFeedback("Could not export backup to that location. Try another folder.", isError = true)
          )
        }
      }
    }
  }

  fun inspectBackupUri(uri: Uri) {
    if (_backupUiState.value.isBusy) return
    viewModelScope.launch {
      _backupUiState.update {
        it.copy(isSheetOpen = true, isBusy = true, busyMessage = "Reading backup file…", feedback = null)
      }
      try {
        val (displayName, rawJson) = withContext(Dispatchers.IO) {
          val name = queryDisplayName(uri)
          val resolver = getApplication<Application>().contentResolver
          val content = resolver.openInputStream(uri)?.use { stream ->
            LibraryBackupCodec.readBoundedUtf8(stream)
          }
          name to content
        }
        if (rawJson == null) {
          _backupUiState.update {
            it.copy(
              isBusy = false,
              busyMessage = null,
              feedback = BackupFeedback("Could not read file, or it exceeds the 10 MB limit.", isError = true)
            )
          }
          return@launch
        }
        when (val parsed = withContext(Dispatchers.Default) { LibraryBackupCodec.decode(rawJson) }) {
          is BackupParseResult.Success -> {
            _backupUiState.update {
              it.copy(
                isBusy = false,
                busyMessage = null,
                pendingImport = PendingBackupImport(
                  fileName = displayName,
                  payload = parsed.payload,
                  skippedCount = parsed.skippedCount,
                  mode = RestoreMode.MERGE,
                  fromSafetySnapshot = false
                )
              )
            }
          }
          is BackupParseResult.Error -> {
            _backupUiState.update {
              it.copy(
                isBusy = false,
                busyMessage = null,
                feedback = BackupFeedback(parsed.message, isError = true)
              )
            }
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        _backupUiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            feedback = BackupFeedback("Could not open the selected backup file.", isError = true)
          )
        }
      }
    }
  }

  fun inspectSafetySnapshot() {
    if (_backupUiState.value.isBusy) return
    viewModelScope.launch {
      _backupUiState.update {
        it.copy(isBusy = true, busyMessage = "Loading snapshot…", feedback = null)
      }
      val raw = withContext(Dispatchers.IO) { backupStore.readSafetySnapshot() }
      if (raw.isNullOrBlank()) {
        _backupUiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            safetySnapshotTimestamp = 0L,
            feedback = BackupFeedback("Recovery snapshot is no longer available.", isError = true)
          )
        }
        return@launch
      }
      when (val parsed = withContext(Dispatchers.Default) { LibraryBackupCodec.decode(raw) }) {
        is BackupParseResult.Success -> {
          _backupUiState.update {
            it.copy(
              isBusy = false,
              busyMessage = null,
              pendingImport = PendingBackupImport(
                fileName = "Pre-restore snapshot",
                payload = parsed.payload,
                skippedCount = parsed.skippedCount,
                mode = RestoreMode.REPLACE,
                fromSafetySnapshot = true
              )
            )
          }
        }
        is BackupParseResult.Error -> {
          _backupUiState.update {
            it.copy(
              isBusy = false,
              busyMessage = null,
              feedback = BackupFeedback(parsed.message, isError = true)
            )
          }
        }
      }
    }
  }

  fun setRestoreMode(mode: RestoreMode) {
    if (_backupUiState.value.isBusy) return
    _backupUiState.update { state ->
      val current = state.pendingImport ?: return@update state
      state.copy(pendingImport = current.copy(mode = mode))
    }
  }

  fun cancelPendingImport() {
    if (_backupUiState.value.isBusy) return
    _backupUiState.update { it.copy(pendingImport = null, feedback = null) }
  }

  fun confirmPendingImport() {
    val state = _backupUiState.value
    val pending = state.pendingImport ?: return
    if (state.isBusy) return
    viewModelScope.launch {
      _backupUiState.update {
        it.copy(isBusy = true, busyMessage = "Restoring backup…", feedback = null)
      }
      try {
        flushPendingProgressSaveNow()
        if (pending.mode == RestoreMode.REPLACE && !pending.fromSafetySnapshot) {
          val existing = repository.captureBackupPayload(
            options = BackupOptions(includeLibrary = true, includeProgress = true, includePreferences = true),
            preferences = currentBackupPreferences(),
            appVersion = BuildConfig.VERSION_NAME
          )
          val hasData = existing.mangas.any { it.isFavorite || it.readingStatus != "NONE" } ||
            existing.chapters.isNotEmpty() ||
            existing.history.isNotEmpty()
          if (hasData) {
            val snapJson = withContext(Dispatchers.Default) { LibraryBackupCodec.encode(existing) }
            val saved = withContext(Dispatchers.IO) {
              backupStore.saveSafetySnapshot(snapJson, existing.exportedAt)
            }
            if (!saved) {
              _backupUiState.update {
                it.copy(
                  isBusy = false,
                  busyMessage = null,
                  feedback = BackupFeedback(
                    "Could not save a recovery snapshot before replacing. Free up space or use Merge.",
                    isError = true
                  )
                )
              }
              return@launch
            }
          }
        }
        val result = repository.restoreBackupPayload(pending.payload, pending.mode)
        if (result.restoredPreferences && pending.payload.preferences != null) {
          applyRestoredPreferences(pending.payload.preferences)
        }
        val counts = repository.getBackupSummaryCounts()
        val snapTs = withContext(Dispatchers.IO) { backupStore.getSafetySnapshotTimestamp() }
        _backupUiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            pendingImport = null,
            currentCounts = counts,
            safetySnapshotTimestamp = snapTs,
            feedback = BackupFeedback(formatRestoreFeedback(result), isError = false)
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        _backupUiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            feedback = BackupFeedback("Restore failed. Your existing data was left unchanged.", isError = true)
          )
        }
      }
    }
  }

  private suspend fun flushPendingProgressSaveNow() {
    progressSaveJob?.cancel()
    progressSaveJob = null
    val pending = pendingProgressSave
    pendingProgressSave = null
    if (pending != null) {
      persistProgress(pending)
    }
  }

  private fun currentBackupPreferences(): BackupPreferences {
    return BackupPreferences(
      readerMode = _readerMode.value,
      readerBackground = _readerBackground.value,
      readerBrightness = _readerBrightness.value,
      pageTransitionStyle = _pageTransitionStyle.value,
      targetTranslationLang = _targetTranslationLang.value,
      amoledModeEnabled = _amoledModeEnabled.value,
      isOfflineOnlyMode = _isOfflineOnlyMode.value
    )
  }

  private fun applyRestoredPreferences(prefs: BackupPreferences) {
    _readerMode.value = prefs.readerMode
    _readerBackground.value = prefs.readerBackground
    _readerBrightness.value = prefs.readerBrightness.coerceIn(0.1f, 1.0f)
    _pageTransitionStyle.value = prefs.pageTransitionStyle
    _targetTranslationLang.value = prefs.targetTranslationLang
    _amoledModeEnabled.value = prefs.amoledModeEnabled
    _isOfflineOnlyMode.value = prefs.isOfflineOnlyMode
  }

  private fun queryDisplayName(uri: Uri): String {
    val raw = runCatching {
      getApplication<Application>().contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) cursor.getString(idx) else null
        } else null
      }
    }.getOrNull()
    return LibraryBackupCodec.sanitizeDisplayName(raw)
  }

  private fun formatExportFeedback(payload: BackupPayload): String {
    val libraryCount = payload.mangas.count { it.isFavorite || it.readingStatus != "NONE" }
    val chapterCount = payload.chapters.count { it.isRead || it.readProgressPage > 1 }
    val parts = buildList {
      if (payload.includeLibrary) add("$libraryCount ${if (libraryCount == 1) "title" else "titles"}")
      if (payload.includeProgress) {
        add("$chapterCount ${if (chapterCount == 1) "chapter" else "chapters"}")
        add("${payload.history.size} history")
      }
      if (payload.includePreferences && payload.preferences != null) add("preferences")
    }
    return if (parts.isEmpty()) "Backup exported." else "Backup exported · ${parts.joinToString(", ")}"
  }

  private fun formatRestoreFeedback(result: RestoreResult): String {
    val prefix = if (result.mode == RestoreMode.REPLACE) "Replaced and restored" else "Restored"
    val parts = buildList {
      if (result.restoredMangas > 0) add("${result.restoredMangas} ${if (result.restoredMangas == 1) "title" else "titles"}")
      if (result.restoredChapters > 0) add("${result.restoredChapters} ${if (result.restoredChapters == 1) "chapter" else "chapters"}")
      if (result.restoredHistory > 0) add("${result.restoredHistory} history")
      if (result.restoredPreferences) add("preferences")
    }
    return if (parts.isEmpty()) "$prefix · everything is up to date." else "$prefix · ${parts.joinToString(", ")}"
  }

  // Voice Reader Actions
  fun ensureVoiceTtsInitialized() {
    voiceReaderController.ensureTtsInitialized()
  }

  fun toggleVoiceReaderFromCurrentPage() {
    voiceReaderController.startOrToggleFromPage(_readerCurrentPage.value)
  }

  fun voiceTogglePlayPause() {
    voiceReaderController.togglePlayPause()
  }

  fun voiceNextLine() {
    voiceReaderController.nextLine()
  }

  fun voicePrevLine() {
    voiceReaderController.prevLine()
  }

  fun voiceStop() {
    voiceReaderController.stop()
  }

  fun voiceRetry() {
    voiceReaderController.retryCurrentPage()
  }

  fun voiceSelectDialogueSource(source: com.example.voice.DialogueSourceMode) {
    voiceReaderController.selectDialogueSource(source)
  }

  fun voiceSelectEngineMode(mode: VoiceEngineMode) {
    voiceReaderController.selectEngineMode(mode)
  }

  fun voiceSelectAndroidEngine(packageName: String?) {
    voiceReaderController.selectAndroidEngine(packageName)
  }

  fun voiceRefreshEngines() {
    voiceReaderController.refreshTtsEngines()
  }

  fun voiceUpdateCustomTts(transform: (com.example.voice.CustomTtsConfig) -> com.example.voice.CustomTtsConfig) {
    voiceReaderController.updateCustomTts(transform)
  }

  fun voiceApplyCustomTtsPreset(preset: com.example.voice.CustomTtsPreset) {
    voiceReaderController.applyCustomTtsPreset(preset)
  }

  fun voiceTestCustomTts() {
    voiceReaderController.testCustomTts()
  }

  fun voiceUpdateSettings(transform: (VoiceReaderSettings) -> VoiceReaderSettings) {
    voiceReaderController.updateSettings(transform)
  }

  fun voiceAssignSpeaker(
    speakerKey: String,
    speakerDisplayName: String,
    aiVoiceName: String?,
    androidVoiceName: String?,
    customVoiceName: String?,
    pitchOffset: Float,
    rateMultiplier: Float
  ) {
    voiceReaderController.assignSpeakerVoice(
      speakerKey = speakerKey,
      speakerDisplayName = speakerDisplayName,
      aiVoiceName = aiVoiceName,
      androidVoiceName = androidVoiceName,
      customVoiceName = customVoiceName,
      pitchOffset = pitchOffset,
      rateMultiplier = rateMultiplier
    )
  }

  fun voiceResetSpeaker(speakerKey: String) {
    voiceReaderController.resetSpeakerOverride(speakerKey)
  }

  fun voicePreviewAndroid(
    voiceName: String?,
    pitchOffset: Float,
    rateMultiplier: Float,
    speakerName: String
  ) {
    voiceReaderController.previewAndroidVoice(voiceName, pitchOffset, rateMultiplier, speakerName)
  }

  fun voicePreviewCustom(voiceName: String, rateMultiplier: Float, speakerName: String) {
    voiceReaderController.previewCustomVoice(voiceName, rateMultiplier, speakerName)
  }

  override fun onCleared() {
    super.onCleared()
    voiceReaderController.release()
  }

  private data class PendingProgressSave(
    val mangaId: String,
    val chapterId: String,
    val chapterNum: Float,
    val page: Int,
    val isCompleted: Boolean,
    val mangaTitle: String,
    val genres: String
  )

  private data class VoiceContextSnapshot(
    val manga: MangaEntity?,
    val chapter: ChapterEntity?,
    val pages: List<String>,
    val mode: ReaderMode
  )

  private data class FilterCriteria(
    val query: String,
    val genre: String,
    val type: String,
    val source: OnlineSource,
    val liveIds: Set<String>
  )

  private data class CatalogRequestKey(
    val source: OnlineSource,
    val query: String,
    val comicType: String,
    val page: Int
  )
}
