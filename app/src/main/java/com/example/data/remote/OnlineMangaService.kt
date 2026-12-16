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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

class OnlineMangaService(appContext: Context? = null) {

  private val client = KuroHttpClient.okHttpClient
  private val headlessScraper: HeadlessWebScraper? = appContext?.let { HeadlessWebScraper(it.applicationContext) }

  suspend fun fetchCatalog(
    source: OnlineSource,
    page: Int = 1,
    query: String = "",
    comicType: String = "ALL"
  ): CatalogFetchResult = withContext(Dispatchers.IO) {
    val trimmedQuery = query.trim()
    when (source) {
      OnlineSource.ASURA -> {
        var list = fetchAsuraCatalog(page, trimmedQuery, allowHeadless = true)
        var enriched = list
        if (trimmedQuery.isNotBlank()) {
          val metaHints = fetchExternalAliasHints(trimmedQuery)
          if (list.none { matchesSearchQuery(it, trimmedQuery) }) {
            val aliases = extractSearchAliases(metaHints, trimmedQuery)
            val extra = mutableListOf<MangaEntity>()
            for (alias in aliases.take(2)) {
              extra.addAll(runCatching { fetchAsuraCatalog(1, alias, allowHeadless = true) }.getOrDefault(emptyList()))
              if (extra.isNotEmpty()) break
            }
            list = (list + extra).distinctBy { it.id }
          }
          enriched = consolidateUnifiedResults(list + metaHints)
            .filter { it.sourceName.equals("ASURA", ignoreCase = true) }
        }
        val ranked = rankByQueryIfNeeded(enriched, trimmedQuery)
        CatalogFetchResult(
          mangas = ranked,
          successfulSources = if (ranked.isNotEmpty()) listOf("AsuraComic") else emptyList(),
          errorMessage = if (ranked.isEmpty()) "No matching series found on AsuraComic" else null
        )
      }
      OnlineSource.MANGAPILL -> {
        val list = fetchMangaPillCatalog(page, trimmedQuery)
        CatalogFetchResult(
          mangas = rankByQueryIfNeeded(list, trimmedQuery),
          successfulSources = if (list.isNotEmpty()) listOf("MangaPill") else emptyList(),
          errorMessage = if (list.isEmpty()) "No matching series found on MangaPill" else null
        )
      }
      OnlineSource.WEEBCENTRAL -> {
        val list = fetchWeebCentralCatalog(page, trimmedQuery, allowHeadless = true)
        CatalogFetchResult(
          mangas = rankByQueryIfNeeded(list, trimmedQuery),
          successfulSources = if (list.isNotEmpty()) listOf("WeebCentral") else emptyList(),
          errorMessage = if (list.isEmpty()) "No matching series found on WeebCentral" else null
        )
      }
      OnlineSource.MANGAMELON -> {
        var list = fetchMangaMelonCatalog(page, trimmedQuery, allowHeadless = true)
        var enriched = list
        if (trimmedQuery.isNotBlank()) {
          val metaHints = fetchExternalAliasHints(trimmedQuery)
          if (list.none { matchesSearchQuery(it, trimmedQuery) }) {
            val aliases = extractSearchAliases(metaHints, trimmedQuery)
            val extra = mutableListOf<MangaEntity>()
            for (alias in aliases.take(2)) {
              extra.addAll(runCatching { fetchMangaMelonCatalog(1, alias, allowHeadless = true) }.getOrDefault(emptyList()))
              if (extra.isNotEmpty()) break
            }
            list = (list + extra).distinctBy { it.id }
          }
          enriched = consolidateUnifiedResults(list + metaHints)
            .filter { it.sourceName.equals("MANGAMELON", ignoreCase = true) }
        }
        val ranked = rankByQueryIfNeeded(enriched, trimmedQuery)
        CatalogFetchResult(
          mangas = ranked,
          successfulSources = if (ranked.isNotEmpty()) listOf("MangaMelon") else emptyList(),
          errorMessage = if (ranked.isEmpty()) "No matching series found on MangaMelon" else null
        )
      }
      OnlineSource.MANGADEX -> {
        val list = fetchMangaDexCatalog(page, trimmedQuery, comicType)
        CatalogFetchResult(
          mangas = rankByQueryIfNeeded(list, trimmedQuery),
          successfulSources = if (list.isNotEmpty()) listOf("MangaDex") else emptyList(),
          errorMessage = if (list.isEmpty()) "No matching series found on MangaDex" else null
        )
      }
      OnlineSource.ALL -> coroutineScope {
        val pillDef = async {
          withTimeoutOrNull(9_000L) {
            runCatching { fetchMangaPillCatalog(page, trimmedQuery) }.getOrDefault(emptyList())
          } ?: emptyList()
        }
        val weebDef = async {
          withTimeoutOrNull(9_000L) {
            runCatching { fetchWeebCentralCatalog(page, trimmedQuery, allowHeadless = false) }.getOrDefault(emptyList())
          } ?: emptyList()
        }
        val dexDef = async {
          withTimeoutOrNull(9_000L) {
            runCatching { fetchMangaDexCatalog(page, trimmedQuery, comicType) }.getOrDefault(emptyList())
          } ?: emptyList()
        }
        val asuraDef = async {
          withTimeoutOrNull(9_000L) {
            runCatching { fetchAsuraCatalog(page, trimmedQuery, allowHeadless = false) }.getOrDefault(emptyList())
          } ?: emptyList()
        }
        val melonDef = async {
          withTimeoutOrNull(9_000L) {
            runCatching { fetchMangaMelonCatalog(page, trimmedQuery, allowHeadless = false) }.getOrDefault(emptyList())
          } ?: emptyList()
        }
        val aliasMetaDef = async {
          if (trimmedQuery.isNotBlank() && page == 1) {
            withTimeoutOrNull(4_500L) {
              fetchExternalAliasHints(trimmedQuery, includeMangaDex = false)
            } ?: emptyList()
          } else emptyList()
        }

        var asuraList = asuraDef.await()
        var melonList = melonDef.await()
        var weebList = weebDef.await()
        val pillList = pillDef.await()
        val dexList = dexDef.await()
        val aliasMetaList = aliasMetaDef.await()

        // Prioritize primary sources (AsuraComic & MangaMelon): invoke headless rescue cleanly without outer race timeouts
        if (asuraList.isEmpty() && (page == 1 || trimmedQuery.isNotBlank())) {
          asuraList = runCatching { fetchAsuraCatalog(page, trimmedQuery, allowHeadless = true) }.getOrDefault(emptyList())
        }
        if (melonList.isEmpty() && (trimmedQuery.isNotBlank() || (page == 1 && asuraList.isEmpty()))) {
          melonList = runCatching { fetchMangaMelonCatalog(page, trimmedQuery, allowHeadless = true) }.getOrDefault(emptyList())
        }

        // Cross-title alias expansion: e.g. searching "mount hua" finds "Return of the Blossoming Blade" on AsuraComic
        if (trimmedQuery.isNotBlank()) {
          val candidateAliases = extractSearchAliases(dexList + aliasMetaList, trimmedQuery)
          if (candidateAliases.isNotEmpty()) {
            if (asuraList.none { matchesSearchQuery(it, trimmedQuery) }) {
              for (alias in candidateAliases.take(2)) {
                val extraAsura = runCatching {
                  fetchAsuraCatalog(1, alias, allowHeadless = true)
                }.getOrDefault(emptyList())
                if (extraAsura.isNotEmpty()) {
                  asuraList = (asuraList + extraAsura).distinctBy { it.id }
                  break
                }
              }
            }
            if (melonList.none { matchesSearchQuery(it, trimmedQuery) }) {
              for (alias in candidateAliases.take(2)) {
                val extraMelon = runCatching {
                  fetchMangaMelonCatalog(1, alias, allowHeadless = false)
                }.getOrDefault(emptyList())
                if (extraMelon.isNotEmpty()) {
                  melonList = (melonList + extraMelon).distinctBy { it.id }
                  break
                }
              }
            }
          }
        }

        val fastCombined = asuraList + melonList + pillList + weebList + dexList
        if (trimmedQuery.isNotBlank() && fastCombined.count { matchesSearchQuery(it, trimmedQuery) } < 2 && weebList.isEmpty()) {
          weebList = runCatching { fetchWeebCentralCatalog(page, trimmedQuery, allowHeadless = true) }.getOrDefault(emptyList())
        }

        val sourcesOk = mutableListOf<String>()
        if (asuraList.isNotEmpty()) sourcesOk.add("AsuraComic")
        if (melonList.isNotEmpty()) sourcesOk.add("MangaMelon")
        if (pillList.isNotEmpty()) sourcesOk.add("MangaPill")
        if (weebList.isNotEmpty()) sourcesOk.add("WeebCentral")
        if (dexList.isNotEmpty()) sourcesOk.add("MangaDex")

        val combined = mutableListOf<MangaEntity>()
        if (trimmedQuery.isNotBlank()) {
          combined.addAll(asuraList)
          combined.addAll(melonList)
          combined.addAll(pillList)
          combined.addAll(weebList)
          combined.addAll(dexList)
          combined.addAll(aliasMetaList)
        } else {
          // Lead strongly with AsuraComic & MangaMelon first, then weave in secondary sources
          val primaryBuckets = listOf(asuraList, melonList)
          val maxPrimary = primaryBuckets.maxOfOrNull { it.size } ?: 0
          for (i in 0 until maxPrimary) {
            for (b in primaryBuckets) {
              if (i < b.size) combined.add(b[i])
            }
          }
          val secondaryBuckets = listOf(pillList, weebList, dexList)
          val maxSec = secondaryBuckets.maxOfOrNull { it.size } ?: 0
          for (i in 0 until maxSec) {
            for (b in secondaryBuckets) {
              if (i < b.size) combined.add(b[i])
            }
          }
        }

        val filteredByType = if (comicType == "ALL") combined else {
          combined.filter { it.comicType.equals(comicType, ignoreCase = true) || it.sourceName == "ALIAS_META" }
        }
        // Merge duplicate titles & aliases into ONE enriched unified comic entry per series
        val unified = consolidateUnifiedResults(filteredByType)
          .filterNot { it.sourceName == "ALIAS_META" }
        val ranked = rankByQueryIfNeeded(unified, trimmedQuery).distinctBy { it.id }

        CatalogFetchResult(
          mangas = ranked,
          successfulSources = sourcesOk,
          errorMessage = if (ranked.isEmpty()) "No matching live comics found. Check network or try another keyword." else null
        )
      }
    }
  }

