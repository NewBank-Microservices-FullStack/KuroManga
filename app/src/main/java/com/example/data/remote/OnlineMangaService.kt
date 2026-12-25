package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.browser.AdBlockerEngine
import com.example.data.local.ChapterEntity
import com.example.data.local.MangaEntity
import com.example.data.model.LeaderboardPeriod
import com.example.data.model.OnlineSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class OnlineMangaService(appContext: Context? = null) {

  private val client = KuroHttpClient.okHttpClient
  private val mangaDexClient = KuroHttpClient.mangaDexApiClient
  private val fastCatalogClient = KuroHttpClient.okHttpClient.newBuilder()
    .connectTimeout(6, TimeUnit.SECONDS)
    .readTimeout(8, TimeUnit.SECONDS)
    .build()
  private val headlessScraper: HeadlessWebScraper? = appContext?.let { HeadlessWebScraper(it.applicationContext) }

  init {
    KuroHttpClient.resolveBrowserUserAgent(appContext)
  }

  suspend fun fetchSingleSourceCatalog(
    source: OnlineSource,
    page: Int = 1,
    query: String = "",
    comicType: String = "ALL",
    allowHeadless: Boolean = true,
    forceRetry: Boolean = false
  ): SourceCatalogUpdate = withContext(Dispatchers.IO) {
    val trimmed = query.trim()
    when (source) {
      OnlineSource.ASURA -> fetchAsuraCatalogDetailed(page, trimmed, allowHeadless, forceRetry)
      OnlineSource.MANGAMELON -> fetchMangaMelonCatalogDetailed(page, trimmed, allowHeadless, forceRetry)
      OnlineSource.MANGADEX -> fetchMangaDexCatalogDetailed(page, trimmed, comicType, allowHeadless, forceRetry)
      OnlineSource.ANIMEPLANET -> fetchAnimePlanetCatalogDetailed(page, trimmed, allowHeadless, forceRetry)
      OnlineSource.WEEBCENTRAL -> fetchWeebCentralCatalogDetailed(page, trimmed, allowHeadless, forceRetry)
      OnlineSource.ALL -> SourceCatalogUpdate(
        source = OnlineSource.ALL,
        mangas = emptyList(),
        diagnostic = SourceDiagnostic(OnlineSource.ALL, SourceFetchState.EMPTY, summary = "Select a concrete source")
      )
    }
  }

  suspend fun fetchCatalog(
    source: OnlineSource,
    page: Int = 1,
    query: String = "",
    comicType: String = "ALL",
    forceRetry: Boolean = false,
    onSourceUpdate: (suspend (SourceCatalogUpdate) -> Unit)? = null
  ): CatalogFetchResult = withContext(Dispatchers.IO) {
    val trimmedQuery = query.trim()
    if (forceRetry) {
      headlessScraper?.clearCooldowns()
    }

    if (source != OnlineSource.ALL) {
      var update = fetchSingleSourceCatalog(
        source = source,
        page = page,
        query = trimmedQuery,
        comicType = comicType,
        allowHeadless = true,
        forceRetry = forceRetry
      )
      var list = update.mangas
      var enriched = list

      if (trimmedQuery.isNotBlank() && (source == OnlineSource.ASURA || source == OnlineSource.MANGAMELON)) {
        val acceptedQueries = mutableListOf(trimmedQuery)
        val metaHints = withTimeoutOrNull(3_500L) {
          fetchExternalAliasHints(trimmedQuery, includeMangaDex = true)
        } ?: emptyList()
        if (list.none { matchesSearchQuery(it, trimmedQuery) } && update.diagnostic.state != SourceFetchState.NEEDS_VERIFICATION) {
          val aliases = extractSearchAliases(metaHints, trimmedQuery)
          for (alias in aliases.take(2)) {
            val extraUpdate = runCatching {
              fetchSingleSourceCatalog(source, 1, alias, comicType, allowHeadless = true, forceRetry = false)
            }.getOrNull()
            val matchedExtra = if (extraUpdate != null && extraUpdate.mangas.isNotEmpty()) {
              SourceParsers.filterSearchCandidates(extraUpdate.mangas, listOf(trimmedQuery, alias))
            } else emptyList()
            if (extraUpdate != null && matchedExtra.isNotEmpty()) {
              acceptedQueries.add(alias)
              list = (list + matchedExtra).distinctBy { it.id }
              update = extraUpdate.copy(
                mangas = list,
                diagnostic = extraUpdate.diagnostic.copy(
                  itemCount = list.size,
                  summary = "Loaded ${list.size} via alias \"$alias\""
                )
              )
              break
            }
          }
        }
        val consolidated = consolidateUnifiedResults(list + metaHints)
          .filter { it.sourceName.equals(source.code, ignoreCase = true) }
        val filtered = SourceParsers.filterSearchCandidates(consolidated, acceptedQueries)
        enriched = if (filtered.isNotEmpty()) {
          filtered
        } else {
          consolidated.filter { item -> acceptedQueries.any { q -> matchesSearchQuery(item, q) } }
        }
      }

      val ranked = rankByQueryIfNeeded(enriched, trimmedQuery)
      val finalDiag = when {
        ranked.isNotEmpty() && update.diagnostic.state != SourceFetchState.SUCCESS ->
          update.diagnostic.copy(state = SourceFetchState.SUCCESS, itemCount = ranked.size)
        ranked.isNotEmpty() ->
          update.diagnostic.copy(itemCount = ranked.size)
        trimmedQuery.isNotBlank() && update.diagnostic.state == SourceFetchState.SUCCESS ->
          update.diagnostic.copy(
            state = SourceFetchState.EMPTY,
            itemCount = 0,
            summary = "No matching titles for \"$trimmedQuery\""
          )
        else -> update.diagnostic
      }
      onSourceUpdate?.invoke(SourceCatalogUpdate(source, ranked, finalDiag))
      return@withContext CatalogFetchResult(
        mangas = ranked,
        successfulSources = if (ranked.isNotEmpty()) listOf(source.displayName) else emptyList(),
        errorMessage = if (ranked.isEmpty()) "${source.displayName}: ${finalDiag.summary}" else null,
        diagnostics = mapOf(source to finalDiag)
      )
    }

    // OnlineSource.ALL: run fast HTTP across all 5 sources in parallel and stream results immediately
    coroutineScope {
      val diagMap = java.util.concurrent.ConcurrentHashMap<OnlineSource, SourceDiagnostic>()

      suspend fun emitUpdate(u: SourceCatalogUpdate) {
        diagMap[u.source] = u.diagnostic
        onSourceUpdate?.invoke(u)
      }

      val planetDef = async {
        val u = withTimeoutOrNull(8_500L) {
          runCatching { fetchAnimePlanetCatalogDetailed(page, trimmedQuery, allowHeadless = false, forceRetry = false) }.getOrNull()
        } ?: SourceCatalogUpdate(
          OnlineSource.ANIMEPLANET,
          emptyList(),
          SourceDiagnostic(OnlineSource.ANIMEPLANET, SourceFetchState.ERROR, summary = "Timed out")
        )
        if (u.mangas.isNotEmpty() || trimmedQuery.isBlank()) emitUpdate(u)
        u
      }
      val weebDef = async {
        val u = withTimeoutOrNull(8_500L) {
          runCatching { fetchWeebCentralCatalogDetailed(page, trimmedQuery, allowHeadless = false, forceRetry = false) }.getOrNull()
        } ?: SourceCatalogUpdate(
          OnlineSource.WEEBCENTRAL,
          emptyList(),
          SourceDiagnostic(OnlineSource.WEEBCENTRAL, SourceFetchState.ERROR, summary = "Timed out")
        )
        if (u.mangas.isNotEmpty() || trimmedQuery.isBlank()) emitUpdate(u)
        u
      }
      val dexDef = async {
        val u = withTimeoutOrNull(8_500L) {
          runCatching { fetchMangaDexCatalogDetailed(page, trimmedQuery, comicType, allowHeadless = false, forceRetry = false) }.getOrNull()
        } ?: SourceCatalogUpdate(
          OnlineSource.MANGADEX,
          emptyList(),
          SourceDiagnostic(OnlineSource.MANGADEX, SourceFetchState.ERROR, summary = "Direct API timed out")
        )
        if (u.mangas.isNotEmpty()) emitUpdate(u)
        u
      }
      val asuraDef = async {
        val u = withTimeoutOrNull(8_500L) {
          runCatching { fetchAsuraCatalogDetailed(page, trimmedQuery, allowHeadless = false, forceRetry = false) }.getOrNull()
        } ?: SourceCatalogUpdate(
          OnlineSource.ASURA,
          emptyList(),
          SourceDiagnostic(OnlineSource.ASURA, SourceFetchState.ERROR, summary = "Direct HTTP timed out")
        )
        if (u.mangas.isNotEmpty()) emitUpdate(u)
        u
      }
      val melonDef = async {
        val u = withTimeoutOrNull(8_500L) {
          runCatching { fetchMangaMelonCatalogDetailed(page, trimmedQuery, allowHeadless = false, forceRetry = false) }.getOrNull()
        } ?: SourceCatalogUpdate(
          OnlineSource.MANGAMELON,
          emptyList(),
          SourceDiagnostic(OnlineSource.MANGAMELON, SourceFetchState.ERROR, summary = "Direct HTTP timed out")
        )
        if (u.mangas.isNotEmpty()) emitUpdate(u)
        u
      }
      val aliasMetaDef = async {
        if (trimmedQuery.isNotBlank() && page == 1) {
          withTimeoutOrNull(3_500L) {
            fetchExternalAliasHints(trimmedQuery, includeMangaDex = false)
          } ?: emptyList()
        } else emptyList()
      }

      var asuraUpd = asuraDef.await()
      var melonUpd = melonDef.await()
      var dexUpd = dexDef.await()
      var weebUpd = weebDef.await()
      var planetUpd = planetDef.await()
      val aliasMetaList = aliasMetaDef.await()

      // Sequential behind-surface Chromium rescue: skip on cold empty-query startup when fast HTTP
      // already returned titles (so Chromium isn't launched unnecessarily at boot). Picking a specific
      // source, searching, tapping Refresh, or receiving 0 fast results still runs headless rescue.
      val anyFastLoaded = asuraUpd.mangas.isNotEmpty() ||
        melonUpd.mangas.isNotEmpty() ||
        dexUpd.mangas.isNotEmpty() ||
        weebUpd.mangas.isNotEmpty() ||
        planetUpd.mangas.isNotEmpty()
      val allowRescue = trimmedQuery.isNotBlank() || forceRetry || !anyFastLoaded
      var rescueForceRetry = forceRetry
      fun canRunHeadless(): Boolean = allowRescue && (rescueForceRetry || headlessScraper?.isInCooldown() != true)

      if (asuraUpd.mangas.isEmpty()) {
        if (canRunHeadless()) {
          val retryFlag = rescueForceRetry
          rescueForceRetry = false
          asuraUpd = runCatching {
            fetchAsuraCatalogDetailed(page, trimmedQuery, allowHeadless = true, forceRetry = retryFlag)
          }.getOrDefault(asuraUpd)
        }
        emitUpdate(asuraUpd)
      }
      if (melonUpd.mangas.isEmpty()) {
        if (canRunHeadless()) {
          val retryFlag = rescueForceRetry
          rescueForceRetry = false
          melonUpd = runCatching {
            fetchMangaMelonCatalogDetailed(page, trimmedQuery, allowHeadless = true, forceRetry = retryFlag)
          }.getOrDefault(melonUpd)
        }
        emitUpdate(melonUpd)
      }
      if (dexUpd.mangas.isEmpty()) {
        if (canRunHeadless()) {
          val retryFlag = rescueForceRetry
          rescueForceRetry = false
          dexUpd = runCatching {
            fetchMangaDexCatalogDetailed(page, trimmedQuery, comicType, allowHeadless = true, forceRetry = retryFlag)
          }.getOrDefault(dexUpd)
        }
        emitUpdate(dexUpd)
      }

      if (planetUpd.mangas.isEmpty() && canRunHeadless()) {
        val retryFlag = rescueForceRetry
        rescueForceRetry = false
        planetUpd = runCatching {
          fetchAnimePlanetCatalogDetailed(page, trimmedQuery, allowHeadless = true, forceRetry = retryFlag)
        }.getOrDefault(planetUpd)
        emitUpdate(planetUpd)
      }

      if (trimmedQuery.isNotBlank() && weebUpd.mangas.isEmpty()) {
        val currentMatches = (asuraUpd.mangas + melonUpd.mangas + planetUpd.mangas + dexUpd.mangas)
          .count { matchesSearchQuery(it, trimmedQuery) }
        if (currentMatches < 2 && canRunHeadless()) {
          val retryFlag = rescueForceRetry
          rescueForceRetry = false
          weebUpd = runCatching {
            fetchWeebCentralCatalogDetailed(page, trimmedQuery, allowHeadless = true, forceRetry = retryFlag)
          }.getOrDefault(weebUpd)
        }
        emitUpdate(weebUpd)
      }

      // Bounded cross-title alias expansion (e.g. "mount hua" -> "Return of the Blossoming Blade" on AsuraComic)
      if (trimmedQuery.isNotBlank()) {
        val candidateAliases = extractSearchAliases(dexUpd.mangas + aliasMetaList, trimmedQuery)
        val topAlias = candidateAliases.firstOrNull()
        if (topAlias != null) {
          if (asuraUpd.mangas.none { matchesSearchQuery(it, trimmedQuery) } &&
            asuraUpd.diagnostic.state != SourceFetchState.NEEDS_VERIFICATION &&
            headlessScraper?.isInCooldown() != true
          ) {
            val extra = runCatching {
              fetchAsuraCatalogDetailed(1, topAlias, allowHeadless = true, forceRetry = false)
            }.getOrNull()
            if (extra != null && extra.mangas.isNotEmpty()) {
              val merged = (asuraUpd.mangas + extra.mangas).distinctBy { it.id }
              asuraUpd = extra.copy(
                mangas = merged,
                diagnostic = extra.diagnostic.copy(
                  itemCount = merged.size,
                  summary = "Loaded ${merged.size} via alias \"$topAlias\""
                )
              )
              emitUpdate(asuraUpd)
            }
          }
          if (melonUpd.mangas.none { matchesSearchQuery(it, trimmedQuery) } &&
            melonUpd.diagnostic.state != SourceFetchState.NEEDS_VERIFICATION &&
            headlessScraper?.isInCooldown() != true
          ) {
            val extra = runCatching {
              fetchMangaMelonCatalogDetailed(1, topAlias, allowHeadless = true, forceRetry = false)
            }.getOrNull()
            if (extra != null && extra.mangas.isNotEmpty()) {
              val merged = (melonUpd.mangas + extra.mangas).distinctBy { it.id }
              melonUpd = extra.copy(
                mangas = merged,
                diagnostic = extra.diagnostic.copy(
                  itemCount = merged.size,
                  summary = "Loaded ${merged.size} via alias \"$topAlias\""
                )
              )
              emitUpdate(melonUpd)
            }
          }
        }
      }

      val allUpdates = listOf(asuraUpd, melonUpd, planetUpd, weebUpd, dexUpd)
      val sourcesOk = allUpdates.filter { it.mangas.isNotEmpty() }.map { it.source.displayName }

      // Return all raw per-source rows (view layer handles cross-source dedup only when source == ALL)
      val rawCombined = allUpdates.flatMap { it.mangas }
      val filteredByType = if (comicType == "ALL") rawCombined else {
        rawCombined.filter { it.comicType.equals(comicType, ignoreCase = true) }
      }
      val ranked = rankByQueryIfNeeded(filteredByType, trimmedQuery).distinctBy { it.id }

      CatalogFetchResult(
        mangas = ranked,
        successfulSources = sourcesOk,
        errorMessage = if (ranked.isEmpty()) "No matching live comics found. Tap Details to inspect each source." else null,
        diagnostics = diagMap.toMap()
      )
    }
  }

  suspend fun fetchLeaderboard(
    period: LeaderboardPeriod,
    allowHeadless: Boolean = false
  ): List<MangaEntity> = withContext(Dispatchers.IO) {
    val asuraOrder = when (period) {
      LeaderboardPeriod.WEEKLY -> "update"
      LeaderboardPeriod.MONTHLY -> "bookmarks"
      LeaderboardPeriod.ALL_TIME -> "rating"
    }

    var asuraList = withTimeoutOrNull(8_000L) {
      val orderedUrl = "https://asurascans.com/browse?page=1&order=$asuraOrder"
      val html = executeGet(orderedUrl, fastFail = true)
      if (!html.isNullOrBlank()) {
        (parseAsuraAstroCatalog(html) + parseAsuraNextPayload(html) + parseAsuraCatalogHtml(html)).distinctBy { it.id }
      } else {
        emptyList()
      }
    } ?: emptyList()

    if (allowHeadless && asuraList.isEmpty()) {
      val fallbackUrl = "https://asurascans.com/browse?page=1&order=$asuraOrder"
      val res = headlessScraper?.extractCatalog(
        url = fallbackUrl,
        extractorJs = SourceExtractionScripts.ASURA_CATALOG_EXTRACT_JS,
        minItems = 3,
        timeoutMs = 14_000L
      )
      asuraList = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.ASURA, res?.payload)
    }

    // Leave blank if no real ranked list is returned (no unranked catalog or MangaMelon mixing).
    asuraList.distinctBy { it.id }.take(10)
  }

  suspend fun fetchChapters(manga: MangaEntity): List<ChapterEntity> = withContext(Dispatchers.IO) {
    val result = when (manga.sourceName.uppercase()) {
      "ASURA" -> fetchAsuraChapters(manga)
      "ANIMEPLANET" -> fetchAnimePlanetChapters(manga)
      "MANGAPILL" -> fetchMangaPillChapters(manga)
      "WEEBCENTRAL" -> fetchWeebCentralChapters(manga)
      "MANGAMELON" -> fetchMangaMelonChapters(manga)
      "MANGADEX" -> {
        val dex = fetchMangaDexChapters(manga)
        if (dex.isNotEmpty()) dex else fetchFallbackChaptersFromMirrors(manga)
      }
      else -> fetchGenericSeriesChapters(manga)
    }
    result.sortedBy { it.chapterNumber }
  }

  suspend fun fetchChapterPages(
    chapter: ChapterEntity,
    manga: MangaEntity? = null,
    forceRefresh: Boolean = false,
    knownCoverUrls: Collection<String> = emptyList()
  ): List<String> = fetchChapterPagesDetailed(chapter, manga, forceRefresh, knownCoverUrls).pages

  suspend fun fetchChapterPagesDetailed(
    chapter: ChapterEntity,
    manga: MangaEntity? = null,
    forceRefresh: Boolean = false,
    knownCoverUrls: Collection<String> = emptyList()
  ): ChapterPagesResult = withContext(Dispatchers.IO) {
    val combinedCovers = if (manga?.coverUrl.isNullOrBlank()) {
      knownCoverUrls
    } else {
      knownCoverUrls + manga!!.coverUrl!!
    }
    val primarySource = manga?.sourceName?.let { OnlineSource.fromCode(it) }
    if (!forceRefresh && !chapter.pageUrlsJson.isNullOrBlank()) {
      val parsed = parseJsonStringList(chapter.pageUrlsJson)
      val poisoned = AsuraChapterParser.isLikelyPoisonedPageCache(
        chapterUrl = chapter.sourceUrl,
        cachedUrls = parsed,
        knownCoverUrls = combinedCovers
      )
      if (parsed.isNotEmpty() && !poisoned) {
        return@withContext ChapterPagesResult(
          pages = parsed,
          resolvedUrl = chapter.sourceUrl,
          resolvedSource = primarySource
        )
      }
    }

    val url = chapter.sourceUrl
    val primaryResult = if (!url.isNullOrBlank()) {
      when {
        url.startsWith("mangadex://chapter/") -> {
          val chId = url.removePrefix("mangadex://chapter/")
          val pages = fetchMangaDexChapterPages(chId)
          if (pages.isNotEmpty()) {
            ChapterPagesResult(pages = pages, resolvedUrl = url, resolvedSource = OnlineSource.MANGADEX)
          } else {
            ChapterPagesResult(
              resolvedUrl = url,
              failureKind = ChapterFetchFailure.NETWORK_OR_TIMEOUT,
              userMessage = "MangaDex did not return chapter images right now.",
              debugDetail = "MANGADEX • chapter $chId • 0 pages"
            )
          }
        }
        url.contains("anime-planet", ignoreCase = true) -> {
          ChapterPagesResult(
            resolvedUrl = url,
            failureKind = ChapterFetchFailure.PARSER_EMPTY,
            userMessage = "Anime-Planet links to external readers. Trying mirror servers or switch server above.",
            debugDetail = "ANIMEPLANET • external directory link"
          )
        }
        url.contains("mangapill", ignoreCase = true) -> {
          val pages = fetchMangaPillChapterPages(url)
          if (pages.isNotEmpty()) {
            ChapterPagesResult(pages = pages, resolvedUrl = url, resolvedSource = OnlineSource.ALL)
          } else {
            ChapterPagesResult(
              resolvedUrl = url,
              failureKind = ChapterFetchFailure.NETWORK_OR_TIMEOUT,
              userMessage = "Could not load chapter images from this legacy link.",
              debugDetail = "MANGAPILL • ${SourceDiagnosticsFormatter.extractHost(url) ?: "mangapill"} • 0 pages"
            )
          }
        }
        url.contains("weebcentral", ignoreCase = true) -> {
          val pages = fetchWeebCentralChapterPages(url)
          if (pages.isNotEmpty()) {
            ChapterPagesResult(pages = pages, resolvedUrl = url, resolvedSource = OnlineSource.WEEBCENTRAL)
          } else {
            ChapterPagesResult(
              resolvedUrl = url,
              failureKind = ChapterFetchFailure.NETWORK_OR_TIMEOUT,
              userMessage = "WeebCentral did not return chapter images right now.",
              debugDetail = "WEEBCENTRAL • ${SourceDiagnosticsFormatter.extractHost(url) ?: "weebcentral"} • 0 pages"
            )
          }
        }
        AsuraChapterParser.isAsuraUrl(url) -> {
          fetchAsuraChapterPagesDetailed(
            chapterUrl = url,
            seriesUrl = manga?.sourceUrl,
            mangaTitle = manga?.title,
            knownCoverUrls = combinedCovers,
            expectedChapterNumber = chapter.chapterNumber,
            forceRefresh = forceRefresh
          )
        }
        url.contains("mangamelon", ignoreCase = true) -> {
          val pages = fetchMangaMelonChapterPages(url)
          if (pages.isNotEmpty()) {
            ChapterPagesResult(pages = pages, resolvedUrl = url, resolvedSource = OnlineSource.MANGAMELON)
          } else {
            ChapterPagesResult(
              resolvedUrl = url,
              failureKind = ChapterFetchFailure.NETWORK_OR_TIMEOUT,
              userMessage = "MangaMelon did not return chapter images right now.",
              debugDetail = "MANGAMELON • ${SourceDiagnosticsFormatter.extractHost(url) ?: "mangamelon"} • 0 pages"
            )
          }
        }
        else -> {
          val pages = fetchGenericChapterPages(url)
          if (pages.isNotEmpty()) {
            ChapterPagesResult(pages = pages, resolvedUrl = url, resolvedSource = primarySource)
          } else {
            ChapterPagesResult(
              resolvedUrl = url,
              failureKind = ChapterFetchFailure.PARSER_EMPTY,
              userMessage = "No readable chapter pages were detected at this link.",
              debugDetail = "${manga?.sourceName ?: "WEB"} • ${SourceDiagnosticsFormatter.extractHost(url) ?: "unknown"} • 0 pages"
            )
          }
        }
      }
    } else {
      ChapterPagesResult(
        failureKind = ChapterFetchFailure.NOT_FOUND_OR_REDIRECT,
        userMessage = "This chapter has no source URL saved. Refresh the chapter list from the series page.",
        debugDetail = "${manga?.sourceName ?: "UNKNOWN"} • missing chapter URL"
      )
    }

    if (primaryResult.isSuccess) return@withContext primaryResult

    // Automatic cross-source mirror rescue if the primary source failed
    if (manga != null) {
      val (rescuedPages, rescuedSource) = fetchChapterPagesFromMirrors(manga, chapter)
      if (rescuedPages.isNotEmpty()) {
        return@withContext ChapterPagesResult(
          pages = rescuedPages,
          resolvedUrl = primaryResult.resolvedUrl,
          resolvedSource = rescuedSource
        )
      }
      val baseDetail = primaryResult.debugDetail.orEmpty()
      val mergedDetail = if (baseDetail.isBlank()) "mirrors checked" else "$baseDetail • mirrors checked"
      return@withContext primaryResult.copy(debugDetail = mergedDetail)
    }

    primaryResult
  }

  private suspend fun fetchChapterPagesFromMirrors(
    manga: MangaEntity,
    chapter: ChapterEntity
  ): Pair<List<String>, OnlineSource?> {
    val failedSource = manga.sourceName.uppercase()
    val candidates = mutableListOf<Pair<MangaEntity, OnlineSource>>()

    if (failedSource != "MANGADEX") {
      withTimeoutOrNull(6_000L) {
        runCatching { fetchMangaDexCatalog(1, manga.title, "ALL", allowHeadless = false) }.getOrNull()
      }?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it to OnlineSource.MANGADEX) }
    }
    if (failedSource != "WEEBCENTRAL") {
      withTimeoutOrNull(6_000L) {
        runCatching { fetchWeebCentralCatalog(1, manga.title, allowHeadless = false) }.getOrNull()
      }?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it to OnlineSource.WEEBCENTRAL) }
    }
    if (failedSource != "MANGAMELON") {
      withTimeoutOrNull(6_000L) {
        runCatching { fetchMangaMelonCatalog(1, manga.title, allowHeadless = false) }.getOrNull()
      }?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it to OnlineSource.MANGAMELON) }
    }
    if (failedSource != "ASURA") {
      withTimeoutOrNull(6_000L) {
        runCatching { fetchAsuraCatalog(1, manga.title, allowHeadless = false) }.getOrNull()
      }?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it to OnlineSource.ASURA) }
    }

    for ((mirrorManga, mirrorSource) in candidates) {
      val mirrorChapters = withTimeoutOrNull(8_000L) {
        runCatching { fetchChapters(mirrorManga) }.getOrDefault(emptyList())
      } ?: emptyList()
      val matchingCh = mirrorChapters.minByOrNull { abs(it.chapterNumber - chapter.chapterNumber) }
      if (matchingCh != null && abs(matchingCh.chapterNumber - chapter.chapterNumber) <= 0.2f) {
        val pages = withTimeoutOrNull(12_000L) {
          runCatching { fetchChapterPages(matchingCh, manga = null, forceRefresh = true) }
            .getOrDefault(emptyList())
        } ?: emptyList()
        if (pages.isNotEmpty()) return pages to mirrorSource
      }
    }
    return emptyList<String>() to null
  }

  private suspend fun fetchFallbackChaptersFromMirrors(manga: MangaEntity): List<ChapterEntity> {

    val weebMatches = runCatching { fetchWeebCentralCatalog(1, manga.title, allowHeadless = false) }.getOrDefault(emptyList())
    val bestWeeb = weebMatches.maxByOrNull { scoreSearchMatch(it, manga.title) }
    if (bestWeeb != null && scoreSearchMatch(bestWeeb, manga.title) >= 350) {
      val weebChapters = fetchWeebCentralChapters(bestWeeb.copy(id = manga.id))
      if (weebChapters.isNotEmpty()) return weebChapters
    }

    val asuraMatches = runCatching { fetchAsuraCatalog(1, manga.title, allowHeadless = true) }.getOrDefault(emptyList())
    val bestAsura = asuraMatches.maxByOrNull { scoreSearchMatch(it, manga.title) }
    if (bestAsura != null && scoreSearchMatch(bestAsura, manga.title) >= 350) {
      val asuraChapters = fetchAsuraChapters(bestAsura.copy(id = manga.id))
      if (asuraChapters.isNotEmpty()) return asuraChapters
    }
    return emptyList()
  }

  suspend fun findSeriesOnSource(
    manga: MangaEntity,
    targetSource: OnlineSource
  ): MangaEntity? = withContext(Dispatchers.IO) {
    val searchTerms = buildList {
      add(manga.title.trim())
      manga.altTitle.split(Regex("[•|,;/]"))
        .map { it.trim() }
        .filter { it.length >= 3 && !isBoilerplateAltText(it) && !it.equals(manga.title, true) }
        .take(3)
        .forEach { add(it) }
    }.distinct()

    var bestCandidate: MangaEntity? = null
    var bestScore = 0

    for (term in searchTerms) {
      val candidates = when (targetSource) {
        OnlineSource.ASURA -> fetchAsuraCatalog(1, term, allowHeadless = true)
        OnlineSource.MANGAMELON -> fetchMangaMelonCatalog(1, term, allowHeadless = true)
        OnlineSource.WEEBCENTRAL -> fetchWeebCentralCatalog(1, term, allowHeadless = true)
        OnlineSource.ANIMEPLANET -> fetchAnimePlanetCatalog(1, term, allowHeadless = true)
        OnlineSource.MANGADEX -> fetchMangaDexCatalog(1, term, "ALL")
        OnlineSource.ALL -> emptyList()
      }
      for (cand in candidates) {
        val scoreAgainstTerm = scoreSearchMatch(cand, term)
        val scoreAgainstTitle = scoreSearchMatch(cand, manga.title)
        val maxScore = maxOf(scoreAgainstTerm, scoreAgainstTitle)
        if (maxScore > bestScore) {
          bestScore = maxScore
          bestCandidate = cand
        }
      }
      if (bestScore >= 480) break
    }

    bestCandidate?.takeIf { bestScore >= 180 }
  }

  // =========================================================================
  // 1. WEEBCENTRAL LIVE CONNECTOR (Successor to MangaSee; HTML + Headless)
  // =========================================================================

  private suspend fun fetchWeebCentralCatalog(
    page: Int,
    query: String,
    allowHeadless: Boolean = true
  ): List<MangaEntity> = fetchWeebCentralCatalogDetailed(page, query, allowHeadless, forceRetry = false).mangas

  private suspend fun fetchWeebCentralCatalogDetailed(
    page: Int,
    query: String,
    allowHeadless: Boolean,
    forceRetry: Boolean
  ): SourceCatalogUpdate {
    val limit = 24
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val url = if (query.isNotBlank()) {
      "https://weebcentral.com/search/data?author=&text=${URLEncoder.encode(query, "UTF-8")}&sort=Best+Match&order=Descending&official=Any&limit=$limit&offset=$offset&display_mode=Full+Display"
    } else {
      "https://weebcentral.com/search/data?sort=Popularity&order=Descending&official=Any&limit=$limit&offset=$offset&display_mode=Full+Display"
    }

    val http = executeGetDetailed(url, fastFail = true)
    if (http.isOk) {
      val parsed = parseWeebCentralCatalogHtml(http.body!!)
      if (parsed.isNotEmpty()) {
        return SourceCatalogUpdate(
          OnlineSource.WEEBCENTRAL,
          parsed,
          SourceDiagnostic(
            source = OnlineSource.WEEBCENTRAL,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.HTTP_HTML,
            itemCount = parsed.size,
            httpStatus = http.statusCode,
            finalUrl = http.finalUrl,
            summary = "Loaded ${parsed.size} via HTML"
          )
        )
      }
    }

    if (!allowHeadless) {
      return SourceCatalogUpdate(
        OnlineSource.WEEBCENTRAL,
        emptyList(),
        diagnosticFromHttp(OnlineSource.WEEBCENTRAL, http)
      )
    }
    val scraper = headlessScraper ?: return SourceCatalogUpdate(
      OnlineSource.WEEBCENTRAL,
      emptyList(),
      diagnosticFromHttp(OnlineSource.WEEBCENTRAL, http)
    )
    val searchPageUrl = if (query.isNotBlank()) {
      "https://weebcentral.com/search?text=${URLEncoder.encode(query, "UTF-8")}"
    } else {
      "https://weebcentral.com/"
    }
    val web = scraper.extractCatalog(
      url = searchPageUrl,
      extractorJs = SourceExtractionScripts.MELON_CATALOG_EXTRACT_JS,
      minItems = if (query.isNotBlank()) 1 else 3,
      timeoutMs = 14_000L,
      forceRetry = forceRetry
    )
    val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.WEEBCENTRAL, web.payload)
    return if (parsed.isNotEmpty()) {
      SourceCatalogUpdate(
        OnlineSource.WEEBCENTRAL,
        parsed,
        SourceDiagnostic(
          source = OnlineSource.WEEBCENTRAL,
          state = SourceFetchState.SUCCESS,
          method = SourceFetchMethod.WEBVIEW_DOM,
          itemCount = parsed.size,
          httpStatus = web.httpStatus,
          finalUrl = web.finalUrl,
          pageTitle = web.pageTitle,
          summary = "Loaded ${parsed.size} via browser"
        )
      )
    } else {
      SourceCatalogUpdate(OnlineSource.WEEBCENTRAL, emptyList(), diagnosticFromWeb(OnlineSource.WEEBCENTRAL, web))
    }
  }

  private fun parseWeebCentralCatalogHtml(html: String): List<MangaEntity> {
    val anchorRegex = Regex(
      """<a[^>]+href=["']((?:https?://weebcentral\.com)?/series/([^"'/?#]+)(?:/([^"'?#]+))?)["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    data class WeebAcc(
      val fullUrl: String,
      val seriesId: String,
      val slug: String,
      var title: String? = null,
      var coverUrl: String? = null
    )

    val byId = linkedMapOf<String, WeebAcc>()
    for (m in anchorRegex.findAll(html)) {
      val rawHref = m.groupValues[1].trim()
      val seriesId = m.groupValues[2].trim()
      val slug = m.groupValues[3].trim()
      if (seriesId.isBlank() || rawHref.contains("/full-chapter-list")) continue

      val fullUrl = normalizeUrl(rawHref, "https://weebcentral.com")
      val acc = byId.getOrPut(seriesId) { WeebAcc(fullUrl, seriesId, slug) }
      val inner = m.groupValues[4]

      if (acc.coverUrl == null) {
        acc.coverUrl = extractFirstImageUrl(inner, "https://weebcentral.com")
      }
      val text = decodeHtml(stripHtml(inner))
      if (text.length >= 2 && !text.startsWith("Chapter", true)) {
        if (acc.title == null || text.length < (acc.title?.length ?: 999)) {
          acc.title = text
        }
      }
    }

    return byId.values.take(24).map { acc ->
      val title = acc.title ?: acc.slug.replace("-", " ").ifBlank { acc.seriesId }
      MangaEntity(
        id = "weeb-${acc.seriesId}",
        title = title,
        altTitle = "WeebCentral Live",
        author = "WeebCentral",
        artist = "WeebCentral",
        coverDrawableName = "cover_shadow_hunter",
        coverUrl = acc.coverUrl,
        sourceName = "WEEBCENTRAL",
        sourceUrl = acc.fullUrl,
        synopsis = "Loaded live from WeebCentral.",
        genres = "Action, Fantasy, Adventure",
        comicType = if (title.contains("Level", true) || acc.slug.contains("nano", true)) "MANHWA" else "MANGA",
        status = "Ongoing",
        rating = 4.9f,
        views = "WeebCentral",
        totalChapters = 0
      )
    }
  }

  private suspend fun fetchWeebCentralChapters(manga: MangaEntity): List<ChapterEntity> {
    val rawUrl = manga.sourceUrl ?: return emptyList()
    val seriesId = rawUrl.substringAfter("/series/").substringBefore("/").trim()
    if (seriesId.isBlank()) return emptyList()

    val listUrl = "https://weebcentral.com/series/$seriesId/full-chapter-list"
    val html = executeGet(listUrl) ?: executeGet(rawUrl) ?: ""
    val chapters = if (html.isNotBlank()) parseWeebCentralChaptersHtml(html, manga) else emptyList()
    if (chapters.isNotEmpty()) return chapters

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = rawUrl,
      jsScript = HeadlessWebScraper.MELON_CHAPTERS_EXTRACT_JS,
      minReadyCheckJs = "(function(){ return (document.querySelectorAll('a[href*=\"/chapters/\"]').length >= 1) ? 'true' : 'false'; })();",
      timeoutMs = 14_000L
    ) ?: return emptyList()
    return parseExtractedChaptersPayload(json, manga, "WeebCentral")
  }

  private fun parseWeebCentralChaptersHtml(html: String, manga: MangaEntity): List<ChapterEntity> {
    val chRegex = Regex(
      """<a[^>]+href=["']((?:https?://weebcentral\.com)?/chapters/([^"'/?#]+))["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    val seen = mutableSetOf<String>()
    val list = mutableListOf<ChapterEntity>()
    for (m in chRegex.findAll(html)) {
      val fullUrl = normalizeUrl(m.groupValues[1].trim(), "https://weebcentral.com")
      val chId = m.groupValues[2].trim()
      if (!seen.add(fullUrl)) continue
      val text = decodeHtml(stripHtml(m.groupValues[3]))
      val chNum = Regex("""(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toFloatOrNull()
        ?: (list.size + 1).toFloat()
      list.add(
        ChapterEntity(
          id = "${manga.id}-ch-$chId",
          mangaId = manga.id,
          chapterNumber = chNum,
          title = text.take(80).ifBlank { "Chapter ${formatChapterNum(chNum)}" },
          pageCount = 20,
          releaseDate = "WeebCentral",
          sourceUrl = fullUrl
        )
      )
    }
    return list.distinctBy { it.chapterNumber }.sortedBy { it.chapterNumber }
  }

  private suspend fun fetchWeebCentralChapterPages(chapterUrl: String): List<String> {
    val cleanUrl = chapterUrl.trimEnd('/')
    val imagesEndpoint = if (cleanUrl.endsWith("/images")) cleanUrl else "$cleanUrl/images?is_prev=False&current_page=1&reading_style=long_strip"
    val html = executeGet(imagesEndpoint) ?: executeGet(chapterUrl)
    if (!html.isNullOrBlank()) {
      val pages = extractChapterImgsFromHtml(html, "https://weebcentral.com")
      if (pages.isNotEmpty()) return pages
    }

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = chapterUrl,
      jsScript = AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS,
      minReadyCheckJs = HeadlessWebScraper.CHAPTER_PAGES_READY_JS,
      timeoutMs = 15_000L
    ) ?: return emptyList()
    return extractPagesFromJsonPayload(json)
  }

  // =========================================================================
  // 2. ANIME-PLANET LIVE CONNECTOR (HTML + Headless Fallback + Mirror Chapters)
  // =========================================================================

  private suspend fun fetchAnimePlanetCatalog(
    page: Int,
    query: String,
    allowHeadless: Boolean = false
  ): List<MangaEntity> =
    fetchAnimePlanetCatalogDetailed(page, query, allowHeadless, forceRetry = false).mangas

  private suspend fun fetchAnimePlanetCatalogDetailed(
    page: Int,
    query: String,
    allowHeadless: Boolean,
    forceRetry: Boolean
  ): SourceCatalogUpdate {
    val trimmed = query.trim()
    val candidateUrls = if (trimmed.isNotBlank()) {
      val enc = URLEncoder.encode(trimmed, "UTF-8")
      listOf(
        "https://www.anime-planet.com/manga/all?name=$enc&page=$page",
        "https://www.anime-planet.com/manga/read-online?name=$enc&page=$page"
      )
    } else {
      listOf(
        "https://www.anime-planet.com/manga/all?page=$page",
        "https://www.anime-planet.com/manga/read-online?page=$page"
      )
    }

    var lastHttp = HttpGetResult(finalUrl = candidateUrls.first())
    for (url in candidateUrls) {
      val http = executeGetDetailed(url, fastFail = true)
      lastHttp = http
      if (http.challengeDetected) break
      if (http.isOk) {
        val parsed = parseAnimePlanetCatalogHtml(http.body!!)
        val matched = if (trimmed.isNotBlank()) {
          SourceParsers.filterSearchCandidates(parsed, listOf(trimmed))
        } else {
          parsed
        }
        if (matched.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.ANIMEPLANET,
            matched,
            SourceDiagnostic(
              source = OnlineSource.ANIMEPLANET,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.HTTP_HTML,
              itemCount = matched.size,
              httpStatus = http.statusCode,
              finalUrl = http.finalUrl,
              summary = "Loaded ${matched.size} via HTML"
            )
          )
        }
      }
    }

    if (allowHeadless) {
      val scraper = headlessScraper
      if (scraper != null) {
        val web = scraper.extractCatalog(
          url = candidateUrls.first(),
          extractorJs = SourceExtractionScripts.ANIMEPLANET_CATALOG_EXTRACT_JS,
          minItems = if (trimmed.isNotBlank()) 1 else 3,
          timeoutMs = 16_000L,
          forceRetry = forceRetry,
          matchQuery = trimmed.takeIf { it.isNotBlank() }
        )
        val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.ANIMEPLANET, web.payload)
        val matched = if (trimmed.isNotBlank()) {
          SourceParsers.filterSearchCandidates(parsed, listOf(trimmed))
        } else {
          parsed
        }
        if (matched.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.ANIMEPLANET,
            matched,
            SourceDiagnostic(
              source = OnlineSource.ANIMEPLANET,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.WEBVIEW_DOM,
              itemCount = matched.size,
              httpStatus = web.httpStatus,
              finalUrl = web.finalUrl,
              pageTitle = web.pageTitle,
              summary = "Loaded ${matched.size} via browser"
            )
          )
        }
        return SourceCatalogUpdate(
          OnlineSource.ANIMEPLANET,
          emptyList(),
          diagnosticFromWeb(OnlineSource.ANIMEPLANET, web)
        )
      }
    }

    return SourceCatalogUpdate(
      OnlineSource.ANIMEPLANET,
      emptyList(),
      diagnosticFromHttp(OnlineSource.ANIMEPLANET, lastHttp)
    )
  }

  private suspend fun fetchAnimePlanetChapters(manga: MangaEntity): List<ChapterEntity> {
    // Anime-Planet is a catalog/directory that links to external readers, so resolve readable
    // chapters from live reading servers automatically when available.
    return fetchFallbackChaptersFromMirrors(manga)
  }

  private fun parseMangaPillCatalogHtml(html: String): List<MangaEntity> {
    val anchorRegex = Regex(
      """<a[^>]+href=["'](/manga/(\d+)/([^"'?#]+))["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    data class PillAcc(
      val path: String,
      val idNum: String,
      val slug: String,
      var coverUrl: String? = null,
      var title: String? = null,
      var altTitle: String? = null
    )

    val byHref = linkedMapOf<String, PillAcc>()
    for (match in anchorRegex.findAll(html)) {
      val path = match.groupValues[1].trim()
      val idNum = match.groupValues[2].trim()
      val slug = match.groupValues[3].trim()
      val inner = match.groupValues[4]

      val acc = byHref.getOrPut(path) { PillAcc(path, idNum, slug) }
      if (acc.coverUrl == null) {
        acc.coverUrl = extractFirstImageUrl(inner, "https://mangapill.com")
      }
      val rawText = decodeHtml(stripHtml(inner))
      if (rawText.length >= 2 && !rawText.startsWith("Chapter", true)) {
        if (acc.title == null || rawText.length < (acc.title?.length ?: 999)) {
          acc.title = rawText
        }
      }
      if (acc.altTitle == null) {
        val afterIdx = (match.range.last + 1).coerceAtMost(html.length)
        val afterSlice = html.substring(afterIdx, (afterIdx + 300).coerceAtMost(html.length))
        val altMatch = Regex("""<div[^>]+class=["'][^"']*text-secondary[^"']*["'][^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
          .find(afterSlice)
        val altTxt = altMatch?.groupValues?.get(1)?.let { decodeHtml(stripHtml(it)) }
        if (!altTxt.isNullOrBlank()) acc.altTitle = altTxt
      }
    }

    return byHref.values.take(24).map { acc ->
      val title = acc.title?.takeIf { it.isNotBlank() } ?: acc.slug.replace("-", " ")
        .split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
      val inferredType = if (title.contains("Level", true) || acc.slug.contains("murim", true) || acc.slug.contains("nano", true)) {
        "MANHWA"
      } else {
        "MANGA"
      }
      MangaEntity(
        id = "pill-${acc.idNum}-${acc.slug.take(32).replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
        title = title,
        altTitle = acc.altTitle ?: "MangaPill Live",
        author = "MangaPill",
        artist = "MangaPill",
        coverDrawableName = "cover_shonen_manga",
        coverUrl = acc.coverUrl,
        sourceName = "MANGAPILL",
        sourceUrl = "https://mangapill.com${acc.path}",
        synopsis = "Loaded live from MangaPill. Tap to view all chapters and read ad-free.",
        genres = "Action, Fantasy, Adventure",
        comicType = inferredType,
        status = "Ongoing",
        rating = 4.85f,
        views = "MangaPill",
        totalChapters = 0
      )
    }
  }

  private fun fetchMangaPillChapters(manga: MangaEntity): List<ChapterEntity> {
    val rawUrl = manga.sourceUrl ?: return emptyList()
    val seriesUrl = if (rawUrl.contains("/chapters/")) return emptyList() else rawUrl
    val html = executeGet(seriesUrl) ?: return emptyList()

    val chapterRegex = Regex(
      """<a[^>]+href=["'](/chapters/[^"'?#]+)["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    val seen = mutableSetOf<String>()
    val chapters = mutableListOf<ChapterEntity>()
    for (match in chapterRegex.findAll(html)) {
      val path = match.groupValues[1].trim()
      val fullUrl = "https://mangapill.com$path"
      if (!seen.add(fullUrl)) continue
      val text = decodeHtml(stripHtml(match.groupValues[2]))
      val chNum = Regex("""chapter[-_\s]*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).find(path)?.groupValues?.get(1)?.toFloatOrNull()
        ?: Regex("""(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toFloatOrNull()
        ?: (chapters.size + 1).toFloat()

      val title = text.takeIf { it.isNotBlank() && it.length < 80 } ?: "Chapter ${formatChapterNum(chNum)}"
      chapters.add(
        ChapterEntity(
          id = "${manga.id}-ch-${fullUrl.hashCode().toUInt()}",
          mangaId = manga.id,
          chapterNumber = chNum,
          title = title,
          pageCount = 20,
          releaseDate = "MangaPill",
          sourceUrl = fullUrl
        )
      )
    }
    return chapters.distinctBy { it.chapterNumber }.sortedBy { it.chapterNumber }
  }

  private suspend fun fetchMangaPillChapterPages(chapterUrl: String): List<String> {
    val html = executeGet(chapterUrl)
    if (!html.isNullOrBlank()) {
      val pages = linkedSetOf<String>()

      // 1. Extract from <img class="js-page" ...> prioritizing data-src before src!
      val imgRegex = Regex("""<img[^>]+>""", RegexOption.IGNORE_CASE)
      for (m in imgRegex.findAll(html)) {
        val tag = m.value
        val isChapterImg = tag.contains("js-page", ignoreCase = true) ||
          tag.contains("chapter", ignoreCase = true) ||
          tag.contains("readdetectiveconan", ignoreCase = true) ||
          tag.contains("mangapill", ignoreCase = true)
        if (!isChapterImg) continue

        val url = extractBestImgUrlFromTag(tag, "https://mangapill.com") ?: continue
        if (!isUiOrJunkImage(url)) {
          pages.add(url)
        }
      }

      // 2. Also inspect <source srcset="..."> inside <picture> tags
      if (pages.isEmpty()) {
        val sourceRegex = Regex("""<source[^>]+(?:srcset|data-srcset)=["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
        for (m in sourceRegex.findAll(html)) {
          val candidate = m.groupValues[1].split(",").firstOrNull()?.trim()?.split(" ")?.firstOrNull() ?: continue
          val url = normalizeUrl(candidate, "https://mangapill.com")
          if (!isUiOrJunkImage(url)) pages.add(url)
        }
      }

      if (pages.isEmpty()) {
        pages.addAll(extractChapterImgsFromHtml(html, "https://mangapill.com"))
      }
      if (pages.isNotEmpty()) return pages.toList()
    }

    // Headless WebView fallback if MangaPill HTML was JS/CDN-challenged
    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = chapterUrl,
      jsScript = AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS,
      minReadyCheckJs = HeadlessWebScraper.CHAPTER_PAGES_READY_JS,
      timeoutMs = 15_000L
    ) ?: return emptyList()
    return extractPagesFromJsonPayload(json)
  }

  // =========================================================================
  // 3. MANGADEX PUBLIC API (Always-on free JSON catalog + full paginated chapters)
  // =========================================================================

  private suspend fun fetchMangaDexCatalog(
    page: Int,
    query: String,
    comicType: String,
    allowHeadless: Boolean = true
  ): List<MangaEntity> = fetchMangaDexCatalogDetailed(page, query, comicType, allowHeadless, forceRetry = false).mangas

  private suspend fun fetchMangaDexCatalogDetailed(
    page: Int,
    query: String,
    comicType: String,
    allowHeadless: Boolean,
    forceRetry: Boolean
  ): SourceCatalogUpdate {
    val notes = mutableListOf<String>()
    val apiUrl = SourceParsers.buildMangaDexSearchUrl(page, query, comicType, minimal = false, englishOnly = true)
    var http = executeGetDetailed(apiUrl, accept = "application/json", fastFail = true, useMangaDexClient = true)
    if (http.statusCode == 400) {
      notes.add("API 400: ${SourceParsers.extractMangaDexError(http.body) ?: "retrying minimal"}")
      val minUrl = SourceParsers.buildMangaDexSearchUrl(page, query, comicType, minimal = true, englishOnly = true)
      http = executeGetDetailed(minUrl, accept = "application/json", fastFail = true, useMangaDexClient = true)
    }
    if (!http.body.isNullOrBlank()) {
      val apiErr = SourceParsers.extractMangaDexError(http.body)
      if (apiErr != null) {
        notes.add("Direct API: $apiErr")
      } else {
        var parsed = parseMangaDexCatalogJson(http.body)
        // If an explicit search has no exact English-hosted title (e.g. English chapters removed/external),
        // fetch matching catalog entries without the translation filter while still resolving English titles
        // and falling back to English mirrors for chapters.
        if (http.statusCode == 200 && query.isNotBlank() && page == 1 &&
          parsed.none { SourceParsers.matchSearchTier(it.title, it.altTitle, it.sourceUrl, query) >= 3 }
        ) {
          val broadUrl = SourceParsers.buildMangaDexSearchUrl(1, query, comicType, minimal = false, englishOnly = false)
          val broadHttp = executeGetDetailed(broadUrl, accept = "application/json", fastFail = true, useMangaDexClient = true)
          if (broadHttp.isOk && SourceParsers.extractMangaDexError(broadHttp.body) == null) {
            val broadParsed = parseMangaDexCatalogJson(broadHttp.body!!)
            val broadMatches = SourceParsers.filterSearchCandidates(broadParsed, listOf(query))
            if (broadMatches.isNotEmpty()) {
              parsed = (parsed + broadMatches).distinctBy { it.id }
            }
          }
        }
        if (parsed.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.MANGADEX,
            parsed,
            SourceDiagnostic(
              source = OnlineSource.MANGADEX,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.HTTP_API,
              itemCount = parsed.size,
              httpStatus = http.statusCode,
              finalUrl = http.finalUrl,
              summary = "Loaded ${parsed.size} via API"
            )
          )
        }
        if (http.statusCode == 200) {
          return SourceCatalogUpdate(
            OnlineSource.MANGADEX,
            emptyList(),
            SourceDiagnostic(
              source = OnlineSource.MANGADEX,
              state = SourceFetchState.EMPTY,
              method = SourceFetchMethod.HTTP_API,
              itemCount = 0,
              httpStatus = 200,
              finalUrl = http.finalUrl,
              summary = "API returned 0 matching titles"
            )
          )
        }
      }
    } else {
      notes.add("Direct API: ${http.errorMessage ?: "HTTP ${http.statusCode ?: "?"}"}")
    }

    if (!allowHeadless) {
      return SourceCatalogUpdate(
        OnlineSource.MANGADEX,
        emptyList(),
        diagnosticFromHttp(OnlineSource.MANGADEX, http, notes.joinToString("; "))
      )
    }

    val scraper = headlessScraper ?: return SourceCatalogUpdate(
      OnlineSource.MANGADEX,
      emptyList(),
      diagnosticFromHttp(OnlineSource.MANGADEX, http, notes.joinToString("; "))
    )

    // Tier 2: Direct Chromium API fetch (uses Chromium DNS/HTTP3 stack)
    val webApi = scraper.fetchApiJsonDetailed(
      originUrl = "https://mangadex.org/",
      apiUrl = apiUrl,
      timeoutMs = 15_000L,
      forceRetry = forceRetry
    )
    if (!webApi.payload.isNullOrBlank()) {
      val apiErr = SourceParsers.extractMangaDexError(webApi.payload)
      if (apiErr != null) {
        notes.add("WebView API: $apiErr")
      } else {
        var parsed = parseMangaDexCatalogJson(webApi.payload)
        if (parsed.isEmpty() && query.isNotBlank() && page == 1) {
          val broadUrl = SourceParsers.buildMangaDexSearchUrl(1, query, comicType, minimal = false, englishOnly = false)
          val broadWeb = scraper.fetchApiJsonDetailed("https://mangadex.org/", broadUrl, timeoutMs = 12_000L)
          if (!broadWeb.payload.isNullOrBlank() && SourceParsers.extractMangaDexError(broadWeb.payload) == null) {
            parsed = SourceParsers.filterSearchCandidates(parseMangaDexCatalogJson(broadWeb.payload), listOf(query))
          }
        }
        if (parsed.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.MANGADEX,
            parsed,
            SourceDiagnostic(
              source = OnlineSource.MANGADEX,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.WEBVIEW_API,
              itemCount = parsed.size,
              httpStatus = webApi.httpStatus,
              finalUrl = webApi.finalUrl,
              summary = "Loaded ${parsed.size} via browser API"
            )
          )
        }
      }
    } else {
      notes.add("WebView API: ${webApi.errorReason ?: "empty"}")
    }

    if (webApi.challengeDetected) {
      return SourceCatalogUpdate(
        OnlineSource.MANGADEX,
        emptyList(),
        diagnosticFromWeb(OnlineSource.MANGADEX, webApi, notes.joinToString("; "))
      )
    }

    // Tier 3: MangaDex SPA DOM extraction (strict UUID matching, ignores /title/random)
    val originParam = when (comicType.uppercase()) {
      "MANGA" -> "&origin=ja"
      "MANHWA" -> "&origin=ko"
      "MANHUA" -> "&origin=zh"
      else -> ""
    }
    val webUrl = if (query.isNotBlank()) {
      "https://mangadex.org/titles?q=${URLEncoder.encode(query.trim(), "UTF-8")}$originParam&translatedLang=en"
    } else {
      "https://mangadex.org/titles?order=followedCount.desc$originParam&translatedLang=en&onlyAvailableChapters=true"
    }
    val webDom = scraper.extractCatalog(
      url = webUrl,
      extractorJs = SourceExtractionScripts.MANGADEX_CATALOG_EXTRACT_JS,
      minItems = if (query.isNotBlank()) 1 else 3,
      timeoutMs = 18_000L,
      forceRetry = false,
      matchQuery = query.takeIf { it.isNotBlank() }
    )
    val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.MANGADEX, webDom.payload, comicType)
    return if (parsed.isNotEmpty()) {
      SourceCatalogUpdate(
        OnlineSource.MANGADEX,
        parsed,
        SourceDiagnostic(
          source = OnlineSource.MANGADEX,
          state = SourceFetchState.SUCCESS,
          method = SourceFetchMethod.WEBVIEW_DOM,
          itemCount = parsed.size,
          httpStatus = webDom.httpStatus,
          finalUrl = webDom.finalUrl,
          pageTitle = webDom.pageTitle,
          summary = "Loaded ${parsed.size} via browser"
        )
      )
    } else {
      SourceCatalogUpdate(
        OnlineSource.MANGADEX,
        emptyList(),
        diagnosticFromWeb(OnlineSource.MANGADEX, webDom, notes.joinToString("; "))
      )
    }
  }

  internal fun parseMangaDexCatalogJson(body: String): List<MangaEntity> {
    return try {
      val root = JSONObject(body)
      val data = root.optJSONArray("data") ?: return emptyList()

      val results = mutableListOf<MangaEntity>()
      for (i in 0 until data.length()) {
        val item = data.optJSONObject(i) ?: continue
        val rawId = item.optString("id")
        if (rawId.isBlank()) continue
        val attrs = item.optJSONObject("attributes") ?: continue

        val titleMap = jsonObjectToStringMap(attrs.optJSONObject("title"))
        val altTitlesArr = attrs.optJSONArray("altTitles")
        val altTitleMaps = mutableListOf<Map<String, String>>()
        if (altTitlesArr != null) {
          for (a in 0 until altTitlesArr.length()) {
            val map = jsonObjectToStringMap(altTitlesArr.optJSONObject(a))
            if (map.isNotEmpty()) altTitleMaps.add(map)
          }
        }

        val title = SourceParsers.resolveMangaDexTitle(titleMap, altTitleMaps)
        val collectedAlts = SourceParsers.collectMangaDexReadableAltTitles(title, titleMap, altTitleMaps)
        val altTitle = collectedAlts.joinToString(" • ").ifBlank { "MangaDex Live" }

        val descMap = jsonObjectToStringMap(attrs.optJSONObject("description"))
        val synopsis = (SourceParsers.resolveMangaDexEnglishDescription(descMap) ?: "Live comic loaded from MangaDex.").take(900)

        val origLang = attrs.optString("originalLanguage", "ja")
        val resolvedType = when (origLang) {
          "ko" -> "MANHWA"
          "zh", "zh-hk" -> "MANHUA"
          else -> "MANGA"
        }

        val status = attrs.optString("status", "ongoing").replaceFirstChar {
          if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }

        val tagsArr = attrs.optJSONArray("tags")
        val genreList = mutableListOf<String>()
        if (tagsArr != null) {
          for (t in 0 until minOf(tagsArr.length(), 4)) {
            val tagName = tagsArr.optJSONObject(t)
              ?.optJSONObject("attributes")
              ?.optJSONObject("name")
              ?.optString("en")
            if (!tagName.isNullOrBlank()) genreList.add(tagName)
          }
        }
        if (genreList.isEmpty()) genreList.add(resolvedType)

        var coverFile: String? = null
        var authorName = "MangaDex Creator"
        var artistName = "MangaDex Studio"
        val rels = item.optJSONArray("relationships")
        if (rels != null) {
          for (r in 0 until rels.length()) {
            val rel = rels.optJSONObject(r) ?: continue
            when (rel.optString("type")) {
              "cover_art" -> {
                coverFile = rel.optJSONObject("attributes")?.optString("fileName")
              }
              "author" -> {
                val n = rel.optJSONObject("attributes")?.optString("name")?.trim()
                if (!n.isNullOrBlank()) authorName = n
              }
              "artist" -> {
                val n = rel.optJSONObject("attributes")?.optString("name")?.trim()
                if (!n.isNullOrBlank()) artistName = n
              }
            }
          }
        }
        val coverUrl = if (!coverFile.isNullOrBlank()) {
          "https://uploads.mangadex.org/covers/$rawId/$coverFile.512.jpg"
        } else null

        val fallbackDrawable = when (resolvedType) {
          "MANHWA" -> "cover_shadow_hunter"
          "MANHUA" -> "cover_cultivation"
          else -> "cover_shonen_manga"
        }

        results.add(
          MangaEntity(
            id = "mdx-$rawId",
            title = title,
            altTitle = "$altTitle • MangaDex",
            author = authorName,
            artist = artistName,
            coverDrawableName = fallbackDrawable,
            coverUrl = coverUrl,
            sourceName = "MANGADEX",
            sourceUrl = "https://mangadex.org/title/$rawId",
            synopsis = synopsis,
            genres = genreList.joinToString(", "),
            comicType = resolvedType,
            status = status,
            rating = 4.7f + ((i % 3) * 0.1f),
            views = "Live",
            totalChapters = 0
          )
        )
      }
      results
    } catch (e: Exception) {
      Log.w(TAG, "MangaDex catalog error: ${e.message}")
      emptyList()
    }
  }

  private suspend fun fetchMangaDexChapters(manga: MangaEntity): List<ChapterEntity> {
    return try {
      val rawId = manga.id.removePrefix("mdx-")
      // Keep MangaDex strictly English so missing/removed EN chapters fall back to English mirrors
      // rather than silently loading mixed foreign-language translations.
      fetchMangaDexFeedPaginated(rawId, manga.id, englishOnly = true)
    } catch (e: Exception) {
      Log.w(TAG, "MangaDex chapters error: ${e.message}")
      emptyList()
    }
  }

  private suspend fun fetchMangaDexFeedPaginated(
    rawId: String,
    mangaId: String,
    englishOnly: Boolean
  ): List<ChapterEntity> {
    val seenNums = mutableSetOf<String>()
    val chapters = mutableListOf<ChapterEntity>()
    var offset = 0
    val limit = 100

    for (batch in 0 until 5) {
      val langParam = if (englishOnly) "&translatedLanguage[]=en" else ""
      val url = "https://api.mangadex.org/manga/$rawId/feed?order[chapter]=asc&limit=$limit&offset=$offset$langParam&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica"
      val body = executeGet(url, accept = "application/json", useMangaDexClient = true)
        ?: headlessScraper?.fetchApiTextViaWebView("https://mangadex.org/", url)
        ?: break
      val root = JSONObject(body)
      val data = root.optJSONArray("data") ?: break
      if (data.length() == 0) break

      for (i in 0 until data.length()) {
        val ch = data.optJSONObject(i) ?: continue
        val chId = optNonNullString(ch, "id")
        if (chId.isBlank()) continue
        val attrs = ch.optJSONObject("attributes") ?: continue
        val lang = optNonNullString(attrs, "translatedLanguage").lowercase(Locale.ROOT)
        if (englishOnly && lang.isNotBlank() && !lang.startsWith("en")) continue
        val externalUrl = optNonNullString(attrs, "externalUrl")
        val pages = attrs.optInt("pages", 0)
        if (pages <= 0 && externalUrl.isNotBlank()) continue

        val chNumStr = optNonNullString(attrs, "chapter").ifBlank { "${offset + i + 1}" }
        if (!seenNums.add(chNumStr)) continue

        val chNum = chNumStr.toFloatOrNull() ?: (offset + i + 1).toFloat()
        val chTitle = optNonNullString(attrs, "title")
        val displayTitle = if (chTitle.isNotBlank()) "Ch. $chNumStr: $chTitle" else "Chapter $chNumStr"
        val publishAt = optNonNullString(attrs, "publishAt").take(10).ifBlank { "Recent" }

        chapters.add(
          ChapterEntity(
            id = "mdx-ch-$chId",
            mangaId = mangaId,
            chapterNumber = chNum,
            title = displayTitle,
            pageCount = pages.coerceAtLeast(1),
            releaseDate = publishAt,
            sourceUrl = "mangadex://chapter/$chId"
          )
        )
      }

      val total = root.optInt("total", data.length())
      offset += limit
      if (offset >= total || data.length() < limit) break
    }
    return chapters.sortedBy { it.chapterNumber }
  }

  private suspend fun fetchMangaDexChapterPages(chapterId: String): List<String> {
    return try {
      val atHomeUrl = "https://api.mangadex.org/at-home/server/$chapterId"
      val body = executeGet(atHomeUrl, accept = "application/json", useMangaDexClient = true)
        ?: headlessScraper?.fetchApiTextViaWebView("https://mangadex.org/", atHomeUrl)
        ?: return emptyList()
      val root = JSONObject(body)
      val baseUrl = root.optString("baseUrl")
      val chObj = root.optJSONObject("chapter") ?: return emptyList()
      val hash = chObj.optString("hash")
      val dataSaver = chObj.optJSONArray("dataSaver")
      val data = chObj.optJSONArray("data")

      val filesArr = if (data != null && data.length() > 0) data else dataSaver
      val folder = if (data != null && data.length() > 0) "data" else "data-saver"
      if (baseUrl.isBlank() || hash.isBlank() || filesArr == null) return emptyList()

      val urls = mutableListOf<String>()
      for (i in 0 until filesArr.length()) {
        val file = filesArr.optString(i)
        if (file.isNotBlank()) {
          urls.add("$baseUrl/$folder/$hash/$file")
        }
      }
      urls
    } catch (e: Exception) {
      Log.w(TAG, "MangaDex pages error: ${e.message}")
      emptyList()
    }
  }

  // =========================================================================
  // 4. ASURACOMIC LIVE CONNECTOR (OkHttp + Next.js __next_f + Headless Fallback)
  // =========================================================================

  private suspend fun fetchAsuraCatalog(page: Int, query: String, allowHeadless: Boolean = true): List<MangaEntity> =
    fetchAsuraCatalogDetailed(page, query, allowHeadless, forceRetry = false).mangas

  private suspend fun fetchAsuraCatalogDetailed(
    page: Int,
    query: String,
    allowHeadless: Boolean,
    forceRetry: Boolean
  ): SourceCatalogUpdate {
    val notes = mutableListOf<String>()
    val trimmed = query.trim()
    val isSearch = trimmed.isNotBlank()
    val parseCap = if (isSearch) 120 else 30

    fun finalizeAsura(items: List<MangaEntity>): List<MangaEntity> =
      if (isSearch) SourceParsers.filterSearchCandidates(items, listOf(trimmed)) else items.take(24)

    // Tier 1a: Direct Asura Scans JSON API (when searching, verify results match the query)
    val apiUrls = SourceParsers.buildAsuraApiSearchUrls(page, trimmed)
    var lastHttp = HttpGetResult(finalUrl = apiUrls.first())
    for (apiUrl in apiUrls) {
      val apiResp = executeGetDetailed(apiUrl, accept = "application/json", fastFail = true)
      lastHttp = apiResp
      if (apiResp.challengeDetected) {
        notes.add("API challenged (${apiResp.statusCode})")
        break
      }
      if (!apiResp.isOk) {
        notes.add("API: ${apiResp.errorMessage ?: "HTTP ${apiResp.statusCode ?: "?"}"}")
        continue
      }
      val apiParsed = SourceParsers.parseAsuraApiJson(apiResp.body!!, maxItems = parseCap)
      val matched = finalizeAsura(apiParsed)
      if (matched.isNotEmpty()) {
        return SourceCatalogUpdate(
          OnlineSource.ASURA,
          matched,
          SourceDiagnostic(
            source = OnlineSource.ASURA,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.HTTP_API,
            itemCount = matched.size,
            httpStatus = apiResp.statusCode,
            finalUrl = apiResp.finalUrl,
            summary = "Loaded ${matched.size} via API"
          )
        )
      }
      if (isSearch && apiParsed.isNotEmpty()) {
        notes.add("API returned ${apiParsed.size} unfiltered items (0 matched)")
      }
    }

    // Tier 1b: Direct HTML (Astro islands + __next_f + anchors)
    val encPlus = if (isSearch) URLEncoder.encode(trimmed, "UTF-8") else ""
    val candidateUrls = if (isSearch) {
      listOf(
        "https://asurascans.com/browse?page=$page&search=$encPlus",
        "https://asurascans.com/browse?page=$page&q=$encPlus",
        "https://asurascans.com/comics?page=$page&search=$encPlus"
      ).distinct()
    } else if (page == 1) {
      listOf("https://asurascans.com/browse?page=1", "https://asurascans.com/")
    } else {
      listOf("https://asurascans.com/browse?page=$page")
    }

    for (u in candidateUrls) {
      val resp = executeGetDetailed(u, fastFail = true)
      lastHttp = resp
      if (resp.challengeDetected) {
        notes.add("HTML challenged (${resp.statusCode})")
        break
      }
      if (resp.isOk) {
        val astroParsed = parseAsuraAstroCatalog(resp.body!!, maxResults = parseCap)
        val nextParsed = parseAsuraNextPayload(resp.body, maxResults = parseCap)
        val domParsed = parseAsuraCatalogHtml(resp.body, maxResults = parseCap)
        val merged = (astroParsed + nextParsed + domParsed).distinctBy { it.id }
        val matched = finalizeAsura(merged)
        if (matched.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.ASURA,
            matched,
            SourceDiagnostic(
              source = OnlineSource.ASURA,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.HTTP_HTML,
              itemCount = matched.size,
              httpStatus = resp.statusCode,
              finalUrl = resp.finalUrl,
              summary = "Loaded ${matched.size} via HTML"
            )
          )
        }
        notes.add(if (isSearch) "HTML ${merged.size} parsed, 0 matched" else "HTML 0 parsed (${resp.body.length}B)")
      } else {
        notes.add("HTML: ${resp.errorMessage ?: "HTTP ${resp.statusCode ?: "?"}"}")
      }
    }

    if (!allowHeadless) {
      return SourceCatalogUpdate(
        OnlineSource.ASURA,
        emptyList(),
        diagnosticFromHttp(OnlineSource.ASURA, lastHttp, notes.joinToString("; "))
      )
    }

    val scraper = headlessScraper ?: return SourceCatalogUpdate(
      OnlineSource.ASURA,
      emptyList(),
      diagnosticFromHttp(OnlineSource.ASURA, lastHttp, notes.joinToString("; "))
    )

    // Tier 2: Behind-surface visible Chromium WebView extraction (DOM + Astro + __next_f)
    val webTargets = if (isSearch) listOf(candidateUrls.first()) else candidateUrls
    var lastWeb = WebExtractionResult(finalUrl = webTargets.first(), errorReason = "Not run")
    for ((idx, u) in webTargets.withIndex()) {
      val web = scraper.extractCatalog(
        url = u,
        extractorJs = SourceExtractionScripts.ASURA_CATALOG_EXTRACT_JS,
        minItems = if (isSearch) 1 else 3,
        timeoutMs = 20_000L,
        forceRetry = forceRetry && idx == 0,
        matchQuery = if (isSearch) trimmed else null
      )
      lastWeb = web
      val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.ASURA, web.payload)
      val matched = finalizeAsura(parsed)
      if (matched.isNotEmpty()) {
        return SourceCatalogUpdate(
          OnlineSource.ASURA,
          matched,
          SourceDiagnostic(
            source = OnlineSource.ASURA,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.WEBVIEW_DOM,
            itemCount = matched.size,
            httpStatus = web.httpStatus,
            finalUrl = web.finalUrl,
            pageTitle = web.pageTitle,
            summary = "Loaded ${matched.size} via browser"
          )
        )
      }
      if (web.challengeDetected || web.rendererCrashed) break
    }

    // Tier 3: Interactive search-form submission on asurascans.com/browse if URL params didn't match
    if (isSearch && !lastWeb.challengeDetected && !lastWeb.rendererCrashed) {
      val formWeb = scraper.extractCatalog(
        url = "https://asurascans.com/browse",
        extractorJs = SourceExtractionScripts.ASURA_CATALOG_EXTRACT_JS,
        minItems = 1,
        timeoutMs = 20_000L,
        forceRetry = false,
        searchInputQuery = trimmed,
        matchQuery = trimmed
      )
      lastWeb = formWeb
      val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.ASURA, formWeb.payload)
      val matched = finalizeAsura(parsed)
      if (matched.isNotEmpty()) {
        return SourceCatalogUpdate(
          OnlineSource.ASURA,
          matched,
          SourceDiagnostic(
            source = OnlineSource.ASURA,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.WEBVIEW_DOM,
            itemCount = matched.size,
            httpStatus = formWeb.httpStatus,
            finalUrl = formWeb.finalUrl,
            pageTitle = formWeb.pageTitle,
            summary = "Loaded ${matched.size} via site search"
          )
        )
      }
    }

    if (isSearch && !lastWeb.challengeDetected && !lastWeb.rendererCrashed && !lastWeb.timedOut) {
      return SourceCatalogUpdate(
        OnlineSource.ASURA,
        emptyList(),
        SourceDiagnostic(
          source = OnlineSource.ASURA,
          state = SourceFetchState.EMPTY,
          method = SourceFetchMethod.WEBVIEW_DOM,
          itemCount = 0,
          httpStatus = lastWeb.httpStatus,
          finalUrl = lastWeb.finalUrl,
          summary = "No matching titles for \"$trimmed\"",
          debugDetail = notes.joinToString("; ")
        )
      )
    }

    return SourceCatalogUpdate(
      OnlineSource.ASURA,
      emptyList(),
      diagnosticFromWeb(OnlineSource.ASURA, lastWeb, notes.joinToString("; "))
    )
  }

  internal fun parseAsuraNextPayload(html: String, maxResults: Int = 36): List<MangaEntity> {
    if (!html.contains("__next_f")) return emptyList()
    val cleaned = html
      .replace("\\\"", "\"")
      .replace("\\/", "/")
      .replace(Regex(""""genres"\s*:\s*\[.*?\]""", RegexOption.DOT_MATCHES_ALL), "")
      .replace(Regex(""""status"\s*:\s*\{[^{}]*\}"""), "")

    val slugRegex = Regex(""""slug"\s*:\s*"([a-z0-9][a-z0-9-]{2,})"""")
    val nameFieldRegex = Regex(""""(?:name|title)"\s*:\s*"([^"\\]{2,120})"""")
    val coverFieldRegex = Regex("""(?:https://[^"'\s\\<>]+)?/(?:asura-images|storage/media)/[^"'\s\\<>]+""")
    val skipNames = setOf(
      "ongoing", "completed", "hiatus", "dropped", "coming soon", "manhwa", "manga", "manhua"
    )

    val results = mutableListOf<MangaEntity>()
    val seen = mutableSetOf<String>()

    for (m in slugRegex.findAll(cleaned)) {
      val slug = m.groupValues[1].trim()
      if (slug.contains("chapter", true) || slug.contains("novel", true) || slug.length < 4 || !seen.add(slug)) continue

      val winStart = (m.range.first - 650).coerceAtLeast(0)
      val winEnd = (m.range.last + 650).coerceAtMost(cleaned.length)
      val snippet = cleaned.substring(winStart, winEnd)
      if (Regex(""""(?:type|series_type|comic_type|kind)"\s*:\s*"[^"]*novel""", RegexOption.IGNORE_CASE).containsMatchIn(snippet)) continue

      val slugRelStart = m.range.first - winStart
      val slugRelEnd = m.range.last - winStart

      // Prefer a name/title inside the exact enclosing JSON object so adjacent series never bleed in
      var objStart = -1
      var depth = 0
      for (i in slugRelStart downTo 0) {
        when (snippet[i]) {
          '}' -> depth++
          '{' -> if (depth == 0) { objStart = i; break } else depth--
        }
      }
      var objEnd = -1
      if (objStart >= 0) {
        depth = 0
        for (i in slugRelEnd until snippet.length) {
          when (snippet[i]) {
            '{' -> depth++
            '}' -> if (depth == 0) { objEnd = i; break } else depth--
          }
        }
      }
      val searchScope = if (objStart >= 0 && objEnd > objStart) {
        snippet.substring(objStart, objEnd + 1)
      } else {
        snippet
      }
      val scopeOffset = if (objStart >= 0 && objEnd > objStart) objStart else 0

      fun findCandidateNames(scope: String, offset: Int): List<String> =
        nameFieldRegex.findAll(scope)
          .mapNotNull { nm ->
            val txt = decodeHtml(nm.groupValues[1].trim())
            if (txt.lowercase() in skipNames || txt.equals(slug, true)) return@mapNotNull null
            val absStart = offset + nm.range.first
            val absEnd = offset + nm.range.last
            val gap = when {
              absEnd < slugRelStart -> slugRelStart - absEnd
              absStart > slugRelEnd -> absStart - slugRelEnd
              else -> 0
            }
            Triple(gap, if (absStart >= slugRelEnd) 0 else 1, txt)
          }
          .sortedWith(compareBy<Triple<Int, Int, String>> { it.first }.thenBy { it.second })
          .map { it.third }
          .toList()

      val name = findCandidateNames(searchScope, scopeOffset).firstOrNull()
        ?: findCandidateNames(snippet, 0).firstOrNull()
        ?: SourceParsers.stripTrailingSlugHash(slug)
          .replace("-", " ")
          .split(" ")
          .filter { it.isNotBlank() }
          .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
          .takeIf { it.length >= 3 && it.lowercase() !in skipNames }
        ?: continue
      val cover = AsuraChapterParser.normalizeMediaUrl(coverFieldRegex.find(snippet)?.value)

      results.add(
        MangaEntity(
          id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
          title = name,
          altTitle = "Asura Scans Live • Korean Manhwa",
          author = "Asura Scans",
          artist = "Asura Studio",
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = cover,
          sourceName = "ASURA",
          sourceUrl = "https://asurascans.com/comics/$slug",
          synopsis = "Loaded live from Asura Scans.",
          genres = "Action, Fantasy, Manhwa, Progression",
          comicType = "MANHWA",
          status = "Ongoing",
          rating = 4.9f,
          views = "Asura Live",
          totalChapters = 0
        )
      )
      if (results.size >= maxResults) break
    }
    return results
  }

  internal fun parseAsuraAstroCatalog(html: String, maxResults: Int = 36): List<MangaEntity> {
    if (!html.contains("astro-island", ignoreCase = true)) return emptyList()
    val islands = AsuraPayloadDecoder.extractAstroIslandProps(html)
    if (islands.isEmpty()) return emptyList()
    val results = mutableListOf<MangaEntity>()
    val seen = hashSetOf<String>()

    fun visit(node: JsonNode, depth: Int) {
      if (depth > 8 || results.size >= maxResults) return
      when (node) {
        is JsonNode.Obj -> {
          val slug = node.str("slug").trim().trim('/')
          val title = node.str("title").ifBlank { node.str("name") }.trim()
          val typeStr = listOf(
            node.str("type"),
            node.str("comic_type"),
            node.str("series_type"),
            node.str("kind")
          ).joinToString(" ").lowercase(Locale.ROOT)
          val rawCover = node.str("cover_url")
            .ifBlank { node.str("coverUrl") }
            .ifBlank { node.str("cover") }
            .ifBlank { node.str("cover_image") }
            .ifBlank { node.str("thumb") }
            .ifBlank { node.str("thumbnail") }
            .ifBlank { node.str("poster") }
          val hasSeriesSignal = rawCover.isNotBlank() ||
            node.fields.containsKey("status") ||
            node.fields.containsKey("chapters_count") ||
            node.fields.containsKey("rating") ||
            node.fields.containsKey("latest_chapter")
          if (slug.length >= 2 && title.length >= 2 && hasSeriesSignal &&
            !slug.contains("chapter", true) && !typeStr.contains("novel") &&
            seen.add(slug.lowercase(Locale.ROOT))
          ) {
            val cover = AsuraChapterParser.normalizeMediaUrl(rawCover)
            val status = node.str("status").ifBlank {
              (node.fields["status"] as? JsonNode.Obj)?.str("name").orEmpty()
            }.ifBlank { "Ongoing" }
            val rating = (node.fields["rating"] as? JsonNode.Num)?.value?.toFloat()
              ?.takeIf { it in 0.5f..5f } ?: 4.9f
            results.add(
              MangaEntity(
                id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
                title = decodeHtml(title),
                altTitle = "Asura Scans Live • Korean Manhwa",
                author = "Asura Scans",
                artist = "Asura Studio",
                coverDrawableName = "cover_shadow_hunter",
                coverUrl = cover,
                sourceName = "ASURA",
                sourceUrl = "https://asurascans.com/comics/$slug",
                synopsis = "Loaded live from Asura Scans. Chapters and pages stream directly inside KuroManga.",
                genres = "Action, Fantasy, Manhwa, Progression",
                comicType = "MANHWA",
                status = status,
                rating = rating,
                views = "Asura Live",
                totalChapters = 0
              )
            )
          }
          for (child in node.fields.values) {
            if (results.size >= maxResults) break
            visit(child, depth + 1)
          }
        }
        is JsonNode.Arr -> {
          for (child in node.items) {
            if (results.size >= maxResults) break
            visit(child, depth + 1)
          }
        }
        else -> Unit
      }
    }

    islands.forEach { visit(it, 0) }
    return results
  }

  internal fun parseAsuraCatalogHtml(html: String, maxResults: Int = 36): List<MangaEntity> {
    val results = mutableListOf<MangaEntity>()
    val seenSlugs = mutableSetOf<String>()
    val numericChapterEnding = Regex("""^[^/]+/\d+(?:\.\d+)?$""")

    val anchorRegex = Regex(
      """<a[^>]+href=["']((?:https?://(?:www\.)?asurascans\.com)?/?(?:comics|series)/([^"'?#]+))["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    for (match in anchorRegex.findAll(html)) {
      val rawHref = match.groupValues[1].trim()
      val slugPath = match.groupValues[2].trim('/')
      val innerHtml = match.groupValues[3]
      val lowHref = rawHref.lowercase(Locale.ROOT)
      if (lowHref.contains("/chapter/") || lowHref.contains("/chapter-") ||
        lowHref.contains("/novels/") || numericChapterEnding.matches(slugPath) ||
        slugPath.isBlank()
      ) continue
      val slug = slugPath.substringBefore('/').trim('/')
      if (slug.isBlank() || !seenSlugs.add(slug.lowercase(Locale.ROOT))) continue

      val nearbyStart = (match.range.first - 350).coerceAtLeast(0)
      val nearbyEnd = (match.range.last + 450).coerceAtMost(html.length)
      val rawImgUrl = extractFirstImageUrl(innerHtml, "https://asurascans.com")
        ?: extractFirstImageUrl(html.substring(nearbyStart, nearbyEnd), "https://asurascans.com")
      val imgUrl = AsuraChapterParser.normalizeMediaUrl(rawImgUrl) ?: rawImgUrl

      val title = extractBestTitleFromHtml(innerHtml, SourceParsers.stripTrailingSlugHash(slug))
      if (title.length < 2) continue

      val fullUrl = "https://asurascans.com/comics/$slug"
      val cleanId = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}"

      results.add(
        MangaEntity(
          id = cleanId,
          title = title,
          altTitle = "Asura Scans Live • Korean Manhwa",
          author = "Asura Scans",
          artist = "Asura Studio",
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = imgUrl,
          sourceName = "ASURA",
          sourceUrl = fullUrl,
          synopsis = "Loaded live from Asura Scans. Chapters and pages stream directly inside KuroManga.",
          genres = "Action, Fantasy, Manhwa, Progression",
          comicType = "MANHWA",
          status = "Ongoing",
          rating = 4.9f,
          views = "Asura Live",
          totalChapters = 0
        )
      )
      if (results.size >= maxResults) break
    }
    return results
  }

  private suspend fun fetchAsuraChapters(manga: MangaEntity): List<ChapterEntity> {
    val rawUrl = manga.sourceUrl ?: return emptyList()
    val seriesUrl = AsuraChapterParser.migrateLegacySeriesUrl(deriveSeriesUrl(rawUrl))
      .ifBlank { deriveSeriesUrl(rawUrl) }

    val resp = executeGetDetailed(seriesUrl)
    val effectiveSeriesUrl = resp.finalUrl
      ?.takeIf { AsuraChapterParser.isAsuraUrl(it) && !it.contains("/browse", true) && !it.trimEnd('/').equals(AsuraChapterParser.PRIMARY_ORIGIN, true) }
      ?.let { deriveSeriesUrl(it) }
      ?: seriesUrl
    val effectiveManga = manga.copy(sourceUrl = effectiveSeriesUrl)
    if (resp.isOk && !resp.body.isNullOrBlank()) {
      val parsed = parseAsuraChaptersHtml(resp.body, effectiveManga)
      if (parsed.isNotEmpty()) return parsed
    }

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = effectiveSeriesUrl,
      jsScript = SourceExtractionScripts.ASURA_CHAPTERS_EXTRACT_JS,
      minReadyCheckJs = SourceExtractionScripts.ASURA_CHAPTERS_READY_JS,
      timeoutMs = 14_000L
    ) ?: return emptyList()

    val baseSlug = AsuraChapterParser.extractBaseSlug(effectiveSeriesUrl)
    val parsed = parseExtractedChaptersPayload(json, effectiveManga, "Asura Live", seriesSlug = baseSlug)
      .map { ch ->
        val normUrl = ch.sourceUrl?.let { AsuraChapterParser.normalizeAsuraChapterUrl(it, effectiveSeriesUrl) }
        ch.copy(sourceUrl = normUrl ?: ch.sourceUrl)
      }
    return filterAsuraChaptersToSeries(parsed, effectiveSeriesUrl)
  }

  private fun filterAsuraChaptersToSeries(chapters: List<ChapterEntity>, seriesUrl: String): List<ChapterEntity> {
    val baseSlug = AsuraChapterParser.extractBaseSlug(seriesUrl)
    if (baseSlug.length < 3 || chapters.isEmpty()) return chapters
    val matching = chapters.filter { ch ->
      val chBase = AsuraChapterParser.extractBaseSlug(ch.sourceUrl)
      chBase.isNotBlank() && (chBase == baseSlug || chBase.startsWith("$baseSlug-") || baseSlug.startsWith("$chBase-"))
    }
    return if (matching.isNotEmpty()) matching else chapters
  }

  internal fun parseAsuraChaptersHtml(html: String, manga: MangaEntity): List<ChapterEntity> {
    val seriesUrl = AsuraChapterParser.migrateLegacySeriesUrl(deriveSeriesUrl(manga.sourceUrl ?: ""))
      .ifBlank { deriveSeriesUrl(manga.sourceUrl ?: "") }
    val seriesSlug = AsuraChapterParser.extractSeriesSlug(seriesUrl)
    val chapterRegex = Regex(
      """<a[^>]+href=["']([^"']*?(?:/chapter/|/chapter-)([^"'/?#]+))["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    val seen = mutableSetOf<String>()
    val chapters = mutableListOf<ChapterEntity>()
    fun addChapter(rawHref: String, chPart: String, innerText: String) {
      if (rawHref.contains("/novels/", ignoreCase = true)) return
      val fullUrl = AsuraChapterParser.normalizeAsuraChapterUrl(rawHref, seriesUrl)
      if (fullUrl.isBlank() || !seen.add(fullUrl)) return
      val chNum = Regex("""(\d+(?:\.\d+)?)""").find(chPart)?.groupValues?.get(1)?.toFloatOrNull()
        ?: Regex("""(\d+(?:\.\d+)?)""").find(innerText)?.groupValues?.get(1)?.toFloatOrNull()
        ?: (chapters.size + 1).toFloat()
      val title = innerText.takeIf { it.isNotBlank() && it.length < 80 } ?: "Chapter ${formatChapterNum(chNum)}"
      chapters.add(
        ChapterEntity(
          id = "${manga.id}-ch-${chPart.replace(Regex("[^a-zA-Z0-9._-]"), "")}",
          mangaId = manga.id,
          chapterNumber = chNum,
          title = title,
          pageCount = 20,
          releaseDate = "Asura Live",
          sourceUrl = fullUrl
        )
      )
    }

    for (match in chapterRegex.findAll(html)) {
      addChapter(
        rawHref = match.groupValues[1].trim(),
        chPart = match.groupValues[2].trim(),
        innerText = decodeHtml(stripHtml(match.groupValues[3]))
      )
    }

    // Also match numeric `/comics/<slug>/<num>` chapter links on asurascans.com
    if (seriesSlug.isNotBlank()) {
      val numericRegex = Regex(
        """<a[^>]+href=["']((?:https?://(?:www\.)?asurascans\.com)?/?comics/${Regex.escape(seriesSlug)}/(\d+(?:\.\d+)?))/?["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
      )
      for (match in numericRegex.findAll(html)) {
        addChapter(
          rawHref = match.groupValues[1].trim(),
          chPart = match.groupValues[2].trim(),
          innerText = decodeHtml(stripHtml(match.groupValues[3]))
        )
      }
    }

    // Astro island chapter list fallback
    if (chapters.isEmpty() && seriesSlug.isNotBlank() && html.contains("astro-island", ignoreCase = true)) {
      val islands = AsuraPayloadDecoder.extractAstroIslandProps(html)
      fun visitChapters(node: JsonNode, depth: Int) {
        if (depth > 8) return
        when (node) {
          is JsonNode.Obj -> {
            val chList = (node.fields["chapters"] ?: node.fields["chapterList"] ?: node.fields["chapter_list"]) as? JsonNode.Arr
            if (chList != null) {
              for (item in chList.items) {
                val obj = item as? JsonNode.Obj ?: continue
                val numNode = obj.fields["number"] ?: obj.fields["chapter_number"] ?: obj.fields["chapterNumber"] ?: obj.fields["name"]
                val chNum = when (numNode) {
                  is JsonNode.Num -> numNode.value.toFloat()
                  is JsonNode.Str -> Regex("""(\d+(?:\.\d+)?)""").find(numNode.value)?.groupValues?.get(1)?.toFloatOrNull()
                  else -> null
                } ?: continue
                val numStr = formatChapterNum(chNum)
                val rawUrl = obj.str("url").ifBlank { obj.str("href") }.ifBlank {
                  val chSlug = obj.str("slug")
                  if (chSlug.isNotBlank()) {
                    if (chSlug.startsWith("chapter", true)) "https://asurascans.com/comics/$seriesSlug/$chSlug"
                    else "https://asurascans.com/comics/$seriesSlug/chapter/$chSlug"
                  } else {
                    "https://asurascans.com/comics/$seriesSlug/chapter/$numStr"
                  }
                }
                val chTitle = obj.str("title").trim()
                val label = if (chTitle.isNotBlank() && !chTitle.equals(numStr, true)) "Ch. $numStr: $chTitle" else "Chapter $numStr"
                addChapter(rawUrl, numStr, label)
              }
            } else {
              node.fields.values.forEach { visitChapters(it, depth + 1) }
            }
          }
          is JsonNode.Arr -> node.items.forEach { visitChapters(it, depth + 1) }
          else -> Unit
        }
      }
      islands.forEach { visitChapters(it, 0) }
    }

    if (chapters.isEmpty() && html.contains("__next_f") && seriesSlug.isNotBlank()) {
      val unescaped = html.replace("\\\"", "\"").replace("\\/", "/")
      val numRegex = Regex("""\{[^{}]*"name"\s*:\s*([^,}]+)[^{}]*"title"\s*:\s*"([^"]*)"[^{}]*\}""")
      for (m in numRegex.findAll(unescaped)) {
        val rawNum = m.groupValues[1].replace("\"", "").trim()
        val chNum = rawNum.toFloatOrNull() ?: continue
        val chTitle = m.groupValues[2].trim()
        val numStr = formatChapterNum(chNum)
        val fullUrl = "https://asurascans.com/comics/$seriesSlug/chapter/$numStr"
        if (!seen.add(fullUrl)) continue
        chapters.add(
          ChapterEntity(
            id = "${manga.id}-ch-$numStr",
            mangaId = manga.id,
            chapterNumber = chNum,
            title = if (chTitle.isNotBlank()) "Ch. $numStr: $chTitle" else "Chapter $numStr",
            pageCount = 20,
            releaseDate = "Asura Live",
            sourceUrl = fullUrl
          )
        )
      }
    }
    val scoped = filterAsuraChaptersToSeries(chapters, seriesUrl)
    return scoped.distinctBy { it.chapterNumber }.sortedBy { it.chapterNumber }
  }

  private suspend fun fetchAsuraChapterPages(
    chapterUrl: String,
    seriesUrl: String? = null,
    knownCoverUrls: Collection<String> = emptyList(),
    expectedChapterNumber: Float? = null
  ): List<String> = fetchAsuraChapterPagesDetailed(
    chapterUrl = chapterUrl,
    seriesUrl = seriesUrl,
    mangaTitle = null,
    knownCoverUrls = knownCoverUrls,
    expectedChapterNumber = expectedChapterNumber,
    forceRefresh = false
  ).pages

  private suspend fun fetchAsuraChapterPagesDetailed(
    chapterUrl: String,
    seriesUrl: String? = null,
    mangaTitle: String? = null,
    knownCoverUrls: Collection<String> = emptyList(),
    expectedChapterNumber: Float? = null,
    forceRefresh: Boolean = false
  ): ChapterPagesResult {
    var targetUrl = AsuraChapterParser.normalizeAsuraChapterUrl(chapterUrl, seriesUrl ?: "")
      .ifBlank { chapterUrl }
    val migratedSeriesUrl = AsuraChapterParser.migrateLegacySeriesUrl(seriesUrl ?: deriveSeriesUrl(targetUrl))
    var isLocked = false
    var redirectedOffChapter = false
    var lastHttpStatus: Int? = null
    var lastFinalUrl: String? = targetUrl
    var lastErrorNote: String? = null

    fun checkHttpBody(resp: HttpGetResult): List<String> {
      lastHttpStatus = resp.statusCode ?: lastHttpStatus
      lastFinalUrl = resp.finalUrl ?: lastFinalUrl
      if (!resp.errorMessage.isNullOrBlank()) lastErrorNote = resp.errorMessage
      val html = resp.body
      val landedOnChapter = resp.finalUrl.isNullOrBlank() || AsuraChapterParser.isChapterPageUrl(resp.finalUrl)
      if (!landedOnChapter && !resp.challengeDetected) {
        redirectedOffChapter = true
        return emptyList()
      }
      if (resp.isOk && !html.isNullOrBlank() && landedOnChapter) {
        val parsed = AsuraChapterParser.parseChapterPagesFromHtml(
          html = html,
          knownCoverUrls = knownCoverUrls,
          expectedChapterNumber = expectedChapterNumber
        )
        if (parsed.isNotEmpty()) return parsed
        if (AsuraChapterParser.detectLockedOrEarlyAccess(html)) isLocked = true
      }
      return emptyList()
    }

    var resp = executeGetDetailed(targetUrl)
    val directPages = checkHttpBody(resp)
    if (directPages.isNotEmpty()) {
      return ChapterPagesResult(
        pages = directPages,
        resolvedUrl = resp.finalUrl ?: targetUrl,
        resolvedSource = OnlineSource.ASURA,
        httpStatus = resp.statusCode,
        imageCount = directPages.size
      )
    }

    // Self-heal once on 404/410 or off-chapter redirect by refreshing the series chapter list
    val needsLinkRepair = !isLocked && !resp.challengeDetected && expectedChapterNumber != null &&
      (resp.statusCode == 404 || resp.statusCode == 410 || redirectedOffChapter)
    if (needsLinkRepair) {
      val repairedUrl = resolveUpdatedAsuraChapterUrl(
        migratedSeriesUrl = migratedSeriesUrl,
        mangaTitle = mangaTitle,
        expectedChapterNumber = expectedChapterNumber!!,
        currentUrl = targetUrl
      )
      if (!repairedUrl.isNullOrBlank() && repairedUrl != targetUrl) {
        targetUrl = repairedUrl
        redirectedOffChapter = false
        resp = executeGetDetailed(targetUrl)
        val healedPages = checkHttpBody(resp)
        if (healedPages.isNotEmpty()) {
          return ChapterPagesResult(
            pages = healedPages,
            resolvedUrl = resp.finalUrl ?: targetUrl,
            resolvedSource = OnlineSource.ASURA,
            httpStatus = resp.statusCode,
            imageCount = healedPages.size
          )
        }
      }
    }

    val scraper = headlessScraper
    if (scraper != null && !isLocked) {
      val web = scraper.extractChapterPagesDetailed(
        url = targetUrl,
        extractorJs = SourceExtractionScripts.ASURA_CHAPTER_PAGES_EXTRACT_JS,
        timeoutMs = 20_000L,
        forceRetry = forceRefresh,
        captureHtmlFallback = true
      )
      lastHttpStatus = web.httpStatus ?: lastHttpStatus
      val webUrl = web.finalUrl?.takeIf { it.isNotBlank() } ?: targetUrl
      lastFinalUrl = webUrl
      val webLandedOnChapter = AsuraChapterParser.isChapterPageUrl(webUrl)
      if (!web.challengeDetected && !webLandedOnChapter) {
        redirectedOffChapter = true
      }

      if (!web.payload.isNullOrBlank()) {
        val payloadObj = runCatching { JSONObject(web.payload) }.getOrNull()
        val payloadUrl = payloadObj?.optString("url").orEmpty().ifBlank { webUrl }
        if (payloadObj?.optBoolean("locked", false) == true) isLocked = true
        if (AsuraChapterParser.isChapterPageUrl(payloadUrl)) {
          val filtered = AsuraChapterParser.filterExtractedPages(
            urls = extractPagesFromJsonPayload(web.payload),
            knownCoverUrls = knownCoverUrls
          )
          if (filtered.isNotEmpty()) {
            return ChapterPagesResult(
              pages = filtered,
              resolvedUrl = payloadUrl,
              resolvedSource = OnlineSource.ASURA,
              httpStatus = web.httpStatus,
              pageTitle = web.pageTitle,
              imageCount = maxOf(filtered.size, web.imageCount)
            )
          }
        }
      }

      if (!web.htmlSnapshot.isNullOrBlank() && webLandedOnChapter) {
        val fromSnapshot = AsuraChapterParser.parseChapterPagesFromHtml(
          html = web.htmlSnapshot,
          knownCoverUrls = knownCoverUrls,
          expectedChapterNumber = expectedChapterNumber
        )
        if (fromSnapshot.isNotEmpty()) {
          return ChapterPagesResult(
            pages = fromSnapshot,
            resolvedUrl = webUrl,
            resolvedSource = OnlineSource.ASURA,
            httpStatus = web.httpStatus,
            pageTitle = web.pageTitle,
            imageCount = maxOf(fromSnapshot.size, web.imageCount)
          )
        }
        if (AsuraChapterParser.detectLockedOrEarlyAccess(web.htmlSnapshot)) isLocked = true
      }

      val isCooldown = web.rendererCrashed ||
        web.errorReason?.contains("cooling down", ignoreCase = true) == true
      val isCloudflare = web.challengeDetected || resp.challengeDetected
      val isNotFound = web.httpStatus == 404 || web.httpStatus == 410 ||
        resp.statusCode == 404 || resp.statusCode == 410 || redirectedOffChapter
      val isParserEmpty = !isCloudflare && !isCooldown && !isNotFound && !web.timedOut &&
        (web.textLength > 80 || web.imageCount > 0 || (web.httpStatus in 200..299) || resp.isOk)

      val failure = when {
        isLocked -> ChapterFetchFailure.LOCKED_CHAPTER
        isCloudflare -> ChapterFetchFailure.CLOUDFLARE_REQUIRED
        isCooldown -> ChapterFetchFailure.RENDERER_COOLDOWN
        isNotFound -> ChapterFetchFailure.NOT_FOUND_OR_REDIRECT
        isParserEmpty -> ChapterFetchFailure.PARSER_EMPTY
        else -> ChapterFetchFailure.NETWORK_OR_TIMEOUT
      }
      val userMsg = when (failure) {
        ChapterFetchFailure.LOCKED_CHAPTER ->
          "This chapter appears to be locked or early access on Asura Scans. Open it in the web reader to check release status, or switch to another server."
        ChapterFetchFailure.CLOUDFLARE_REQUIRED ->
          "Asura Scans asked for a quick browser verification check before showing this chapter."
        ChapterFetchFailure.RENDERER_COOLDOWN ->
          "The built-in browser engine is briefly restarting after a crash. Tap Retry Fetch in a moment."
        ChapterFetchFailure.NOT_FOUND_OR_REDIRECT ->
          "This chapter link moved or redirected away from the chapter page. Try refreshing the series chapter list or verifying in the browser popup."
        ChapterFetchFailure.PARSER_EMPTY ->
          "The chapter page opened, but no comic panel images could be isolated cleanly. Use Verify & Capture Chapter to grab the pages directly."
        ChapterFetchFailure.NETWORK_OR_TIMEOUT ->
          "Asura Scans did not finish loading in time. Check your connection, tap Retry Fetch, or open Verify & Capture Chapter."
      }
      val host = SourceDiagnosticsFormatter.extractHost(webUrl) ?: "asurascans.com"
      val statusTag = lastHttpStatus?.let { "HTTP $it" } ?: if (web.timedOut) "timeout" else "no-status"
      val reasonPart = web.errorReason?.takeIf { it.isNotBlank() }?.take(60)
      val detail = listOfNotNull(
        "ASURA",
        statusTag,
        "0/${web.imageCount} imgs",
        host,
        reasonPart
      ).joinToString(" • ")

      return ChapterPagesResult(
        resolvedUrl = targetUrl,
        failureKind = failure,
        userMessage = userMsg,
        debugDetail = detail,
        httpStatus = lastHttpStatus,
        pageTitle = web.pageTitle,
        imageCount = web.imageCount
      )
    }

    val failure = when {
      isLocked -> ChapterFetchFailure.LOCKED_CHAPTER
      resp.challengeDetected -> ChapterFetchFailure.CLOUDFLARE_REQUIRED
      resp.statusCode == 404 || resp.statusCode == 410 || redirectedOffChapter -> ChapterFetchFailure.NOT_FOUND_OR_REDIRECT
      resp.isOk -> ChapterFetchFailure.PARSER_EMPTY
      else -> ChapterFetchFailure.NETWORK_OR_TIMEOUT
    }
    val userMsg = when (failure) {
      ChapterFetchFailure.LOCKED_CHAPTER ->
        "This chapter appears to be locked or early access on Asura Scans."
      ChapterFetchFailure.CLOUDFLARE_REQUIRED ->
        "Asura Scans requires a quick browser verification check."
      ChapterFetchFailure.NOT_FOUND_OR_REDIRECT ->
        "This chapter link moved or returned 404 on Asura Scans."
      ChapterFetchFailure.PARSER_EMPTY ->
        "The page loaded, but no comic panel images were found in the HTML."
      ChapterFetchFailure.RENDERER_COOLDOWN,
      ChapterFetchFailure.NETWORK_OR_TIMEOUT ->
        "Could not reach Asura Scans right now. Tap Retry Fetch or switch servers."
    }
    val host = SourceDiagnosticsFormatter.extractHost(lastFinalUrl) ?: "asurascans.com"
    val statusTag = lastHttpStatus?.let { "HTTP $it" } ?: (lastErrorNote?.take(40) ?: "network")
    return ChapterPagesResult(
      resolvedUrl = targetUrl,
      failureKind = failure,
      userMessage = userMsg,
      debugDetail = "ASURA • $statusTag • $host",
      httpStatus = lastHttpStatus
    )
  }

  private suspend fun resolveUpdatedAsuraChapterUrl(
    migratedSeriesUrl: String,
    mangaTitle: String?,
    expectedChapterNumber: Float,
    currentUrl: String
  ): String? {
    fun pickMatch(chapters: List<ChapterEntity>): String? {
      val hit = chapters.minByOrNull { abs(it.chapterNumber - expectedChapterNumber) } ?: return null
      if (abs(hit.chapterNumber - expectedChapterNumber) > 0.2f) return null
      return hit.sourceUrl?.takeIf { it.isNotBlank() && AsuraChapterParser.isChapterPageUrl(it) }
    }

    if (migratedSeriesUrl.isNotBlank()) {
      val probe = MangaEntity(
        id = "asura-probe",
        title = mangaTitle ?: "",
        altTitle = "",
        author = "Asura Scans",
        artist = "Asura Scans",
        coverDrawableName = "cover_shadow_hunter",
        sourceName = "ASURA",
        sourceUrl = migratedSeriesUrl,
        synopsis = "",
        genres = "",
        status = "Ongoing",
        rating = 0f,
        views = ""
      )
      val directChapters = withTimeoutOrNull(8_000L) {
        runCatching { fetchAsuraChapters(probe) }.getOrDefault(emptyList())
      } ?: emptyList()
      pickMatch(directChapters)?.takeIf { it != currentUrl }?.let { return it }
    }

    if (!mangaTitle.isNullOrBlank()) {
      val searchHits = withTimeoutOrNull(8_000L) {
        runCatching { fetchAsuraCatalog(1, mangaTitle, allowHeadless = false) }.getOrDefault(emptyList())
      } ?: emptyList()
      val bestSeries = searchHits.maxByOrNull { scoreSearchMatch(it, mangaTitle) }
        ?.takeIf { scoreSearchMatch(it, mangaTitle) >= 300 }
      if (bestSeries != null) {
        val chapters = withTimeoutOrNull(8_000L) {
          runCatching { fetchAsuraChapters(bestSeries) }.getOrDefault(emptyList())
        } ?: emptyList()
        pickMatch(chapters)?.takeIf { it != currentUrl }?.let { return it }
      }
    }
    return null
  }

  // =========================================================================
  // 5. MANGAMELON LIVE CONNECTOR (OkHttp + Madara AJAX + Headless Fallback)
  // =========================================================================

  private suspend fun fetchMangaMelonCatalog(page: Int, query: String, allowHeadless: Boolean = true): List<MangaEntity> =
    fetchMangaMelonCatalogDetailed(page, query, allowHeadless, forceRetry = false).mangas

  private suspend fun fetchMangaMelonCatalogDetailed(
    page: Int,
    query: String,
    allowHeadless: Boolean,
    forceRetry: Boolean
  ): SourceCatalogUpdate {
    val notes = mutableListOf<String>()
    val trimmed = query.trim()
    val isSearch = trimmed.isNotBlank()
    val parseCap = if (isSearch) 100 else 24
    var lastHttp = HttpGetResult(finalUrl = "https://mangamelon.com/")

    fun finalizeMelon(items: List<MangaEntity>): List<MangaEntity> =
      if (isSearch) SourceParsers.filterSearchCandidates(items, listOf(trimmed)) else items.take(24)

    // Tier 1a: Direct HTML GET from https://mangamelon.com/search (primary requested endpoint)
    val candidateUrls = mangaMelonCatalogUrls(page, trimmed)

    for (u in candidateUrls) {
      val resp = executeGetDetailed(u, fastFail = true)
      lastHttp = resp
      if (resp.challengeDetected) {
        notes.add("HTML challenged (${resp.statusCode})")
        break
      }
      if (resp.isOk) {
        val rawParsed = parseMangaMelonCatalogHtml(resp.body!!, maxResults = parseCap)
        val matched = finalizeMelon(rawParsed)
        if (matched.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.MANGAMELON,
            matched,
            SourceDiagnostic(
              source = OnlineSource.MANGAMELON,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.HTTP_HTML,
              itemCount = matched.size,
              httpStatus = resp.statusCode,
              finalUrl = resp.finalUrl,
              summary = "Loaded ${matched.size} via /search"
            )
          )
        }
        notes.add("${if (isSearch) "0 matched" else "0 parsed"} at ${u.substringAfter("mangamelon.com").ifBlank { "/" }}")
      } else {
        notes.add("${u.substringAfter("mangamelon.com").ifBlank { "/" }}: ${resp.errorMessage ?: "HTTP ${resp.statusCode ?: "?"}"}")
      }
    }

    // Tier 1b: Madara AJAX search POST fallback when searching
    if (isSearch && !lastHttp.challengeDetected) {
      val ajax = executePostForm(
        "https://mangamelon.com/wp-admin/admin-ajax.php",
        mapOf("action" to "wp-manga-search-manga", "title" to trimmed),
        refererUrl = "https://mangamelon.com/search"
      )
      lastHttp = ajax
      if (ajax.isOk) {
        val ajaxParsed = finalizeMelon(SourceParsers.parseMangaMelonAjaxJson(ajax.body!!))
        if (ajaxParsed.isNotEmpty()) {
          return SourceCatalogUpdate(
            OnlineSource.MANGAMELON,
            ajaxParsed,
            SourceDiagnostic(
              source = OnlineSource.MANGAMELON,
              state = SourceFetchState.SUCCESS,
              method = SourceFetchMethod.HTTP_API,
              itemCount = ajaxParsed.size,
              httpStatus = ajax.statusCode,
              finalUrl = ajax.finalUrl,
              summary = "Loaded ${ajaxParsed.size} via search API"
            )
          )
        }
      } else if (ajax.challengeDetected) {
        notes.add("AJAX challenged (${ajax.statusCode})")
      }
    }

    if (!allowHeadless) {
      return SourceCatalogUpdate(
        OnlineSource.MANGAMELON,
        emptyList(),
        diagnosticFromHttp(OnlineSource.MANGAMELON, lastHttp, notes.joinToString("; "))
      )
    }

    val scraper = headlessScraper ?: return SourceCatalogUpdate(
      OnlineSource.MANGAMELON,
      emptyList(),
      diagnosticFromHttp(OnlineSource.MANGAMELON, lastHttp, notes.joinToString("; "))
    )

    // Tier 2: Behind-surface visible Chromium WebView extraction starting at https://mangamelon.com/search
    val headlessTargets = candidateUrls.take(if (isSearch) 2 else 1)

    var lastWeb = WebExtractionResult(finalUrl = headlessTargets.first(), errorReason = "Not run")
    for ((idx, targetUrl) in headlessTargets.withIndex()) {
      val web = scraper.extractCatalog(
        url = targetUrl,
        extractorJs = SourceExtractionScripts.MELON_CATALOG_EXTRACT_JS,
        minItems = if (isSearch) 1 else 3,
        timeoutMs = 18_000L,
        forceRetry = forceRetry && idx == 0,
        matchQuery = if (isSearch) trimmed else null
      )
      lastWeb = web
      val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.MANGAMELON, web.payload)
      val matched = finalizeMelon(parsed)
      if (matched.isNotEmpty()) {
        return SourceCatalogUpdate(
          OnlineSource.MANGAMELON,
          matched,
          SourceDiagnostic(
            source = OnlineSource.MANGAMELON,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.WEBVIEW_DOM,
            itemCount = matched.size,
            httpStatus = web.httpStatus,
            finalUrl = web.finalUrl,
            pageTitle = web.pageTitle,
            summary = "Loaded ${matched.size} via browser"
          )
        )
      }
      if (web.challengeDetected || web.rendererCrashed) break
    }

    // Tier 3: Interactive search-form submission on mangamelon.com homepage if query URLs didn't match
    if (isSearch && !lastWeb.challengeDetected && !lastWeb.rendererCrashed) {
      val formWeb = scraper.extractCatalog(
        url = "https://mangamelon.com/",
        extractorJs = SourceExtractionScripts.MELON_CATALOG_EXTRACT_JS,
        minItems = 1,
        timeoutMs = 18_000L,
        forceRetry = false,
        searchInputQuery = trimmed,
        matchQuery = trimmed
      )
      lastWeb = formWeb
      val parsed = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.MANGAMELON, formWeb.payload)
      val matched = finalizeMelon(parsed)
      if (matched.isNotEmpty()) {
        return SourceCatalogUpdate(
          OnlineSource.MANGAMELON,
          matched,
          SourceDiagnostic(
            source = OnlineSource.MANGAMELON,
            state = SourceFetchState.SUCCESS,
            method = SourceFetchMethod.WEBVIEW_DOM,
            itemCount = matched.size,
            httpStatus = formWeb.httpStatus,
            finalUrl = formWeb.finalUrl,
            pageTitle = formWeb.pageTitle,
            summary = "Loaded ${matched.size} via site search"
          )
        )
      }
    }

    if (isSearch && !lastWeb.challengeDetected && !lastWeb.rendererCrashed && !lastWeb.timedOut) {
      return SourceCatalogUpdate(
        OnlineSource.MANGAMELON,
        emptyList(),
        SourceDiagnostic(
          source = OnlineSource.MANGAMELON,
          state = SourceFetchState.EMPTY,
          method = SourceFetchMethod.WEBVIEW_DOM,
          itemCount = 0,
          httpStatus = lastWeb.httpStatus,
          finalUrl = lastWeb.finalUrl,
          summary = "No matching titles for \"$trimmed\"",
          debugDetail = notes.joinToString("; ")
        )
      )
    }

    return SourceCatalogUpdate(
      OnlineSource.MANGAMELON,
      emptyList(),
      diagnosticFromWeb(OnlineSource.MANGAMELON, lastWeb, notes.joinToString("; "))
    )
  }

  private fun parseMangaMelonCatalogHtml(html: String, maxResults: Int = 24): List<MangaEntity> {
    val anchorRegex = Regex(
      """<a[^>]+href=["']((?:https?://(?:www\.)?mangamelon\.com)?/(?:manga|series|comics?|titles?|manhwa|webtoon|read)/[^"'?#]+/?)["']([^>]*)>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    data class MelonAcc(
      val href: String,
      val slug: String,
      var title: String? = null,
      var coverUrl: String? = null
    )

    val byUrl = linkedMapOf<String, MelonAcc>()
    for (m in anchorRegex.findAll(html)) {
      val href = normalizeUrl(m.groupValues[1].trim(), "https://mangamelon.com").trimEnd('/') + "/"
      if (
        href.contains("/chapter", true) ||
        href.contains("/genre/", true) ||
        href.contains("/tag/", true) ||
        href.contains("/author/", true) ||
        href.endsWith("/manga/") ||
        href.endsWith("/series/") ||
        href.endsWith("/comics/")
      ) continue

      val slug = href.trimEnd('/').substringAfterLast('/')
      val acc = byUrl.getOrPut(href) { MelonAcc(href, slug) }
      val attrs = m.groupValues[2]
      val inner = m.groupValues[3]

      if (acc.coverUrl == null) {
        acc.coverUrl = extractFirstImageUrl(inner, "https://mangamelon.com")
      }
      val titleAttr = Regex("""title=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)
      val innerText = decodeHtml(stripHtml(inner))
      val candidateTitle = (titleAttr ?: innerText).trim()
      if (candidateTitle.length >= 2 && !candidateTitle.startsWith("Chapter", true)) {
        if (acc.title == null) acc.title = candidateTitle
      }
    }

    return byUrl.values.take(maxResults).map { acc ->
      val title = acc.title ?: acc.slug.replace("-", " ").replaceFirstChar { it.uppercase() }
      MangaEntity(
        id = "melon-${acc.slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
        title = title,
        altTitle = "MangaMelon Free Web Catalog",
        author = "MangaMelon",
        artist = "Web Release",
        coverDrawableName = "cover_murim_blade",
        coverUrl = acc.coverUrl,
        sourceName = "MANGAMELON",
        sourceUrl = acc.href,
        synopsis = "Loaded live from MangaMelon. Open to stream chapters ad-free.",
        genres = "Action, Fantasy, Adventure, Webtoon",
        comicType = "MANHWA",
        status = "Ongoing",
        rating = 4.8f,
        views = "MangaMelon",
        totalChapters = 0
      )
    }
  }

  private suspend fun fetchMangaMelonChapters(manga: MangaEntity): List<ChapterEntity> {
    val rawUrl = manga.sourceUrl ?: return emptyList()
    val seriesUrl = deriveSeriesUrl(rawUrl)
    val seriesSlug = SourceParsers.slugFromSeriesUrl(seriesUrl)

    var best = emptyList<ChapterEntity>()
    val html = executeGet(seriesUrl) ?: ""
    if (html.isNotBlank()) {
      best = SourceParsers.pickBestChapterList(
        best,
        parseMadaraChapters(html, manga, "https://mangamelon.com", "MangaMelon", seriesSlug)
      )
    }

    // Never stop early at a single "Read First" / "Latest" teaser link — try Madara AJAX endpoints
    // whenever fewer than 10 chapters are present in the initial SSR HTML.
    if (best.size < 10) {
      val ajaxUrl = seriesUrl.trimEnd('/') + "/ajax/chapters/"
      val postHtml = executePostEmpty(ajaxUrl, refererUrl = seriesUrl)
      if (!postHtml.isNullOrBlank()) {
        best = SourceParsers.pickBestChapterList(
          best,
          parseMadaraChapters(postHtml, manga, "https://mangamelon.com", "MangaMelon", seriesSlug)
        )
      }
    }

    if (best.size < 10) {
      val postId = SourceParsers.extractWordPressPostId(html)
      if (postId != null) {
        val wpAjax = executePostForm(
          url = "https://mangamelon.com/wp-admin/admin-ajax.php",
          params = mapOf("action" to "manga_get_chapters", "manga" to postId),
          refererUrl = seriesUrl,
          useFastClient = false
        )
        if (wpAjax.isOk) {
          best = SourceParsers.pickBestChapterList(
            best,
            parseMadaraChapters(wpAjax.body!!, manga, "https://mangamelon.com", "MangaMelon", seriesSlug)
          )
        }
      }
    }

    if (best.size < 10) {
      val scraper = headlessScraper
      if (scraper != null) {
        val json = scraper.extractJson(
          url = seriesUrl,
          jsScript = SourceExtractionScripts.MELON_CHAPTERS_EXTRACT_JS,
          minReadyCheckJs = SourceExtractionScripts.MELON_CHAPTERS_READY_JS,
          timeoutMs = 20_000L,
          prepareJs = SourceExtractionScripts.MELON_CHAPTERS_PREPARE_JS,
          countJs = SourceExtractionScripts.MELON_CHAPTERS_COUNT_JS
        )
        if (!json.isNullOrBlank()) {
          val webChapters = parseExtractedChaptersPayload(json, manga, "MangaMelon", seriesSlug)
          best = SourceParsers.pickBestChapterList(best, webChapters)
        }
      }
    }

    return best.sortedBy { it.chapterNumber }
  }

  private fun isGenericReadButtonTitle(title: String): Boolean {
    val low = title.trim().lowercase(Locale.ROOT)
    return low.isBlank() || low in setOf(
      "read", "read first", "read last", "read now", "first", "last", "latest", "start reading", "continue"
    )
  }

  private fun isNonChapterUrl(url: String): Boolean {
    val low = url.lowercase(Locale.ROOT)
    return low.contains("/genre/") ||
      low.contains("/tag/") ||
      low.contains("/author/") ||
      low.contains("/artist/") ||
      low.contains("/login") ||
      low.contains("/register") ||
      low.contains("/comment") ||
      low.contains("/feed") ||
      low.contains("/wp-admin") ||
      low.endsWith(".jpg") ||
      low.endsWith(".jpeg") ||
      low.endsWith(".png") ||
      low.endsWith(".webp") ||
      low.endsWith(".gif") ||
      low.endsWith(".css") ||
      low.endsWith(".js")
  }

  internal fun normalizeChapterHref(rawHref: String, baseOrigin: String): String {
    val noFrag = rawHref.trim().substringBefore('#')
    val qIdx = noFrag.indexOf('?')
    val pathPart = if (qIdx >= 0) noFrag.substring(0, qIdx) else noFrag
    val queryPart = if (qIdx >= 0) noFrag.substring(qIdx + 1) else ""
    val keepQuery = queryPart.isNotBlank() &&
      Regex("""(?:^|&)(?:id|chapter|chap|ch|ep|episode|slug|c|num)=[^&]+""", RegexOption.IGNORE_CASE)
        .containsMatchIn(queryPart)
    val rebuilt = if (keepQuery) "${pathPart.trimEnd('/')}?$queryPart" else pathPart.trimEnd('/')
    return normalizeUrl(rebuilt, baseOrigin).trimEnd('/')
  }

  private fun appendEmbeddedJsonChapters(
    html: String,
    baseOrigin: String,
    seriesSlug: String,
    addCandidate: (rawHref: String, title: String) -> Unit
  ) {
    // Handles SSR frameworks (Next.js / Nuxt / Laravel / Alpine) that embed chapter arrays in <script> tags
    val unescaped = html
      .replace("""\/""", "/")
      .replace("""\"""", "\"")
    val objRegex = Regex(
      """\{[^{}]{0,420}?"(?:url|href|link|slug)"\s*:\s*"([^"]+)"[^{}]{0,420}?\}""",
      RegexOption.IGNORE_CASE
    )
    val altRegex = Regex(
      """\{[^{}]{0,420}?"(?:title|name|chapter_title|number|chapter_number|chap)"\s*:\s*(?:"([^"]*)"|(\d+(?:\.\d+)?))[^{}]{0,420}?"(?:url|href|link|slug)"\s*:\s*"([^"]+)"[^{}]{0,420}?\}""",
      RegexOption.IGNORE_CASE
    )
    val titleFieldRegex = Regex(
      """"(?:title|name|chapter_title|label)"\s*:\s*"([^"]{1,120})"""",
      RegexOption.IGNORE_CASE
    )
    val numFieldRegex = Regex(
      """"(?:chapter_number|chapter_num|number|chap)"\s*:\s*"?(\d+(?:\.\d+)?)"?""",
      RegexOption.IGNORE_CASE
    )
    val chaptersBlockRegex = Regex(
      """"chapters"\s*:\s*\[(.*?)\]""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    val blocks = chaptersBlockRegex.findAll(unescaped).map { it.groupValues[1] }.toList()
    if (blocks.isEmpty()) return

    val slugPrefix = seriesSlug.trim().trim('/')
    for (block in blocks) {
      var foundInBlock = 0
      for (m in altRegex.findAll(block)) {
        val rawUrl = m.groupValues[3].trim()
        val label = m.groupValues[1].ifBlank { m.groupValues[2].takeIf { it.isNotBlank() }?.let { "Chapter $it" }.orEmpty() }
        val resolved = resolveEmbeddedChapterUrl(rawUrl, baseOrigin, slugPrefix)
        if (resolved != null) {
          addCandidate(resolved, label)
          foundInBlock++
        }
      }
      if (foundInBlock == 0) {
        for (m in objRegex.findAll(block)) {
          val objText = m.value
          val rawUrl = m.groupValues[1].trim()
          val label = titleFieldRegex.find(objText)?.groupValues?.get(1)
            ?: numFieldRegex.find(objText)?.groupValues?.get(1)?.let { "Chapter $it" }
            ?: ""
          val resolved = resolveEmbeddedChapterUrl(rawUrl, baseOrigin, slugPrefix)
          if (resolved != null) {
            addCandidate(resolved, label)
          }
        }
      }
    }
  }

  private fun resolveEmbeddedChapterUrl(rawValue: String, baseOrigin: String, seriesSlug: String): String? {
    val value = rawValue.trim()
    if (value.isBlank() || value.startsWith("data:") || value.startsWith("javascript:")) return null
    val low = value.lowercase(Locale.ROOT)
    val looksLikeUrl = low.startsWith("http://") || low.startsWith("https://") || value.startsWith("/")
    return when {
      looksLikeUrl -> {
        if (low.contains("chapter") || low.contains("/ch-") || low.contains("/ch_") || low.contains("/ep-") || low.contains("/episode") ||
          (seriesSlug.isNotBlank() && SourceParsers.urlMatchesSeriesSlug(low, seriesSlug) && Regex("""/\d""").containsMatchIn(low))
        ) {
          value
        } else {
          null
        }
      }
      low.contains("chapter") || low.startsWith("ch-") || low.startsWith("ep-") -> {
        if (seriesSlug.isNotBlank() && !low.contains(seriesSlug.lowercase(Locale.ROOT))) {
          "$baseOrigin/manga/$seriesSlug/$value"
        } else {
          "$baseOrigin/chapter/$value"
        }
      }
      else -> null
    }
  }

  internal fun parseMadaraChapters(
    html: String,
    manga: MangaEntity,
    baseOrigin: String,
    sourceLabel: String,
    seriesSlug: String = ""
  ): List<ChapterEntity> {
    if (html.isBlank()) return emptyList()
    val effectiveSlug = seriesSlug.ifBlank { SourceParsers.slugFromSeriesUrl(manga.sourceUrl) }
    val chapterRegex = Regex(
      """<a[^>]+href=["']([^"']*?(?:chapters?|chap|ch[-_/]|episodes?|ep[-_/])[^"']*)["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    val rawPairs = mutableListOf<Pair<String, String>>()
    val seenUrls = mutableSetOf<String>()

    fun addCandidate(rawHref: String, innerHtml: String) {
      val trimmedHref = rawHref.trim()
      if (trimmedHref.isBlank() || trimmedHref.startsWith("#") || trimmedHref.startsWith("javascript:", true)) return
      val href = normalizeChapterHref(trimmedHref, baseOrigin)
      if (isNonChapterUrl(href) || href.equals(baseOrigin.trimEnd('/'), ignoreCase = true)) return
      if (manga.sourceUrl != null && href.equals(manga.sourceUrl.trimEnd('/'), ignoreCase = true)) return
      if (!seenUrls.add(href)) return
      val innerText = decodeHtml(stripHtml(innerHtml)).trim()
      val text = innerText.ifBlank { href.substringBefore('?').substringAfterLast('/') }
      rawPairs.add(href to text)
    }

    for (m in chapterRegex.findAll(html)) {
      addCandidate(m.groupValues[1], m.groupValues[2])
    }

    if (rawPairs.size < 10) {
      val optionRegex = Regex(
        """<option[^>]+value=["']([^"']+)["'][^>]*>(.*?)</option>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
      )
      for (m in optionRegex.findAll(html)) {
        val ov = m.groupValues[1].trim()
        val low = ov.lowercase(Locale.ROOT)
        if (low.contains("chapter") || low.contains("/ch-") || low.contains("/ch_") || low.contains("/ep-") || low.contains("/episode") ||
          (effectiveSlug.isNotBlank() && SourceParsers.urlMatchesSeriesSlug(low, effectiveSlug) && Regex("""/\d""").containsMatchIn(low))
        ) {
          addCandidate(ov, m.groupValues[2])
        }
      }
    }

    if (rawPairs.size < 10 && effectiveSlug.isNotBlank()) {
      val escapedSlug = Regex.escape(effectiveSlug)
      val slugNumRegex = Regex(
        """<a[^>]+href=["']([^"']*?/$escapedSlug/(\d[^"'#]*)/?)["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
      )
      for (m in slugNumRegex.findAll(html)) {
        addCandidate(m.groupValues[1], m.groupValues[3])
      }
    }

    if (rawPairs.size < 10) {
      appendEmbeddedJsonChapters(html, baseOrigin, effectiveSlug, ::addCandidate)
    }

    return buildNormalizedChapterList(rawPairs, manga, sourceLabel, effectiveSlug)
  }

  private fun buildNormalizedChapterList(
    rawPairs: List<Pair<String, String>>,
    manga: MangaEntity,
    releaseLabel: String,
    seriesSlug: String
  ): List<ChapterEntity> {
    if (rawPairs.isEmpty()) return emptyList()
    val effectiveSlug = seriesSlug.trim().ifBlank { SourceParsers.slugFromSeriesUrl(manga.sourceUrl) }
    val slugLower = effectiveSlug.lowercase(Locale.ROOT)
    val seriesUrlNorm = manga.sourceUrl?.substringBefore('#')?.trimEnd('/')?.lowercase(Locale.ROOT).orEmpty()

    val filteredSelf = rawPairs.filterNot { (url, _) ->
      seriesUrlNorm.isNotBlank() && url.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT) == seriesUrlNorm
    }.ifEmpty { rawPairs }

    val scoped = if (slugLower.length >= 3) {
      // Match both `/manga/<slug>/chapter-1` AND flat `/chapter/<slug>-chapter-1` URLs.
      val sameSeries = filteredSelf.filter { (url, _) ->
        SourceParsers.urlMatchesSeriesSlug(url, slugLower)
      }
      // Never let a single matching link (e.g. a "Read First" button) discard a much larger list
      // of valid chapter URLs such as opaque `/chapter/12345` links from the series page.
      if (sameSeries.size >= 2 || (sameSeries.isNotEmpty() && filteredSelf.size <= 2)) {
        sameSeries
      } else {
        filteredSelf
      }
    } else {
      filteredSelf
    }

    val parsedWithNums = scoped.map { (url, text) ->
      Triple(url, text, SourceParsers.extractChapterNumber(url, text))
    }
    val usedNumbers = parsedWithNums.mapNotNull { it.third }.toMutableSet()
    var nextFallback = 1
    val byNumber = linkedMapOf<Float, ChapterEntity>()

    for ((url, rawText, extractedNum) in parsedWithNums) {
      val chNum = extractedNum ?: run {
        while (nextFallback.toFloat() in usedNumbers) nextFallback++
        val assigned = nextFallback.toFloat()
        usedNumbers.add(assigned)
        nextFallback++
        assigned
      }
      val cleanedText = rawText.replace(Regex("""\s+"""), " ").trim()
      val displayTitle = when {
        cleanedText.isBlank() || isGenericReadButtonTitle(cleanedText) -> "Chapter ${formatChapterNum(chNum)}"
        cleanedText.length > 80 -> "Chapter ${formatChapterNum(chNum)}"
        else -> cleanedText
      }
      val candidate = ChapterEntity(
        id = "${manga.id}-ch-${url.hashCode().toUInt()}",
        mangaId = manga.id,
        chapterNumber = chNum,
        title = displayTitle,
        pageCount = 20,
        releaseDate = releaseLabel,
        sourceUrl = url
      )
      val existing = byNumber[chNum]
      if (existing == null || (isGenericReadButtonTitle(existing.title) && !isGenericReadButtonTitle(cleanedText))) {
        byNumber[chNum] = candidate
      }
    }
    return byNumber.values.sortedBy { it.chapterNumber }
  }

  private suspend fun fetchMangaMelonChapterPages(chapterUrl: String): List<String> {
    val html = executeGet(chapterUrl)
    if (!html.isNullOrBlank()) {
      val parsed = extractChapterImgsFromHtml(html, "https://mangamelon.com")
      if (parsed.isNotEmpty()) return parsed
    }

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = chapterUrl,
      jsScript = AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS,
      minReadyCheckJs = HeadlessWebScraper.CHAPTER_PAGES_READY_JS,
      timeoutMs = 15_000L
    ) ?: return emptyList()
    return extractPagesFromJsonPayload(json)
  }

  private suspend fun fetchGenericSeriesChapters(manga: MangaEntity): List<ChapterEntity> {
    val rawUrl = manga.sourceUrl ?: return emptyList()
    val seriesUrl = deriveSeriesUrl(rawUrl)
    val origin = Regex("""^(https?://[^/]+)""").find(seriesUrl)?.groupValues?.get(1) ?: ""

    val html = executeGet(seriesUrl)
    if (!html.isNullOrBlank()) {
      val parsed = parseMadaraChapters(html, manga, origin, manga.sourceName)
      if (parsed.isNotEmpty()) return parsed
    }

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = seriesUrl,
      jsScript = HeadlessWebScraper.MELON_CHAPTERS_EXTRACT_JS,
      minReadyCheckJs = HeadlessWebScraper.MELON_CHAPTERS_READY_JS,
      timeoutMs = 14_000L
    ) ?: return emptyList()
    return parseExtractedChaptersPayload(json, manga, manga.sourceName)
  }

  private suspend fun fetchGenericChapterPages(chapterUrl: String): List<String> {
    val origin = Regex("""^(https?://[^/]+)""").find(chapterUrl)?.groupValues?.get(1) ?: ""
    val html = executeGet(chapterUrl)
    if (!html.isNullOrBlank()) {
      val parsed = extractChapterImgsFromHtml(html, origin)
      if (parsed.isNotEmpty()) return parsed
    }
    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = chapterUrl,
      jsScript = AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS,
      minReadyCheckJs = HeadlessWebScraper.CHAPTER_PAGES_READY_JS,
      timeoutMs = 15_000L
    ) ?: return emptyList()
    return extractPagesFromJsonPayload(json)
  }

  private fun parseExtractedChaptersPayload(
    json: String,
    manga: MangaEntity,
    releaseLabel: String,
    seriesSlug: String = ""
  ): List<ChapterEntity> {
    return try {
      val obj = JSONObject(json)
      val arr = obj.optJSONArray("chapters") ?: return emptyList()
      val rawPairs = mutableListOf<Pair<String, String>>()
      val seenUrls = mutableSetOf<String>()
      for (i in 0 until arr.length()) {
        val chObj = arr.optJSONObject(i) ?: continue
        val rawUrl = optNonNullString(chObj, "url")
        if (rawUrl.isBlank()) continue
        val url = normalizeChapterHref(rawUrl, "")
        if (url.isBlank() || isNonChapterUrl(url) || !seenUrls.add(url)) continue
        val rawTitle = optNonNullString(chObj, "title")
        rawPairs.add(url to rawTitle)
      }
      buildNormalizedChapterList(rawPairs, manga, releaseLabel, seriesSlug)
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun extractPagesFromJsonPayload(json: String): List<String> {
    return try {
      val obj = JSONObject(json)
      val arr = obj.optJSONArray("pages") ?: return emptyList()
      val out = mutableListOf<String>()
      for (i in 0 until arr.length()) {
        val s = arr.optString(i).trim()
        if (s.isNotBlank()) out.add(s)
      }
      out
    } catch (_: Exception) {
      emptyList()
    }
  }

  // =========================================================================
  // HTTP & HTML Helper Utilities
  // =========================================================================

  private fun executeGet(
    url: String,
    accept: String? = null,
    fastFail: Boolean = false,
    useMangaDexClient: Boolean = false
  ): String? {
    val res = executeGetDetailed(url, accept, fastFail, useMangaDexClient)
    return if (res.isOk && (res.statusCode in 200..299)) res.body else null
  }

  private fun executeGetDetailed(
    url: String,
    accept: String? = null,
    fastFail: Boolean = false,
    useMangaDexClient: Boolean = false
  ): HttpGetResult {
    return try {
      val builder = Request.Builder().url(url).get()
      if (!accept.isNullOrBlank()) {
        builder.header("Accept", accept)
      }
      val callClient = when {
        useMangaDexClient -> mangaDexClient
        fastFail -> fastCatalogClient
        else -> client
      }
      callClient.newCall(builder.build()).execute().use { resp ->
        val body = resp.body?.string()
        val finalUrl = resp.request.url.toString()
        val isCf = SourceParsers.isChallengeHtml(body, resp.code)
        if (!resp.isSuccessful) {
          HttpGetResult(
            body = if (!isCf && body != null && body.trimStart().startsWith("{")) body else null,
            statusCode = resp.code,
            finalUrl = finalUrl,
            challengeDetected = isCf,
            errorMessage = if (isCf) "Cloudflare challenge (HTTP ${resp.code})" else "HTTP ${resp.code}"
          )
        } else if (isCf) {
          HttpGetResult(
            body = null,
            statusCode = resp.code,
            finalUrl = finalUrl,
            challengeDetected = true,
            errorMessage = "Cloudflare challenge"
          )
        } else {
          HttpGetResult(
            body = body,
            statusCode = resp.code,
            finalUrl = finalUrl
          )
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "GET failed for $url: ${e.message}")
      HttpGetResult(
        finalUrl = url,
        errorMessage = e.javaClass.simpleName + (e.message?.let { ": ${it.take(80)}" } ?: "")
      )
    }
  }

  private fun originOf(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return Regex("""^(https?://[^/]+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)
  }

  private fun executePostForm(
    url: String,
    params: Map<String, String>,
    refererUrl: String? = null,
    useFastClient: Boolean = true
  ): HttpGetResult {
    return try {
      val formBuilder = FormBody.Builder()
      params.forEach { (k, v) -> formBuilder.add(k, v) }
      val reqBuilder = Request.Builder()
        .url(url)
        .header("X-Requested-With", "XMLHttpRequest")
        .header("Accept", "application/json, text/html, text/javascript, */*; q=0.01")
      if (!refererUrl.isNullOrBlank()) {
        reqBuilder.header("Referer", refererUrl)
        originOf(refererUrl)?.let { reqBuilder.header("Origin", it) }
      }
      val callClient = if (useFastClient) fastCatalogClient else client
      callClient.newCall(reqBuilder.post(formBuilder.build()).build()).execute().use { resp ->
        val body = resp.body?.string()
        val isCf = SourceParsers.isChallengeHtml(body, resp.code)
        HttpGetResult(
          body = if (resp.isSuccessful && !isCf) body else null,
          statusCode = resp.code,
          finalUrl = resp.request.url.toString(),
          challengeDetected = isCf,
          errorMessage = when {
            isCf -> "Cloudflare challenge (HTTP ${resp.code})"
            !resp.isSuccessful -> "HTTP ${resp.code}"
            else -> null
          }
        )
      }
    } catch (e: Exception) {
      HttpGetResult(finalUrl = url, errorMessage = e.message?.take(80))
    }
  }

  private fun diagnosticFromHttp(
    source: OnlineSource,
    http: HttpGetResult,
    extraDetail: String = ""
  ): SourceDiagnostic {
    val state = when {
      http.challengeDetected -> SourceFetchState.NEEDS_VERIFICATION
      http.statusCode != null && http.statusCode in 200..299 -> SourceFetchState.EMPTY
      else -> SourceFetchState.ERROR
    }
    val summary = when {
      http.challengeDetected -> "Verification required (HTTP ${http.statusCode ?: "?"})"
      !http.errorMessage.isNullOrBlank() -> http.errorMessage
      else -> "0 titles parsed"
    }
    return SourceDiagnostic(
      source = source,
      state = state,
      method = if (source == OnlineSource.MANGADEX) SourceFetchMethod.HTTP_API else SourceFetchMethod.HTTP_HTML,
      itemCount = 0,
      httpStatus = http.statusCode,
      finalUrl = http.finalUrl,
      summary = summary,
      debugDetail = extraDetail
    )
  }

  private fun diagnosticFromWeb(
    source: OnlineSource,
    web: WebExtractionResult,
    extraDetail: String = ""
  ): SourceDiagnostic {
    val state = when {
      web.challengeDetected -> SourceFetchState.NEEDS_VERIFICATION
      web.rendererCrashed || web.timedOut -> SourceFetchState.ERROR
      web.httpStatus != null && web.httpStatus >= 400 -> SourceFetchState.ERROR
      else -> SourceFetchState.EMPTY
    }
    val counts = if (web.linkCount > 0 || web.imageCount > 0) {
      " (${web.linkCount} links, ${web.imageCount} imgs)"
    } else ""
    val summary = when {
      web.challengeDetected -> "Cloudflare check required"
      web.rendererCrashed -> "Browser renderer restarted"
      web.timedOut -> "Timed out loading page"
      !web.errorReason.isNullOrBlank() -> web.errorReason
      else -> "0 titles matched$counts"
    }
    val detailParts = buildList {
      if (extraDetail.isNotBlank()) add(extraDetail)
      add("links=${web.linkCount} imgs=${web.imageCount} text=${web.textLength}")
      if (web.sampleLinks.isNotBlank()) add("hrefs=[${web.sampleLinks}]")
    }
    return SourceDiagnostic(
      source = source,
      state = state,
      method = SourceFetchMethod.WEBVIEW_DOM,
      itemCount = 0,
      httpStatus = web.httpStatus,
      finalUrl = web.finalUrl,
      pageTitle = web.pageTitle,
      summary = summary,
      debugDetail = detailParts.joinToString(" | ")
    )
  }

  private fun executePostEmpty(url: String, refererUrl: String? = null): String? {
    return try {
      val reqBuilder = Request.Builder()
        .url(url)
        .header("X-Requested-With", "XMLHttpRequest")
        .header("Accept", "text/html, */*; q=0.01")
      if (!refererUrl.isNullOrBlank()) {
        reqBuilder.header("Referer", refererUrl)
        originOf(refererUrl)?.let { reqBuilder.header("Origin", it) }
      }
      val req = reqBuilder
        .post("".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
        .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        val body = resp.body?.string()
        if (SourceParsers.isChallengeHtml(body, resp.code)) null else body
      }
    } catch (e: Exception) {
      null
    }
  }

  private fun optNonNullString(obj: JSONObject?, key: String): String {
    if (obj == null || obj.isNull(key)) return ""
    val raw = obj.optString(key, "").trim()
    return if (raw.equals("null", ignoreCase = true)) "" else raw
  }

  private fun jsonObjectToStringMap(obj: JSONObject?): Map<String, String> {
    if (obj == null) return emptyMap()
    val out = LinkedHashMap<String, String>()
    val keys = obj.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      val v = optNonNullString(obj, k)
      if (v.isNotBlank()) out[k.lowercase(Locale.ROOT)] = v
    }
    return out
  }

  private fun extractLocalizedString(obj: JSONObject?): String? {
    if (obj == null) return null
    val map = jsonObjectToStringMap(obj)
    return map["en"] ?: map["en-us"] ?: map["en-gb"] ?: map["ja-ro"] ?: map["ko-ro"] ?: map.values.firstOrNull()
  }

  private fun isUiOrJunkImage(url: String): Boolean {
    val lower = url.lowercase(Locale.ROOT)
    return lower.isBlank() ||
      lower.startsWith("data:") ||
      lower.contains("logo") ||
      lower.contains("avatar") ||
      lower.contains("icon") ||
      lower.contains("banner") ||
      lower.contains("discord") ||
      lower.contains("paypal") ||
      lower.contains("ko-fi") ||
      lower.contains("patreon") ||
      lower.contains("adserver") ||
      lower.contains("spinner") ||
      lower.contains("blank.gif") ||
      lower.contains("spacer.") ||
      lower.endsWith(".svg")
  }

  /**
   * Extracts image URL in strict attribute priority order (data-src before src)
   * so lazy-loaded <img> tags with src="data:image/gif..." + data-src="https://..." work reliably.
   */
  private fun extractBestImgUrlFromTag(imgTag: String, baseOrigin: String): String? {
    val prioritizedAttrs = listOf("data-src", "data-lazy-src", "data-original", "data-cfsrc", "srcset", "data-srcset", "src")
    var squareFallback: String? = null
    for (attr in prioritizedAttrs) {
      val match = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(imgTag) ?: continue
      val rawVal = match.groupValues[1].trim()
      val candidate = if (attr.contains("srcset", true)) {
        pickBestSrcsetUrl(rawVal).orEmpty()
      } else {
        rawVal
      }
      if (candidate.isBlank() || candidate.startsWith("data:", true)) continue
      val normalized = normalizeUrl(candidate, baseOrigin)
      if (!isUiOrJunkImage(normalized)) {
        if (isSquareDimensionThumb(normalized)) {
          if (squareFallback == null) squareFallback = normalized
          continue
        }
        return normalized
      }
    }
    return squareFallback
  }

  private fun extractFirstImageUrl(htmlSnippet: String, baseOrigin: String): String? {
    val imgTagRegex = Regex("""<img[^>]+>""", RegexOption.IGNORE_CASE)
    for (m in imgTagRegex.findAll(htmlSnippet)) {
      val found = extractBestImgUrlFromTag(m.value, baseOrigin)
      if (found != null) return found
    }
    // Fallback if snippet is raw attributes without <img> wrapper
    val fallback = extractBestImgUrlFromTag(htmlSnippet, baseOrigin)
    if (fallback != null) return fallback
    return null
  }

  private fun extractChapterImgsFromHtml(html: String, baseOrigin: String): List<String> {
    val pages = linkedSetOf<String>()
    val readingBlock = Regex(
      """<div[^>]+(?:reading-content|readerarea|chapter-content|entry-content)[^>]*>(.*?)</div>\s*</div>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    ).find(html)?.groupValues?.get(1) ?: html

    val imgTagRegex = Regex("""<img[^>]+>""", RegexOption.IGNORE_CASE)
    for (imgMatch in imgTagRegex.findAll(readingBlock)) {
      val url = extractBestImgUrlFromTag(imgMatch.value, baseOrigin) ?: continue
      if (!url.endsWith(".gif", ignoreCase = true) && !isUiOrJunkImage(url)) {
        pages.add(url)
      }
    }
    return pages.toList()
  }

  private fun normalizeUrl(raw: String, baseOrigin: String): String {
    return when {
      raw.startsWith("http://") || raw.startsWith("https://") -> raw
      raw.startsWith("//") -> "https:$raw"
      raw.startsWith("/") -> "${baseOrigin.trimEnd('/')}$raw"
      else -> "${baseOrigin.trimEnd('/')}/$raw"
    }
  }

  private fun extractBestTitleFromHtml(html: String, fallbackSlug: String): String {
    val altMatch = Regex("""alt=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
    val noiseSet = setOf(
      "ongoing", "completed", "hiatus", "dropped", "manhwa", "manga", "manhua",
      "comic", "new", "hot", "top", "update", "series", "read"
    )
    val stripped = decodeHtml(stripHtml(html))
      .lines()
      .map { it.trim() }
      .firstOrNull { line ->
        val lower = line.lowercase()
        line.length in 3..90 &&
          lower !in noiseSet &&
          !line.startsWith("Chapter", true) &&
          !lower.endsWith("ago") &&
          !line.all { ch -> ch.isDigit() || ch == '.' || ch == '★' || ch == ' ' }
      }

    return (stripped ?: altMatch?.groupValues?.get(1) ?: fallbackSlug.replace("-", " "))
      .trim()
      .replace(Regex("""\s+"""), " ")
  }

  private fun stripHtml(input: String): String {
    return input.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()
  }

  private fun decodeHtml(input: String): String {
    return input
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#039;", "'")
      .replace("&apos;", "'")
      .replace("&#8217;", "'")
      .replace("&#8211;", "-")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
  }

  private fun formatChapterNum(num: Float): String {
    return if (num % 1f == 0f) num.toInt().toString() else num.toString()
  }

  private suspend fun fetchExternalAliasHints(
    query: String,
    includeMangaDex: Boolean = true
  ): List<MangaEntity> = coroutineScope {
    val trimmed = query.trim()
    if (trimmed.length < 2) return@coroutineScope emptyList()

    val anilistDef = async {
      runCatching { fetchAniListAliasStubs(trimmed) }.getOrDefault(emptyList())
    }
    val kitsuDef = async {
      runCatching { fetchKitsuAliasStubs(trimmed) }.getOrDefault(emptyList())
    }
    val dexDef = async {
      if (includeMangaDex) {
        withTimeoutOrNull(3_000L) {
          runCatching { fetchMangaDexCatalog(1, trimmed, "ALL", allowHeadless = false) }.getOrDefault(emptyList())
        } ?: emptyList()
      } else emptyList()
    }

    (anilistDef.await() + kitsuDef.await() + dexDef.await())
  }

  private fun fetchAniListAliasStubs(query: String): List<MangaEntity> {
    return try {
      val graphql = """
        query (${'$'}s: String) {
          Page(page: 1, perPage: 5) {
            media(search: ${'$'}s, type: MANGA, sort: POPULARITY_DESC) {
              id
              title { romaji english native }
              synonyms
              description(asHtml: false)
              genres
            }
          }
        }
      """.trimIndent()
      val payload = JSONObject()
        .put("query", graphql)
        .put("variables", JSONObject().put("s", query))
        .toString()

      val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
      val req = Request.Builder()
        .url("https://graphql.anilist.co")
        .header("Accept", "application/json")
        .post(body)
        .build()

      val respBody = client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        resp.body?.string()
      } ?: return emptyList()

      val mediaArr = JSONObject(respBody)
        .optJSONObject("data")
        ?.optJSONObject("Page")
        ?.optJSONArray("media") ?: return emptyList()

      val out = mutableListOf<MangaEntity>()
      for (i in 0 until mediaArr.length()) {
        val m = mediaArr.optJSONObject(i) ?: continue
        val titleObj = m.optJSONObject("title")
        val en = titleObj?.optString("english")?.trim().orEmpty()
        val romaji = titleObj?.optString("romaji")?.trim().orEmpty()
        val native = titleObj?.optString("native")?.trim().orEmpty()
        val mainTitle = en.ifBlank { romaji }.ifBlank { native }
        if (mainTitle.isBlank()) continue

        val alts = mutableListOf<String>()
        if (en.isNotBlank() && !en.equals(mainTitle, true)) alts.add(en)
        if (romaji.isNotBlank() && !romaji.equals(mainTitle, true)) alts.add(romaji)
        if (native.isNotBlank() && !native.equals(mainTitle, true)) alts.add(native)
        val synArr = m.optJSONArray("synonyms")
        if (synArr != null) {
          for (s in 0 until minOf(synArr.length(), 10)) {
            val syn = synArr.optString(s).trim()
            if (syn.isNotBlank() && !syn.equals(mainTitle, true)) alts.add(syn)
          }
        }
        val desc = decodeHtml(stripHtml(m.optString("description"))).take(900)
        val genresArr = m.optJSONArray("genres")
        val gList = mutableListOf<String>()
        if (genresArr != null) {
          for (g in 0 until minOf(genresArr.length(), 4)) {
            val gv = genresArr.optString(g).trim()
            if (gv.isNotBlank()) gList.add(gv)
          }
        }

        out.add(
          MangaEntity(
            id = "alias-al-${m.optInt("id")}",
            title = mainTitle,
            altTitle = alts.distinct().joinToString(" • "),
            author = "",
            artist = "",
            coverDrawableName = "cover_shadow_hunter",
            sourceName = "ALIAS_META",
            synopsis = desc,
            genres = gList.joinToString(", "),
            comicType = "MANHWA",
            status = "Ongoing",
            rating = 4.5f,
            views = ""
          )
        )
      }
      out
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun fetchKitsuAliasStubs(query: String): List<MangaEntity> {
    return try {
      val url = "https://kitsu.io/api/edge/manga?filter[text]=${URLEncoder.encode(query, "UTF-8")}&page[limit]=5"
      val body = executeGet(url, accept = "application/vnd.api+json") ?: return emptyList()
      val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
      val out = mutableListOf<MangaEntity>()
      for (i in 0 until data.length()) {
        val item = data.optJSONObject(i) ?: continue
        val attrs = item.optJSONObject("attributes") ?: continue
        val canonical = attrs.optString("canonicalTitle").trim()
        val titlesObj = attrs.optJSONObject("titles")
        val en = titlesObj?.optString("en")?.trim().orEmpty()
        val enUs = titlesObj?.optString("en_us")?.trim().orEmpty()
        val enJp = titlesObj?.optString("en_jp")?.trim().orEmpty()
        val mainTitle = canonical.ifBlank { en }.ifBlank { enUs }.ifBlank { enJp }
        if (mainTitle.isBlank()) continue

        val alts = mutableListOf<String>()
        listOf(en, enUs, enJp).forEach { candidate ->
          if (candidate.isNotBlank() && !candidate.equals(mainTitle, true)) alts.add(candidate)
        }
        val abbr = attrs.optJSONArray("abbreviatedTitles")
        if (abbr != null) {
          for (a in 0 until minOf(abbr.length(), 8)) {
            val ab = abbr.optString(a).trim()
            if (ab.isNotBlank() && !ab.equals(mainTitle, true)) alts.add(ab)
          }
        }
        val synopsis = attrs.optString("synopsis").trim().take(900)
        out.add(
          MangaEntity(
            id = "alias-kitsu-${item.optString("id")}",
            title = mainTitle,
            altTitle = alts.distinct().joinToString(" • "),
            author = "",
            artist = "",
            coverDrawableName = "cover_shadow_hunter",
            sourceName = "ALIAS_META",
            synopsis = synopsis,
            genres = "",
            comicType = "MANHWA",
            status = "Ongoing",
            rating = 4.5f,
            views = ""
          )
        )
      }
      out
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun extractSearchAliases(candidates: List<MangaEntity>, originalQuery: String): List<String> {
    val qCompact = normalizeSearchText(originalQuery)
    val out = linkedSetOf<String>()
    for (item in candidates) {
      val names = listOf(item.title) + item.altTitle.split(Regex("[•|,;/]")).map { it.trim() }
      for (name in names) {
        if (name.length < 3 || isBoilerplateAltText(name)) continue
        val latinRatio = name.count { it in 'a'..'z' || it in 'A'..'Z' || it == ' ' }.toFloat() / name.length
        if (latinRatio < 0.6f) continue
        val norm = normalizeSearchText(name)
        if (norm.length >= 4 && norm != qCompact) {
          out.add(name.trim())
        }
      }
    }
    return out.toList()
  }

  private fun rankByQueryIfNeeded(list: List<MangaEntity>, query: String): List<MangaEntity> {
    if (query.isBlank()) return list
    return list.sortedByDescending { scoreSearchMatch(it, query) }
  }

  companion object {
    private const val TAG = "OnlineMangaService"

    private val SEARCH_STOP_WORDS = setOf(
      "the", "of", "a", "an", "in", "to", "and", "for", "with", "on", "is", "by", "from", "at"
    )

    private val BOILERPLATE_ALT_PARTS = setOf(
      "asuracomic live",
      "asura scans live",
      "asura scans",
      "korean manhwa",
      "mangamelon live",
      "anime-planet live",
      "anime-planet",
      "mangapill live",
      "weebcentral live",
      "mangadex live",
      "webtoon",
      "ongoing",
      "completed"
    )

    fun isBoilerplateAltText(text: String): Boolean {
      val lower = text.trim().lowercase(Locale.ROOT)
      return lower.isBlank() ||
        lower in BOILERPLATE_ALT_PARTS ||
        lower.startsWith("asuracomic live") ||
        lower.startsWith("asura scans") ||
        lower.startsWith("mangamelon live") ||
        lower.startsWith("anime-planet live") ||
        lower.startsWith("mangadex live") ||
        lower.startsWith("live from ") ||
        lower.startsWith("bookmarked from ")
    }

    fun isBoilerplateSynopsis(synopsis: String): Boolean {
      val lower = synopsis.trim().lowercase(Locale.ROOT)
      return lower.isBlank() ||
        lower.startsWith("loaded live from") ||
        lower.startsWith("live comic loaded from") ||
        lower.startsWith("live comic from") ||
        lower.startsWith("saved from kuromanga")
    }

    fun normalizeSearchText(raw: String): String {
      return raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
    }

    fun normalizeCoreTitleKey(raw: String): String {
      val words = raw.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() && it !in SEARCH_STOP_WORDS }
      return words.joinToString("")
    }

    fun extractNormalizedTitleKeys(manga: MangaEntity): Set<String> {
      val keys = linkedSetOf<String>()
      fun addCandidate(raw: String) {
        if (isBoilerplateAltText(raw)) return
        val full = normalizeSearchText(raw)
        if (full.length >= 4) keys.add(full)
        val core = normalizeCoreTitleKey(raw)
        if (core.length >= 8) keys.add(core)
      }
      addCandidate(manga.title)
      manga.altTitle.split(Regex("[•|,;/]")).forEach { part ->
        addCandidate(part.trim())
      }
      return keys
    }

    /**
     * Merges cross-site duplicates and alternate-title equivalents (e.g. AsuraComic's
     * "Return of the Blossoming Blade" + MangaMelon/MangaDex's "Return of the Mount Hua Sect")
     * into ONE unified comic result enriched with combined alt-titles and synopsis.
     */
    fun consolidateUnifiedResults(list: List<MangaEntity>): List<MangaEntity> {
      if (list.size <= 1) return list
      val n = list.size
      val parent = IntArray(n) { it }
      fun find(x: Int): Int {
        var cur = x
        while (parent[cur] != cur) {
          parent[cur] = parent[parent[cur]]
          cur = parent[cur]
        }
        return cur
      }
      fun union(a: Int, b: Int) {
        val ra = find(a)
        val rb = find(b)
        if (ra != rb) parent[rb] = ra
      }

      val keyOwner = HashMap<String, Int>(n * 4)
      for (i in 0 until n) {
        val keys = extractNormalizedTitleKeys(list[i])
        for (k in keys) {
          val prev = keyOwner[k]
          if (prev == null) {
            keyOwner[k] = i
          } else {
            union(prev, i)
          }
        }
      }

      val clusters = linkedMapOf<Int, MutableList<MangaEntity>>()
      for (i in 0 until n) {
        clusters.getOrPut(find(i)) { mutableListOf() }.add(list[i])
      }

      return clusters.values.map { group ->
        if (group.size == 1) return@map group.first()

        val winner = group.maxWith(
          compareBy<MangaEntity> { sourcePriority(it.sourceName) }
            .thenBy { !it.coverUrl.isNullOrBlank() }
            .thenBy { if (isBoilerplateSynopsis(it.synopsis)) 0 else it.synopsis.length }
            .thenBy { it.rating }
        )

        val winnerTitleNorm = normalizeSearchText(winner.title)
        val mergedAlts = linkedSetOf<String>()
        for (member in group) {
          if (normalizeSearchText(member.title) != winnerTitleNorm && member.title.isNotBlank()) {
            mergedAlts.add(member.title.trim())
          }
          member.altTitle.split(Regex("[•|,;/]")).forEach { part ->
            val clean = part.trim()
            if (clean.isNotBlank() && !isBoilerplateAltText(clean) && normalizeSearchText(clean) != winnerTitleNorm) {
              mergedAlts.add(clean)
            }
          }
        }

        val bestSynopsis = group
          .filterNot { isBoilerplateSynopsis(it.synopsis) }
          .maxByOrNull { it.synopsis.length }
          ?.synopsis ?: winner.synopsis

        val bestCover = winner.coverUrl ?: group.firstNotNullOfOrNull { it.coverUrl }

        val bestGenres = group
          .filter { it.genres.isNotBlank() && !it.genres.equals("Action, Fantasy, Manhwa, Progression", true) }
          .maxByOrNull { it.genres.length }
          ?.genres ?: winner.genres

        val bestRating = group.maxOf { it.rating }

        winner.copy(
          altTitle = mergedAlts.take(10).joinToString(" • ").ifBlank { winner.altTitle },
          synopsis = bestSynopsis,
          coverUrl = bestCover,
          genres = bestGenres,
          rating = bestRating
        )
      }
    }

    fun scoreSearchMatch(manga: MangaEntity, query: String): Int {
      val q = query.trim().lowercase(Locale.ROOT)
      if (q.isEmpty()) return 0
      val titleLower = manga.title.lowercase(Locale.ROOT)
      val altLower = manga.altTitle.split(Regex("[•|,;/]"))
        .map { it.trim() }
        .filter { it.isNotBlank() && !isBoilerplateAltText(it) }
        .joinToString(" ")
        .lowercase(Locale.ROOT)
      val synopsisLower = if (isBoilerplateSynopsis(manga.synopsis)) "" else manga.synopsis.lowercase(Locale.ROOT)
      val authorClean = manga.author.trim().takeUnless {
        it.lowercase(Locale.ROOT) in setOf("asura scans", "mangamelon", "anime-planet", "mangapill", "weebcentral", "mangadex creator", "author")
      }.orEmpty()
      val metaLower = "${manga.genres} $authorClean".lowercase(Locale.ROOT)

      val qCompact = normalizeSearchText(q)
      val titleCompact = normalizeSearchText(manga.title)
      val altCompact = normalizeSearchText(altLower)

      val meaningfulTokens = q.split(Regex("\\s+"))
        .map { it.trim() }
        .filter { it.length >= 2 && it !in SEARCH_STOP_WORDS }
        .ifEmpty { q.split(Regex("\\s+")).filter { it.length >= 2 } }

      var score = when {
        titleLower == q || titleCompact == qCompact -> 1000
        titleLower.startsWith(q) || titleCompact.startsWith(qCompact) -> 800
        titleLower.contains(q) || titleCompact.contains(qCompact) -> 650
        altLower.contains(q) || altCompact.contains(qCompact) -> 550
        meaningfulTokens.isNotEmpty() && meaningfulTokens.all { titleLower.contains(it) || altLower.contains(it) } -> 480
        synopsisLower.contains(q) -> 420
        meaningfulTokens.isNotEmpty() && meaningfulTokens.all {
          titleLower.contains(it) || altLower.contains(it) || synopsisLower.contains(it)
        } -> 320
        metaLower.contains(q) -> 240
        meaningfulTokens.size >= 3 && meaningfulTokens.count {
          titleLower.contains(it) || altLower.contains(it) || synopsisLower.contains(it)
        } >= (meaningfulTokens.size * 2 + 2) / 3 -> 180
        meaningfulTokens.size == 1 && (
          titleLower.contains(meaningfulTokens.first()) ||
            altLower.contains(meaningfulTokens.first()) ||
            synopsisLower.contains(meaningfulTokens.first())
          ) -> 180
        else -> 0
      }

      if (score > 0) {
        score += when (manga.sourceName.uppercase()) {
          "ASURA" -> 45
          "MANGAMELON" -> 40
          "ANIMEPLANET" -> 25
          "MANGAPILL" -> 25
          "WEEBCENTRAL" -> 20
          "MANGADEX" -> 10
          else -> 0
        }
      }
      return score
    }

    fun sourcePriority(sourceName: String): Int {
      return when (sourceName.uppercase()) {
        "ASURA" -> 5
        "MANGAMELON" -> 4
        "ANIMEPLANET" -> 3
        "MANGAPILL" -> 3
        "WEEBCENTRAL" -> 2
        "MANGADEX" -> 1
        "ALIAS_META" -> -1
        else -> 0
      }
    }

    fun matchesSearchQuery(manga: MangaEntity, query: String): Boolean {
      return scoreSearchMatch(manga, query) >= 180
    }

    private val squareThumbRegex = Regex("""-(\d+)x\1(?=\.[a-z0-9]+(?:$|[?#]))""", RegexOption.IGNORE_CASE)
    private val srcsetDescriptorRegex = Regex("""^(\d+(?:\.\d+)?)(w|x)$""", RegexOption.IGNORE_CASE)

    internal fun isSquareDimensionThumb(url: String): Boolean = squareThumbRegex.containsMatchIn(url)

    internal fun pickBestSrcsetUrl(srcset: String): String? {
      if (srcset.isBlank()) return null
      val candidates = srcset.split(",").mapNotNull { rawEntry ->
        val tokens = rawEntry.trim().split(Regex("\\s+"))
        val url = tokens.firstOrNull()?.trim().orEmpty()
        if (url.isBlank() || url.startsWith("data:", ignoreCase = true)) return@mapNotNull null
        val descriptor = tokens.getOrNull(1)?.trim().orEmpty()
        val score = srcsetDescriptorRegex.matchEntire(descriptor)?.let { m ->
          val value = m.groupValues[1].toFloatOrNull() ?: 100f
          if (m.groupValues[2].equals("x", ignoreCase = true)) value * 1000f else value
        } ?: 100f
        url to score
      }
      if (candidates.isEmpty()) return null
      val pool = candidates.filterNot { isSquareDimensionThumb(it.first) }.ifEmpty { candidates }
      return pool.maxByOrNull { it.second }?.first
    }

    fun mangaMelonCatalogUrls(page: Int, query: String): List<String> {
      val trimmed = query.trim()
      val safePage = page.coerceAtLeast(1)
      return if (trimmed.isNotBlank()) {
        val enc = URLEncoder.encode(trimmed, "UTF-8")
        listOf(
          "https://mangamelon.com/search?q=$enc",
          "https://mangamelon.com/search?keyword=$enc",
          "https://mangamelon.com/search?s=$enc",
          "https://mangamelon.com/?s=$enc&post_type=wp-manga"
        )
      } else if (safePage == 1) {
        listOf(
          "https://mangamelon.com/search",
          "https://mangamelon.com/search?page=1",
          "https://mangamelon.com/",
          "https://mangamelon.com/manga/"
        )
      } else {
        listOf(
          "https://mangamelon.com/search?page=$safePage",
          "https://mangamelon.com/manga/page/$safePage/"
        )
      }
    }

    fun parseAnimePlanetCatalogHtml(html: String): List<MangaEntity> {
      val skipSlugs = setOf(
        "all", "read-online", "top-manga", "tags", "recommendations",
        "reviews", "characters", "people", "magazines", "publishers", "news"
      )
      val cardRegex = Regex(
        """<li[^>]+class=["'][^"']*\bcard\b[^"']*["'][^>]*>(.*?)</li>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
      )
      val hrefRegex = Regex(
        """<a[^>]+href=["'](?:https?://(?:www\.)?anime-planet\.com)?/manga/([^"'/?#]+)[^"']*["']([^>]*)>(.*?)</a>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
      )
      val titleTagRegex = Regex(
        """<h3[^>]*>(.*?)</h3>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
      )
      val titleAttrRegex = Regex("""title=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
      val dataSrcRegex = Regex("""data-src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
      val srcRegex = Regex("""\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
      val ratingRegex = Regex("""(\d+(?:\.\d+)?)\s*(?:/\s*5|out of 5)""", RegexOption.IGNORE_CASE)

      val results = linkedMapOf<String, MangaEntity>()

      fun cleanHtmlText(raw: String): String = raw
        .replace(Regex("<[^>]*>"), " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&#8217;", "'")
        .replace(Regex("\\s+"), " ")
        .trim()

      fun resolveCover(block: String): String? {
        val raw = dataSrcRegex.find(block)?.groupValues?.getOrNull(1)?.trim()
          ?: srcRegex.find(block)?.groupValues?.getOrNull(1)?.trim()
          ?: return null
        if (raw.isBlank() || raw.startsWith("data:", ignoreCase = true)) return null
        return when {
          raw.startsWith("http://") || raw.startsWith("https://") -> raw
          raw.startsWith("//") -> "https:$raw"
          raw.startsWith("/") -> "https://www.anime-planet.com$raw"
          else -> "https://www.anime-planet.com/$raw"
        }
      }

      val blocks = cardRegex.findAll(html).map { it.groupValues[1] }.toList()
      val searchBlocks = if (blocks.isNotEmpty()) blocks else listOf(html)

      for (block in searchBlocks) {
        for (m in hrefRegex.findAll(block)) {
          val slug = m.groupValues[1].trim()
          val slugLower = slug.lowercase(Locale.ROOT)
          if (slug.isBlank() || slugLower in skipSlugs) continue
          val key = "ap-${slugLower.take(40).replace(Regex("[^a-z0-9_-]"), "-")}"
          if (results.containsKey(key)) continue

          val attrs = m.groupValues[2]
          val inner = m.groupValues[3]
          val titleFromHeading = titleTagRegex.find(block)?.groupValues?.getOrNull(1)?.let(::cleanHtmlText)
          val titleFromAttr = titleAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.let(::cleanHtmlText)
          val titleFromInner = cleanHtmlText(inner)
          val title = listOfNotNull(titleFromHeading, titleFromAttr, titleFromInner)
            .firstOrNull { it.length >= 2 }
            ?: slug.replace("-", " ").split(" ").joinToString(" ") { w ->
              w.replaceFirstChar { it.uppercase() }
            }

          val coverUrl = resolveCover(inner) ?: resolveCover(block)
          val parsedRating = ratingRegex.find(block)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            ?.coerceIn(0f, 5f) ?: 4.5f
          val inferredType = when {
            title.contains("Manhwa", true) || block.contains("manhwa", true) -> "MANHWA"
            title.contains("Manhua", true) || block.contains("manhua", true) -> "MANHUA"
            else -> "MANGA"
          }

          results[key] = MangaEntity(
            id = key,
            title = title,
            altTitle = "Anime-Planet Live",
            author = "Anime-Planet",
            artist = "Anime-Planet",
            coverDrawableName = "cover_shonen_manga",
            coverUrl = coverUrl,
            sourceName = "ANIMEPLANET",
            sourceUrl = "https://www.anime-planet.com/manga/$slug",
            synopsis = "Loaded live from Anime-Planet. Tap to resolve readable chapters from live mirrors.",
            genres = "Manga, Action, Fantasy",
            comicType = inferredType,
            status = "Ongoing",
            rating = parsedRating,
            views = "Anime-Planet",
            totalChapters = 0
          )
          if (results.size >= 24) return results.values.toList()
        }
      }
      return results.values.toList()
    }

    fun deriveSeriesUrl(rawUrl: String): String {
      val trimmed = rawUrl.trim().trimEnd('/')
      val asuraIdx = trimmed.indexOf("/chapter/", ignoreCase = true)
      if (asuraIdx > 0) {
        return trimmed.substring(0, asuraIdx)
      }
      val madaraRegex = Regex(
        """^(https?://[^/]+/(?:manga|series|comics?|manhwa|manhua|webtoon|titles?|read|work|book)/[^/]+)/.*$""",
        RegexOption.IGNORE_CASE
      )
      val m = madaraRegex.find(trimmed)
      if (m != null) {
        return m.groupValues[1]
      }
      return trimmed
    }

    fun parseJsonStringList(json: String?): List<String> {
      if (json.isNullOrBlank()) return emptyList()
      return try {
        val arr = JSONArray(json)
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
          val s = arr.optString(i)
          if (s.isNotBlank()) out.add(s)
        }
        out
      } catch (_: Exception) {
        emptyList()
      }
    }

    fun toJsonStringList(list: List<String>): String {
      val arr = JSONArray()
      list.forEach { arr.put(it) }
      return arr.toString()
    }
  }
}

data class CatalogFetchResult(
  val mangas: List<MangaEntity>,
  val successfulSources: List<String>,
  val errorMessage: String?,
  val diagnostics: Map<OnlineSource, SourceDiagnostic> = emptyMap()
)
