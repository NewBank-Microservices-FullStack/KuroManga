package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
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
import com.example.data.model.ReadingStats
import com.example.data.model.TargetLanguage
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateState
import com.example.data.remote.OnlineMangaService
import com.example.data.repository.MangaRepository
import com.example.data.repository.SyncStatus
import com.example.recommendation.RecommendationEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    appContext = application.applicationContext
  )
  private val recommendationEngine = RecommendationEngine()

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

  private val _activeChapterPages = MutableStateFlow<List<String>>(emptyList())
  val activeChapterPages: StateFlow<List<String>> = _activeChapterPages.asStateFlow()

  private val _readerPageError = MutableStateFlow<String?>(null)
  val readerPageError: StateFlow<String?> = _readerPageError.asStateFlow()

  private val _readerStatusMessage = MutableStateFlow<String?>(null)
  val readerStatusMessage: StateFlow<String?> = _readerStatusMessage.asStateFlow()

  private val _liveResultIds = MutableStateFlow<Set<String>>(emptySet())
  private val _lastFetchedQuery = MutableStateFlow("")

  private val _leaderboardPeriod = MutableStateFlow(LeaderboardPeriod.WEEKLY)
  val leaderboardPeriod: StateFlow<LeaderboardPeriod> = _leaderboardPeriod.asStateFlow()

  private val _leaderboardMangas = MutableStateFlow<List<MangaEntity>>(emptyList())
  val leaderboardMangas: StateFlow<List<MangaEntity>> = _leaderboardMangas.asStateFlow()

  private val _isLoadingLeaderboard = MutableStateFlow(false)
  val isLoadingLeaderboard: StateFlow<Boolean> = _isLoadingLeaderboard.asStateFlow()

  private var catalogFetchJob: Job? = null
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
    _selectedChapterId
  ) { chapters, chId ->
    chapters.find { it.id == chId } ?: chapters.firstOrNull()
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
    // Load live primary catalog & Weekly Leaderboard immediately on launch
    loadLiveCatalog(resetPage = true)
    loadLeaderboard(LeaderboardPeriod.WEEKLY)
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

    // Automatically load chapter pages + prefetch next chapter whenever active chapter identity/URL changes
    viewModelScope.launch {
      currentReaderChapter
        .distinctUntilChanged { old, new ->
          old?.id == new?.id && old?.sourceUrl == new?.sourceUrl
        }
        .collectLatest { chapter ->
          if (chapter == null) {
            _activeChapterPages.value = emptyList()
            _readerPageError.value = null
            _isLoadingPages.value = false
            return@collectLatest
          }
          val isOnline = !chapter.sourceUrl.isNullOrBlank() || !chapter.pageUrlsJson.isNullOrBlank()
          if (isOnline) {
            val ownerManga = selectedManga.value
            _isLoadingPages.value = true
            _readerPageError.value = null
            val urls = repository.loadChapterPageUrls(
              chapter = chapter,
              manga = ownerManga,
              forceRefresh = false
            )
            _activeChapterPages.value = urls
            _isLoadingPages.value = false
            if (urls.isEmpty()) {
              _readerPageError.value =
                "The source (${ownerManga?.sourceName ?: "web"}) timed out or is temporarily unreachable. Tap Retry to re-fetch or try mirror sources."
            }

            // Prefetch next chapter pages silently so "Next Page / Next Chapter" is instant
            val chapters = chaptersForSelected.value
            val idx = chapters.indexOfFirst { it.id == chapter.id }
            if (idx != -1 && idx + 1 < chapters.size) {
              launch { repository.prefetchChapterPages(chapters[idx + 1]) }
            }
          } else {
            _activeChapterPages.value = emptyList()
            _readerPageError.value = null
            _isLoadingPages.value = false
          }
        }
    }
  }

  // Live Catalog Loading ("Load As You Go")
  fun loadLiveCatalog(resetPage: Boolean = true) {
    val source = _selectedOnlineSource.value
    if (!resetPage && _isLoadingCatalog.value) return

    if (resetPage) {
      catalogFetchJob?.cancel()
    }

    val targetPage = if (resetPage) 1 else _currentCatalogPage.value + 1
    val querySnapshot = _searchQuery.value.trim()
    catalogFetchJob = viewModelScope.launch {
      _isLoadingCatalog.value = true
      val result = repository.fetchLiveCatalog(
        source = source,
        page = targetPage,
        query = querySnapshot,
        comicType = _selectedComicType.value
      )
      if (result.mangas.isNotEmpty()) {
        _currentCatalogPage.value = targetPage
        val newIds = result.mangas.map { it.id }.toSet()
        _liveResultIds.value = if (resetPage) newIds else (_liveResultIds.value + newIds)
        _lastFetchedQuery.value = querySnapshot
        _catalogStatusMessage.value = if (querySnapshot.isNotBlank()) {
          "Found ${result.mangas.size} live results for \"$querySnapshot\" (${result.successfulSources.joinToString(", ")})"
        } else {
          "Loaded ${result.mangas.size} live comics from ${result.successfulSources.joinToString(", ")}"
        }
      } else {
        if (resetPage) {
          _liveResultIds.value = emptySet()
          _lastFetchedQuery.value = querySnapshot
        }
        _catalogStatusMessage.value = result.errorMessage
      }
      _isLoadingCatalog.value = false
    }
  }

  fun loadMoreLiveCatalog() {
    loadLiveCatalog(resetPage = false)
  }

  fun selectLeaderboardPeriod(period: LeaderboardPeriod) {
    _leaderboardPeriod.value = period
    loadLeaderboard(period)
  }

  fun refreshLeaderboard() {
    loadLeaderboard(_leaderboardPeriod.value)
  }

  private fun loadLeaderboard(period: LeaderboardPeriod) {
    leaderboardFetchJob?.cancel()
    leaderboardFetchJob = viewModelScope.launch {
      _isLoadingLeaderboard.value = true
      val live = runCatching { repository.fetchLeaderboard(period) }.getOrDefault(emptyList())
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
    loadLiveCatalog(resetPage = true)
  }

  // Navigation Actions
  fun navigateTo(screen: AppScreen) {
    if (_currentScreen.value != screen) {
      screenHistory.add(_currentScreen.value)
      _currentScreen.value = screen
    }
  }

  fun navigateBack(): Boolean {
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

  fun openExtractedWebChapter(title: String, pageUrl: String, pageUrls: List<String>) {
    if (pageUrls.isEmpty()) {
      _browserToastMessage.value = "No comic panels found on this page yet. Scroll down to let images load first!"
      return
    }
    viewModelScope.launch {
      val (mangaId, chapterId) = repository.saveExtractedWebChapter(title, pageUrl, pageUrls)
      _selectedMangaId.value = mangaId
      _selectedChapterId.value = chapterId
      _readerCurrentPage.value = 1
      _activeChapterPages.value = pageUrls
      _readerPageError.value = null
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

  fun retryLoadActiveChapterPages() {
    val mangaId = _selectedMangaId.value
    viewModelScope.launch {
      _isLoadingPages.value = true
      _readerPageError.value = null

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
        _readerPageError.value = "Could not load the chapter metadata from the source yet. Please go back and refresh chapters."
        return@launch
      }

      val urls = repository.loadChapterPageUrls(
        chapter = chapter,
        manga = ownerManga,
        forceRefresh = true
      )
      _activeChapterPages.value = urls
      _isLoadingPages.value = false
      if (urls.isEmpty()) {
        _readerPageError.value =
          "Source and backup mirrors timed out or require browser verification. Open in the Ad-Free Web Reader below to load directly."
      }
    }
  }

  fun openReader(mangaId: String, chapterId: String? = null, initialPage: Int = 1) {
    _selectedMangaId.value = mangaId
    _selectedChapterId.value = chapterId
    _activeChapterPages.value = emptyList()
    _readerPageError.value = null
    _readerStatusMessage.value = null
    _readerCurrentPage.value = initialPage
    navigateTo(AppScreen.READER)

    viewModelScope.launch {
      _isLoadingChapters.value = true
      val chapters = repository.ensureChaptersLoaded(mangaId)
      _isLoadingChapters.value = false

      if (_selectedChapterId.value == null || chapters.none { it.id == _selectedChapterId.value }) {
        val targetChapterId = chapterId
          ?: chapters.find { !it.isRead }?.id
          ?: chapters.firstOrNull()?.id
        _selectedChapterId.value = targetChapterId
      }
    }
  }

  fun setSearchQuery(q: String) {
    _searchQuery.value = q
    if (q.isNotBlank() && _selectedGenre.value != "All") {
      _selectedGenre.value = "All"
    }
  }

  fun searchOnlineSources() {
    loadLiveCatalog(resetPage = true)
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
      repository.downloadChapter(chapterId, mangaId)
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

  fun clearHistory() {
    viewModelScope.launch {
      repository.clearHistory()
    }
  }

  fun syncProgress() {
    viewModelScope.launch {
      repository.syncReadingProgress()
    }
  }

  fun updateReaderPage(page: Int) {
    _readerCurrentPage.value = page
    val manga = selectedManga.value ?: return
    val chapter = currentReaderChapter.value ?: return
    val total = maxOf(_activeChapterPages.value.size, chapter.pageCount).coerceAtLeast(1)
    val isCompleted = page >= total

    viewModelScope.launch {
      repository.saveReadingProgress(
        mangaId = manga.id,
        chapterId = chapter.id,
        chapterNum = chapter.chapterNumber,
        page = page,
        isCompleted = isCompleted,
        mangaTitle = manga.title,
        genres = manga.genres
      )
    }
  }

  fun nextChapter() {
    val active = currentReaderChapter.value ?: return
    val chapters = chaptersForSelected.value
    val currentIndex = chapters.indexOfFirst { it.id == active.id }
    if (currentIndex != -1 && currentIndex + 1 < chapters.size) {
      val next = chapters[currentIndex + 1]
      _selectedChapterId.value = next.id
      _readerCurrentPage.value = 1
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
        _selectedChapterId.value = refreshed[updatedIdx + 1].id
        _readerCurrentPage.value = 1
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
      val prev = chapters[currentIndex - 1]
      _selectedChapterId.value = prev.id
      _readerCurrentPage.value = 1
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

  private data class FilterCriteria(
    val query: String,
    val genre: String,
    val type: String,
    val source: OnlineSource,
    val liveIds: Set<String>
  )
}