  suspend fun fetchLeaderboard(period: LeaderboardPeriod): List<MangaEntity> = withContext(Dispatchers.IO) {
    coroutineScope {
      val asuraOrder = when (period) {
        LeaderboardPeriod.WEEKLY -> "update"
        LeaderboardPeriod.MONTHLY -> "bookmarks"
        LeaderboardPeriod.ALL_TIME -> "rating"
      }
      val melonOrder = when (period) {
        LeaderboardPeriod.WEEKLY -> "trending"
        LeaderboardPeriod.MONTHLY -> "views"
        LeaderboardPeriod.ALL_TIME -> "rating"
      }

      val asuraDef = async {
        withTimeoutOrNull(9_000L) {
          val orderedUrl = "https://asuracomic.net/series?page=1&order=$asuraOrder"
          val html = executeGet(orderedUrl)
          val direct = if (!html.isNullOrBlank()) {
            (parseAsuraNextPayload(html) + parseAsuraCatalogHtml(html)).distinctBy { it.id }
          } else emptyList()

          if (direct.isNotEmpty()) direct
          else if (period == LeaderboardPeriod.WEEKLY) {
            val homeHtml = executeGet("https://asuracomic.net/")
            if (!homeHtml.isNullOrBlank()) {
              (parseAsuraNextPayload(homeHtml) + parseAsuraCatalogHtml(homeHtml)).distinctBy { it.id }
            } else emptyList()
          } else {
            emptyList()
          }
        } ?: emptyList()
      }

      val melonDef = async {
        withTimeoutOrNull(9_000L) {
          val orderedUrl = "https://mangamelon.com/manga/?m_orderby=$melonOrder"
          val html = executeGet(orderedUrl)
          if (!html.isNullOrBlank()) parseMangaMelonCatalogHtml(html) else emptyList()
        } ?: emptyList()
      }

      var asuraList = asuraDef.await()
      val melonList = melonDef.await()

      if (asuraList.isEmpty() && melonList.isEmpty()) {
        val fallbackUrl = "https://asuracomic.net/series?page=1&order=$asuraOrder"
        val fallbackJson = headlessScraper?.extractJson(
          url = fallbackUrl,
          jsScript = HeadlessWebScraper.ASURA_CATALOG_EXTRACT_JS,
          minReadyCheckJs = HeadlessWebScraper.ASURA_CATALOG_READY_JS,
          timeoutMs = 10_000L
        )
        asuraList = HeadlessWebScraper.parseExtractedJsonArray(fallbackJson).mapNotNull { obj ->
          val title = obj.optString("title").trim()
          val seriesUrl = obj.optString("url").trim()
          val cover = obj.optString("cover").trim().ifBlank { null }
          if (title.isBlank() || seriesUrl.isBlank()) return@mapNotNull null
          val slug = seriesUrl.substringAfter("series/").trim('/')
          MangaEntity(
            id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
            title = title,
            altTitle = "AsuraComic Live • Korean Manhwa",
            author = "Asura Scans",
            artist = "Asura Studio",
            coverDrawableName = "cover_shadow_hunter",
            coverUrl = cover,
            sourceName = "ASURA",
            sourceUrl = seriesUrl,
            synopsis = "Loaded live from AsuraComic.",
            genres = "Action, Fantasy, Manhwa, Progression",
            comicType = "MANHWA",
            status = "Ongoing",
            rating = 4.9f,
            views = "Asura Live",
            totalChapters = 0
          )
        }
      }

      val combined = mutableListOf<MangaEntity>()
      val maxLen = maxOf(asuraList.size, melonList.size)
      for (i in 0 until maxLen) {
        if (i < asuraList.size) combined.add(asuraList[i])
        if (i < melonList.size) combined.add(melonList[i])
      }

      if (combined.size < 5) {
        val backup = runCatching {
          val weeb = fetchWeebCentralCatalog(1, "", allowHeadless = false)
          val pill = fetchMangaPillCatalog(1, "")
          weeb + pill
        }.getOrDefault(emptyList())
        combined.addAll(backup)
      }

      combined.distinctBy { it.id }.take(10)
    }
  }

  suspend fun fetchChapters(manga: MangaEntity): List<ChapterEntity> = withContext(Dispatchers.IO) {
    val result = when (manga.sourceName.uppercase()) {
      "ASURA" -> fetchAsuraChapters(manga)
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
    forceRefresh: Boolean = false
  ): List<String> = withContext(Dispatchers.IO) {
    if (!forceRefresh && !chapter.pageUrlsJson.isNullOrBlank()) {
      val parsed = parseJsonStringList(chapter.pageUrlsJson)
      if (parsed.isNotEmpty()) return@withContext parsed
    }

    val url = chapter.sourceUrl
    val primaryPages = if (!url.isNullOrBlank()) {
      when {
        url.startsWith("mangadex://chapter/") -> {
          val chId = url.removePrefix("mangadex://chapter/")
          fetchMangaDexChapterPages(chId)
        }
        url.contains("mangapill", ignoreCase = true) -> {
          fetchMangaPillChapterPages(url)
        }
        url.contains("weebcentral", ignoreCase = true) -> {
          fetchWeebCentralChapterPages(url)
        }
        url.contains("asuracomic", ignoreCase = true) || url.contains("asurascans", ignoreCase = true) -> {
          fetchAsuraChapterPages(url)
        }
        url.contains("mangamelon", ignoreCase = true) -> {
          fetchMangaMelonChapterPages(url)
        }
        else -> {
          fetchGenericChapterPages(url)
        }
      }
    } else emptyList()

    if (primaryPages.isNotEmpty()) return@withContext primaryPages

    // Automatic cross-source mirror rescue if the primary source timed out or failed
    if (manga != null) {
      val rescued = fetchChapterPagesFromMirrors(manga, chapter)
      if (rescued.isNotEmpty()) return@withContext rescued
    }

    emptyList()
  }

  private suspend fun fetchChapterPagesFromMirrors(
    manga: MangaEntity,
    chapter: ChapterEntity
  ): List<String> {
    val failedSource = manga.sourceName.uppercase()
    val candidates = mutableListOf<MangaEntity>()

    if (failedSource != "ASURA") {
      runCatching { fetchAsuraCatalog(1, manga.title, allowHeadless = false) }.getOrNull()
        ?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it) }
    }
    if (failedSource != "MANGAMELON") {
      runCatching { fetchMangaMelonCatalog(1, manga.title, allowHeadless = false) }.getOrNull()
        ?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it) }
    }
    if (failedSource != "MANGAPILL") {
      runCatching { fetchMangaPillCatalog(1, manga.title) }.getOrNull()
        ?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it) }
    }
    if (failedSource != "WEEBCENTRAL") {
      runCatching { fetchWeebCentralCatalog(1, manga.title, allowHeadless = false) }.getOrNull()
        ?.maxByOrNull { scoreSearchMatch(it, manga.title) }
        ?.takeIf { scoreSearchMatch(it, manga.title) >= 350 }
        ?.let { candidates.add(it) }
    }

    for (mirrorManga in candidates) {
      val mirrorChapters = runCatching { fetchChapters(mirrorManga) }.getOrDefault(emptyList())
      val matchingCh = mirrorChapters.minByOrNull { abs(it.chapterNumber - chapter.chapterNumber) }
      if (matchingCh != null && abs(matchingCh.chapterNumber - chapter.chapterNumber) <= 0.2f) {
        val pages = runCatching { fetchChapterPages(matchingCh, manga = null, forceRefresh = true) }
          .getOrDefault(emptyList())
        if (pages.isNotEmpty()) return pages
      }
    }
    return emptyList()
  }

  private suspend fun fetchFallbackChaptersFromMirrors(manga: MangaEntity): List<ChapterEntity> {
    val pillMatches = runCatching { fetchMangaPillCatalog(1, manga.title) }.getOrDefault(emptyList())
    val bestPill = pillMatches.maxByOrNull { scoreSearchMatch(it, manga.title) }
    if (bestPill != null && scoreSearchMatch(bestPill, manga.title) >= 350) {
      val pillChapters = fetchMangaPillChapters(bestPill.copy(id = manga.id))
      if (pillChapters.isNotEmpty()) return pillChapters
    }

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

  // =========================================================================
  // 1. WEEBCENTRAL LIVE CONNECTOR (Successor to MangaSee; HTML + Headless)
  // =========================================================================

  private suspend fun fetchWeebCentralCatalog(
    page: Int,
    query: String,
    allowHeadless: Boolean = true
  ): List<MangaEntity> {
    val limit = 24
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val url = if (query.isNotBlank()) {
      "https://weebcentral.com/search/data?author=&text=${URLEncoder.encode(query, "UTF-8")}&sort=Best+Match&order=Descending&official=Any&limit=$limit&offset=$offset&display_mode=Full+Display"
    } else {
      "https://weebcentral.com/search/data?sort=Popularity&order=Descending&official=Any&limit=$limit&offset=$offset&display_mode=Full+Display"
    }

    val html = executeGet(url)
    if (!html.isNullOrBlank()) {
      val parsed = parseWeebCentralCatalogHtml(html)
      if (parsed.isNotEmpty()) return parsed
    }

    if (!allowHeadless) return emptyList()
    val scraper = headlessScraper ?: return emptyList()
    val searchPageUrl = if (query.isNotBlank()) {
      "https://weebcentral.com/search?text=${URLEncoder.encode(query, "UTF-8")}"
    } else {
      "https://weebcentral.com/"
    }
    val json = scraper.extractJson(
      url = searchPageUrl,
      jsScript = HeadlessWebScraper.MELON_CATALOG_EXTRACT_JS,
      minReadyCheckJs = "(function(){ return (document.querySelectorAll('a[href*=\"/series/\"]').length >= 2) ? 'true' : 'false'; })();",
      timeoutMs = 12_000L
    )
    return HeadlessWebScraper.parseExtractedJsonArray(json).mapNotNull { obj ->
      val title = obj.optString("title").trim()
      val seriesUrl = obj.optString("url").trim()
      val cover = obj.optString("cover").trim().ifBlank { null }
      if (title.isBlank() || seriesUrl.isBlank()) return@mapNotNull null
      val idPart = seriesUrl.substringAfter("/series/").substringBefore("/")
      if (idPart.isBlank()) return@mapNotNull null
      MangaEntity(
        id = "weeb-$idPart",
        title = title,
        altTitle = "WeebCentral Live",
        author = "WeebCentral",
        artist = "WeebCentral",
        coverDrawableName = "cover_shadow_hunter",
        coverUrl = cover,
        sourceName = "WEEBCENTRAL",
        sourceUrl = seriesUrl,
        synopsis = "Loaded live from WeebCentral.",
        genres = "Action, Fantasy, Adventure",
        comicType = "MANHWA",
        status = "Ongoing",
        rating = 4.9f,
        views = "WeebCentral",
        totalChapters = 0
      )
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
  // 2. MANGAPILL LIVE CONNECTOR (Fast SSR HTML, No Cloudflare, Huge Catalog)
  // =========================================================================

  private fun fetchMangaPillCatalog(page: Int, query: String): List<MangaEntity> {
    val url = if (query.isNotBlank()) {
      "https://mangapill.com/search?q=${URLEncoder.encode(query, "UTF-8")}&page=$page"
    } else {
      "https://mangapill.com/search?page=$page"
    }

    var html = executeGet(url)
    if (html.isNullOrBlank() && query.isBlank()) {
      html = executeGet("https://mangapill.com/")
    }
    if (html.isNullOrBlank()) return emptyList()

    return parseMangaPillCatalogHtml(html)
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

  private fun fetchMangaDexCatalog(page: Int, query: String, comicType: String): List<MangaEntity> {
    return try {
      val limit = 16
      val offset = ((page - 1).coerceAtLeast(0)) * limit
      val urlBuilder = StringBuilder(
        "https://api.mangadex.org/manga?limit=$limit&offset=$offset&includes[]=cover_art&includes[]=author&includes[]=artist&contentRating[]=safe&contentRating[]=suggestive"
      )
      if (query.isNotBlank()) {
        urlBuilder.append("&title=").append(URLEncoder.encode(query.trim(), "UTF-8"))
        urlBuilder.append("&order[relevance]=desc")
      } else {
        urlBuilder.append("&hasAvailableChapters=true&order[followedCount]=desc")
      }
      when (comicType.uppercase()) {
        "MANGA" -> urlBuilder.append("&originalLanguage[]=ja")
        "MANHWA" -> urlBuilder.append("&originalLanguage[]=ko")
        "MANHUA" -> urlBuilder.append("&originalLanguage[]=zh&originalLanguage[]=zh-hk")
      }

      val body = executeGet(urlBuilder.toString(), accept = "application/json") ?: return emptyList()
      val root = JSONObject(body)
      val data = root.optJSONArray("data") ?: return emptyList()

      val results = mutableListOf<MangaEntity>()
      for (i in 0 until data.length()) {
        val item = data.optJSONObject(i) ?: continue
        val rawId = item.optString("id")
        if (rawId.isBlank()) continue
        val attrs = item.optJSONObject("attributes") ?: continue

        val titleObj = attrs.optJSONObject("title")
        val title = extractLocalizedString(titleObj) ?: "Untitled Series"

        val altTitlesArr = attrs.optJSONArray("altTitles")
        val collectedAlts = mutableListOf<String>()
        if (altTitlesArr != null) {
          // Prioritize English and romanized altTitles first so cross-site names aren't truncated
          for (a in 0 until altTitlesArr.length()) {
            val altObj = altTitlesArr.optJSONObject(a) ?: continue
            val enAlt = altObj.optString("en").trim()
              .ifBlank { altObj.optString("ko-ro").trim() }
              .ifBlank { altObj.optString("ja-ro").trim() }
            if (enAlt.isNotBlank() && !enAlt.equals(title, true)) {
              collectedAlts.add(enAlt)
            }
          }
          for (a in 0 until minOf(altTitlesArr.length(), 16)) {
            val altStr = extractLocalizedString(altTitlesArr.optJSONObject(a))
            if (!altStr.isNullOrBlank() && !altStr.equals(title, true)) {
              collectedAlts.add(altStr)
            }
          }
        }
        val altTitle = collectedAlts.distinct().take(10).joinToString(" • ").ifBlank { "MangaDex Live" }

        val descObj = attrs.optJSONObject("description")
        val synopsis = (extractLocalizedString(descObj) ?: "Live comic loaded from MangaDex.").take(900)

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

  private fun fetchMangaDexChapters(manga: MangaEntity): List<ChapterEntity> {
    return try {
      val rawId = manga.id.removePrefix("mdx-")
      val englishChapters = fetchMangaDexFeedPaginated(rawId, manga.id, englishOnly = true)
      if (englishChapters.isNotEmpty()) {
        return englishChapters
      }
      fetchMangaDexFeedPaginated(rawId, manga.id, englishOnly = false)
    } catch (e: Exception) {
      Log.w(TAG, "MangaDex chapters error: ${e.message}")
      emptyList()
    }
  }

  private fun fetchMangaDexFeedPaginated(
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
      val body = executeGet(url, accept = "application/json") ?: break
      val root = JSONObject(body)
      val data = root.optJSONArray("data") ?: break
      if (data.length() == 0) break

      for (i in 0 until data.length()) {
        val ch = data.optJSONObject(i) ?: continue
        val chId = ch.optString("id")
        val attrs = ch.optJSONObject("attributes") ?: continue
        val externalUrl = attrs.optString("externalUrl", "")
        val pages = attrs.optInt("pages", 0)
        if (pages <= 0 && externalUrl.isNotBlank()) continue

        val chNumStr = attrs.optString("chapter", "").ifBlank { "${offset + i + 1}" }
        if (!seenNums.add(chNumStr)) continue

        val chNum = chNumStr.toFloatOrNull() ?: (offset + i + 1).toFloat()
        val chTitle = attrs.optString("title", "").trim()
        val displayTitle = if (chTitle.isNotBlank()) "Ch. $chNumStr: $chTitle" else "Chapter $chNumStr"
        val publishAt = attrs.optString("publishAt", "").take(10).ifBlank { "Recent" }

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

  private fun fetchMangaDexChapterPages(chapterId: String): List<String> {
    return try {
      val body = executeGet("https://api.mangadex.org/at-home/server/$chapterId", accept = "application/json")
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

  private suspend fun fetchAsuraCatalog(page: Int, query: String, allowHeadless: Boolean = true): List<MangaEntity> {
    val url = if (query.isNotBlank()) {
      "https://asuracomic.net/series?page=$page&name=${URLEncoder.encode(query, "UTF-8")}"
    } else {
      "https://asuracomic.net/series?page=$page"
    }

    val html = executeGet(url)
    if (!html.isNullOrBlank()) {
      val nextParsed = parseAsuraNextPayload(html)
      val domParsed = parseAsuraCatalogHtml(html)
      val merged = (nextParsed + domParsed).distinctBy { it.id }
      if (merged.isNotEmpty()) return merged
    }

    if (!allowHeadless) return emptyList()

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = url,
      jsScript = HeadlessWebScraper.ASURA_CATALOG_EXTRACT_JS,
      minReadyCheckJs = HeadlessWebScraper.ASURA_CATALOG_READY_JS,
      timeoutMs = 10_000L
    )
    return HeadlessWebScraper.parseExtractedJsonArray(json).mapNotNull { obj ->
      val title = obj.optString("title").trim()
      val seriesUrl = obj.optString("url").trim()
      val cover = obj.optString("cover").trim().ifBlank { null }
      if (title.isBlank() || seriesUrl.isBlank()) return@mapNotNull null
      val slug = seriesUrl.substringAfter("series/").trim('/')
      MangaEntity(
        id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
        title = title,
        altTitle = "AsuraComic Live • Korean Manhwa",
        author = "Asura Scans",
        artist = "Asura Studio",
        coverDrawableName = "cover_shadow_hunter",
        coverUrl = cover,
        sourceName = "ASURA",
        sourceUrl = seriesUrl,
        synopsis = "Loaded live from AsuraComic. Chapters and pages stream directly inside KuroManga.",
        genres = "Action, Fantasy, Manhwa, Progression",
        comicType = "MANHWA",
        status = "Ongoing",
        rating = 4.9f,
        views = "Asura Live",
        totalChapters = 0
      )
    }
  }

  private fun parseAsuraNextPayload(html: String): List<MangaEntity> {
    if (!html.contains("__next_f")) return emptyList()
    val unescaped = html
      .replace("\\\"", "\"")
      .replace("\\/", "/")

    val objRegex = Regex(
      """\{[^{}]*"slug"\s*:\s*"([^"]+)"[^{}]*"name"\s*:\s*"([^"]+)"[^{}]*\}""",
      RegexOption.IGNORE_CASE
    )
    val results = mutableListOf<MangaEntity>()
    val seen = mutableSetOf<String>()

    for (m in objRegex.findAll(unescaped)) {
      val slug = m.groupValues[1].trim()
      val name = decodeHtml(m.groupValues[2].trim())
      if (slug.isBlank() || name.length < 2 || slug.contains("chapter", true)) continue
      if (!seen.add(slug)) continue

      val snippet = unescaped.substring(
        (m.range.first - 200).coerceAtLeast(0),
        (m.range.last + 300).coerceAtMost(unescaped.length)
      )
      val cover = Regex("""https://gg\.asuracomic\.net/storage/media/[^"'\s\\<>]+""")
        .find(snippet)?.value

      results.add(
        MangaEntity(
          id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
          title = name,
          altTitle = "AsuraComic Live • Korean Manhwa",
          author = "Asura Scans",
          artist = "Asura Studio",
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = cover,
          sourceName = "ASURA",
          sourceUrl = "https://asuracomic.net/series/$slug",
          synopsis = "Loaded live from AsuraComic.",
          genres = "Action, Fantasy, Manhwa, Progression",
          comicType = "MANHWA",
          status = "Ongoing",
          rating = 4.9f,
          views = "Asura Live",
          totalChapters = 0
        )
      )
      if (results.size >= 24) break
    }
    return results
  }

  private fun parseAsuraCatalogHtml(html: String): List<MangaEntity> {
    val results = mutableListOf<MangaEntity>()
    val seenSlugs = mutableSetOf<String>()

    val anchorRegex = Regex(
      """<a[^>]+href=["']((?:https?://asuracomic\.net)?/?series/([^"'?#]+))["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    for (match in anchorRegex.findAll(html)) {
      val rawHref = match.groupValues[1].trim()
      val slug = match.groupValues[2].trim('/')
      val innerHtml = match.groupValues[3]
      if (rawHref.contains("/chapter/") || slug.isBlank() || !seenSlugs.add(slug)) continue

      val nearbyStart = (match.range.first - 350).coerceAtLeast(0)
      val nearbyEnd = (match.range.last + 450).coerceAtMost(html.length)
      val imgUrl = extractFirstImageUrl(innerHtml, "https://asuracomic.net")
        ?: extractFirstImageUrl(html.substring(nearbyStart, nearbyEnd), "https://asuracomic.net")

      val title = extractBestTitleFromHtml(innerHtml, slug)
      if (title.length < 2) continue

      val fullUrl = when {
        rawHref.startsWith("http") -> rawHref
        rawHref.startsWith("/") -> "https://asuracomic.net$rawHref"
        else -> "https://asuracomic.net/$rawHref"
      }
      val cleanId = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}"

      results.add(
        MangaEntity(
          id = cleanId,
          title = title,
          altTitle = "AsuraComic Live • Korean Manhwa",
          author = "Asura Scans",
          artist = "Asura Studio",
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = imgUrl,
          sourceName = "ASURA",
          sourceUrl = fullUrl,
          synopsis = "Loaded live from AsuraComic. Chapters and pages stream directly inside KuroManga.",
          genres = "Action, Fantasy, Manhwa, Progression",
          comicType = "MANHWA",
          status = "Ongoing",
          rating = 4.9f,
          views = "Asura Live",
          totalChapters = 0
        )
      )
      if (results.size >= 24) break
    }
    return results
  }

  private suspend fun fetchAsuraChapters(manga: MangaEntity): List<ChapterEntity> {
    val rawUrl = manga.sourceUrl ?: return emptyList()
    val seriesUrl = deriveSeriesUrl(rawUrl)

    val html = executeGet(seriesUrl)
    if (!html.isNullOrBlank()) {
      val parsed = parseAsuraChaptersHtml(html, manga)
      if (parsed.isNotEmpty()) return parsed
    }

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = seriesUrl,
      jsScript = HeadlessWebScraper.ASURA_CHAPTERS_EXTRACT_JS,
      minReadyCheckJs = HeadlessWebScraper.ASURA_CHAPTERS_READY_JS,
      timeoutMs = 14_000L
    ) ?: return emptyList()

    return parseExtractedChaptersPayload(json, manga, "Asura Live")
  }

  private fun parseAsuraChaptersHtml(html: String, manga: MangaEntity): List<ChapterEntity> {
    val chapterRegex = Regex(
      """<a[^>]+href=["']([^"']*?/chapter/([^"'/?#]+))["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    val seen = mutableSetOf<String>()
    val chapters = mutableListOf<ChapterEntity>()
    for (match in chapterRegex.findAll(html)) {
      val rawHref = match.groupValues[1].trim()
      val chPart = match.groupValues[2].trim()
      val innerText = decodeHtml(stripHtml(match.groupValues[3]))

      val fullUrl = when {
        rawHref.startsWith("http") -> rawHref
        rawHref.startsWith("/") -> "https://asuracomic.net$rawHref"
        else -> "https://asuracomic.net/$rawHref"
      }
      if (!seen.add(fullUrl)) continue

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

    if (chapters.isEmpty() && html.contains("__next_f")) {
      val unescaped = html.replace("\\\"", "\"").replace("\\/", "/")
      val slug = manga.sourceUrl?.substringAfter("series/")?.trim('/') ?: ""
      if (slug.isNotBlank()) {
        val numRegex = Regex("""\{[^{}]*"name"\s*:\s*([^,}]+)[^{}]*"title"\s*:\s*"([^"]*)"[^{}]*\}""")
        for (m in numRegex.findAll(unescaped)) {
          val rawNum = m.groupValues[1].replace("\"", "").trim()
          val chNum = rawNum.toFloatOrNull() ?: continue
          val chTitle = m.groupValues[2].trim()
          val numStr = formatChapterNum(chNum)
          val fullUrl = "https://asuracomic.net/series/$slug/chapter/$numStr"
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
    }
    return chapters.distinctBy { it.chapterNumber }.sortedBy { it.chapterNumber }
  }

  private suspend fun fetchAsuraChapterPages(chapterUrl: String): List<String> {
    val html = executeGet(chapterUrl)
    if (!html.isNullOrBlank()) {
      // Unescape Next.js RSC escaped slashes BEFORE matching storage/media URLs!
      val normalizedHtml = html.replace("\\/", "/").replace("\\\"", "\"")
      val pages = linkedSetOf<String>()
      val mediaRegex = Regex(
        """https://gg\.asuracomic\.net/storage/media/\d+[^"'\s\\<>]*\.(?:webp|jpg|jpeg|png)(?:\?[^"'\s\\<>]*)?""",
        RegexOption.IGNORE_CASE
      )
      for (m in mediaRegex.findAll(normalizedHtml)) {
        val u = m.value
        if (!u.contains("avatar", true) && !u.contains("logo", true) && !u.contains("thumb", true)) {
          pages.add(u)
        }
      }
      if (pages.isEmpty()) {
        pages.addAll(extractChapterImgsFromHtml(normalizedHtml, "https://asuracomic.net"))
      }
      if (pages.isNotEmpty()) return pages.toList()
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
  // 5. MANGAMELON LIVE CONNECTOR (OkHttp + Madara AJAX + Headless Fallback)
  // =========================================================================

  private suspend fun fetchMangaMelonCatalog(page: Int, query: String, allowHeadless: Boolean = true): List<MangaEntity> {
    val url = if (query.isNotBlank()) {
      "https://mangamelon.com/?s=${URLEncoder.encode(query, "UTF-8")}&post_type=wp-manga"
    } else {
      "https://mangamelon.com/manga/page/$page/?m_orderby=latest"
    }

    val html = executeGet(url)
    if (!html.isNullOrBlank()) {
      val parsed = parseMangaMelonCatalogHtml(html)
      if (parsed.isNotEmpty()) return parsed
    }

    if (!allowHeadless) return emptyList()

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = url,
      jsScript = HeadlessWebScraper.MELON_CATALOG_EXTRACT_JS,
      minReadyCheckJs = HeadlessWebScraper.MELON_CATALOG_READY_JS,
      timeoutMs = 10_000L
    )
    return HeadlessWebScraper.parseExtractedJsonArray(json).mapNotNull { obj ->
      val title = obj.optString("title").trim()
      val seriesUrl = obj.optString("url").trim()
      val cover = obj.optString("cover").trim().ifBlank { null }
      if (title.isBlank() || seriesUrl.isBlank()) return@mapNotNull null
      val slug = seriesUrl.trimEnd('/').substringAfterLast('/')
      MangaEntity(
        id = "melon-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
        title = title,
        altTitle = "MangaMelon Live",
        author = "MangaMelon",
        artist = "Web Release",
        coverDrawableName = "cover_murim_blade",
        coverUrl = cover,
        sourceName = "MANGAMELON",
        sourceUrl = seriesUrl,
        synopsis = "Loaded live from MangaMelon. Chapters and pages stream directly inside KuroManga.",
        genres = "Action, Fantasy, Adventure, Webtoon",
        comicType = "MANHWA",
        status = "Ongoing",
        rating = 4.8f,
        views = "MangaMelon",
        totalChapters = 0
      )
    }
  }

  private fun parseMangaMelonCatalogHtml(html: String): List<MangaEntity> {
    val anchorRegex = Regex(
      """<a[^>]+href=["']((?:https?://mangamelon\.com)?/(?:manga|series|comic)/[^"'?#]+/?)["']([^>]*)>(.*?)</a>""",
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
      if (href.contains("/chapter", true) || href.endsWith("/manga/") || href.endsWith("/series/")) continue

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

    return byUrl.values.take(24).map { acc ->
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

    val html = executeGet(seriesUrl) ?: ""
    var chapters = parseMadaraChapters(html, manga, "https://mangamelon.com", "MangaMelon")

    if (chapters.isEmpty()) {
      val ajaxUrl = seriesUrl.trimEnd('/') + "/ajax/chapters/"
      val postHtml = executePostEmpty(ajaxUrl)
      if (!postHtml.isNullOrBlank()) {
        chapters = parseMadaraChapters(postHtml, manga, "https://mangamelon.com", "MangaMelon")
      }
    }

    if (chapters.isNotEmpty()) return chapters

    val scraper = headlessScraper ?: return emptyList()
    val json = scraper.extractJson(
      url = seriesUrl,
      jsScript = HeadlessWebScraper.MELON_CHAPTERS_EXTRACT_JS,
      minReadyCheckJs = HeadlessWebScraper.MELON_CHAPTERS_READY_JS,
      timeoutMs = 14_000L
    ) ?: return emptyList()

    return parseExtractedChaptersPayload(json, manga, "MangaMelon")
  }

  private fun parseMadaraChapters(
    html: String,
    manga: MangaEntity,
    baseOrigin: String,
    sourceLabel: String
  ): List<ChapterEntity> {
    val chapterRegex = Regex(
      """<a[^>]+href=["']([^"']*?(?:chapter|ch[-_])\d*[^"']*)["'][^>]*>(.*?)</a>""",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    val seen = mutableSetOf<String>()
    val list = mutableListOf<ChapterEntity>()
    for (m in chapterRegex.findAll(html)) {
      val rawHref = m.groupValues[1].trim()
      if (rawHref.startsWith("#") || rawHref.startsWith("javascript:", true)) continue
      val href = normalizeUrl(rawHref, baseOrigin)
      if (!seen.add(href)) continue
      val text = decodeHtml(stripHtml(m.groupValues[2])).ifBlank { href.trimEnd('/').substringAfterLast('/') }
      val chNum = Regex("""(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toFloatOrNull()
        ?: Regex("""(\d+(?:\.\d+)?)""").find(href.substringAfterLast("chapter"))?.groupValues?.get(1)?.toFloatOrNull()
        ?: (list.size + 1).toFloat()

      list.add(
        ChapterEntity(
          id = "${manga.id}-ch-${href.hashCode().toUInt()}",
          mangaId = manga.id,
          chapterNumber = chNum,
          title = text.take(80),
          pageCount = 20,
          releaseDate = sourceLabel,
          sourceUrl = href
        )
      )
    }
    return list.distinctBy { it.chapterNumber }.sortedBy { it.chapterNumber }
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
    releaseLabel: String
  ): List<ChapterEntity> {
    return try {
      val obj = JSONObject(json)
      val arr = obj.optJSONArray("chapters") ?: return emptyList()
      val list = mutableListOf<ChapterEntity>()
      val seenUrls = mutableSetOf<String>()
      for (i in 0 until arr.length()) {
        val chObj = arr.optJSONObject(i) ?: continue
        val url = chObj.optString("url").trim()
        if (url.isBlank() || !seenUrls.add(url)) continue
        val rawTitle = chObj.optString("title").trim()
        val chNum = Regex("""(\d+(?:\.\d+)?)""").find(url.substringAfterLast("chapter", ""))?.groupValues?.get(1)?.toFloatOrNull()
          ?: Regex("""(\d+(?:\.\d+)?)""").find(rawTitle)?.groupValues?.get(1)?.toFloatOrNull()
          ?: (i + 1).toFloat()

        val displayTitle = rawTitle.takeIf { it.isNotBlank() && it.length < 80 }
          ?: "Chapter ${formatChapterNum(chNum)}"

        list.add(
          ChapterEntity(
            id = "${manga.id}-ch-${url.hashCode().toUInt()}",
            mangaId = manga.id,
            chapterNumber = chNum,
            title = displayTitle,
            pageCount = 20,
            releaseDate = releaseLabel,
            sourceUrl = url
          )
        )
      }
      list.distinctBy { it.chapterNumber }.sortedBy { it.chapterNumber }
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

  private fun executeGet(url: String, accept: String? = null): String? {
    return try {
      val builder = Request.Builder().url(url).get()
      if (!accept.isNullOrBlank()) {
        builder.header("Accept", accept)
      }
      client.newCall(builder.build()).execute().use { resp ->
        if (!resp.isSuccessful) return null
        resp.body?.string()
      }
    } catch (e: Exception) {
      Log.w(TAG, "GET failed for $url: ${e.message}")
      null
    }
  }

  private fun executePostEmpty(url: String): String? {
    return try {
      val req = Request.Builder()
        .url(url)
        .post("".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
        .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        resp.body?.string()
      }
    } catch (e: Exception) {
      null
    }
  }

  private fun extractLocalizedString(obj: JSONObject?): String? {
    if (obj == null) return null
    val en = obj.optString("en", "").trim()
    if (en.isNotBlank()) return en
    val enUs = obj.optString("en-us", "").trim()
    if (enUs.isNotBlank()) return enUs
    val jaRo = obj.optString("ja-ro", "").trim()
    if (jaRo.isNotBlank()) return jaRo
    val koRo = obj.optString("ko-ro", "").trim()
    if (koRo.isNotBlank()) return koRo
    val keys = obj.keys()
    while (keys.hasNext()) {
      val v = obj.optString(keys.next(), "").trim()
      if (v.isNotBlank()) return v
    }
    return null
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
    for (attr in prioritizedAttrs) {
      val match = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(imgTag) ?: continue
      val rawVal = match.groupValues[1].trim()
      val candidate = if (attr.contains("srcset", true)) {
        rawVal.split(",").firstOrNull()?.trim()?.split(" ")?.firstOrNull() ?: ""
      } else {
        rawVal
      }
      if (candidate.isBlank() || candidate.startsWith("data:", true)) continue
      val normalized = normalizeUrl(candidate, baseOrigin)
      if (!isUiOrJunkImage(normalized)) {
        return normalized
      }
    }
    return null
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
    val noiseSet = setOf("ongoing", "completed", "hiatus", "dropped", "manhwa", "manga", "manhua", "comic", "new", "hot")
    val stripped = decodeHtml(stripHtml(html))
      .lines()
      .map { it.trim() }
      .firstOrNull { line ->
        val lower = line.lowercase()
        line.length in 3..90 &&
          lower !in noiseSet &&
          !line.startsWith("Chapter", true) &&
          !line.all { ch -> ch.isDigit() || ch == '.' || ch == '★' }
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
      if (includeMangaDex) runCatching { fetchMangaDexCatalog(1, trimmed, "ALL") }.getOrDefault(emptyList())
      else emptyList()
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
      "korean manhwa",
      "mangamelon live",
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
        lower.startsWith("mangamelon live") ||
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
      val altLower = manga.altTitle.lowercase(Locale.ROOT)
      val synopsisLower = if (isBoilerplateSynopsis(manga.synopsis)) "" else manga.synopsis.lowercase(Locale.ROOT)
      val metaLower = "${manga.genres} ${manga.author}".lowercase(Locale.ROOT)

      val qCompact = normalizeSearchText(q)
      val titleCompact = normalizeSearchText(manga.title)
      val altCompact = normalizeSearchText(manga.altTitle)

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
        meaningfulTokens.size >= 2 && meaningfulTokens.count {
          titleLower.contains(it) || altLower.contains(it) || synopsisLower.contains(it) || metaLower.contains(it)
        } >= (meaningfulTokens.size + 1) / 2 -> 180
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

    fun deriveSeriesUrl(rawUrl: String): String {
      val trimmed = rawUrl.trim().trimEnd('/')
      val asuraIdx = trimmed.indexOf("/chapter/", ignoreCase = true)
      if (asuraIdx > 0) {
        return trimmed.substring(0, asuraIdx)
      }
      val madaraRegex = Regex("""^(https?://[^/]+/(?:manga|series|comic)/[^/]+)/.*$""", RegexOption.IGNORE_CASE)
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
  val errorMessage: String?
)
