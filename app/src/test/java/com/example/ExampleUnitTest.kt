package com.example

import com.example.browser.AdBlockerEngine
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.SourceDiagnostic
import com.example.data.remote.SourceDiagnosticsFormatter
import com.example.data.remote.SourceExtractionScripts
import com.example.data.remote.SourceFetchMethod
import com.example.data.remote.SourceFetchState
import com.example.data.remote.SourceParsers
import com.example.recommendation.RecommendationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  private fun sampleManga(
    id: String,
    title: String,
    genres: String,
    comicType: String,
    rating: Float,
    sourceName: String,
    readingStatus: String = "NONE",
    lastReadChapterNum: Float? = null
  ) = MangaEntity(
    id = id,
    title = title,
    altTitle = "",
    author = "Author",
    artist = "Artist",
    coverDrawableName = "cover_shadow_hunter",
    sourceName = sourceName,
    synopsis = "Synopsis",
    genres = genres,
    comicType = comicType,
    status = "Ongoing",
    rating = rating,
    views = "1.2M",
    readingStatus = readingStatus,
    lastReadChapterNum = lastReadChapterNum
  )

  @Test
  fun adBlockerBlocksTrackersAndAllowsComicCdns() {
    assertTrue(AdBlockerEngine.isBlockedUrl("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
    assertTrue(AdBlockerEngine.isBlockedUrl("https://cdn.adsterra.com/banner_ad.js"))
    assertTrue(AdBlockerEngine.isBlockedUrl("https://asuracomic.net/ads/popunder.js"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://gg.asuracomic.net/storage/media/12345/01.webp"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://gg.asuracomic.net/api/series?page=1"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://uploads.mangadex.org/data/abc/1.jpg"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://api.mangadex.org/manga?limit=16"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://mangamelon.com/manga/nano-machine/"))
  }

  @Test
  fun onlineSourceResolvesAllFreeSites() {
    assertEquals(OnlineSource.ASURA, OnlineSource.fromCode("ASURA"))
    assertEquals(OnlineSource.WEEBCENTRAL, OnlineSource.fromCode("WEEBCENTRAL"))
    assertEquals(OnlineSource.MANGAPILL, OnlineSource.fromCode("MANGAPILL"))
    assertEquals(OnlineSource.MANGAMELON, OnlineSource.fromCode("MANGAMELON"))
    assertEquals(OnlineSource.MANGADEX, OnlineSource.fromCode("MANGADEX"))
    assertEquals(OnlineSource.ALL, OnlineSource.fromCode("UNKNOWN"))
  }

  @Test
  fun searchQueryMatchesAndRanksNanoMachine() {
    val exactNano = sampleManga(
      id = "pill-nano",
      title = "Nano Machine",
      genres = "Action, Murim, Manhwa",
      comicType = "MANHWA",
      rating = 4.9f,
      sourceName = "MANGAPILL"
    )
    val altTitleNano = sampleManga(
      id = "mdx-nano",
      title = "나노마신",
      genres = "Action, Martial Arts",
      comicType = "MANHWA",
      rating = 4.8f,
      sourceName = "MANGADEX"
    ).copy(altTitle = "Nanomachine • Nano Mashin")
    val unrelated = sampleManga(
      id = "other",
      title = "Cooking Academy",
      genres = "Slice of Life",
      comicType = "MANGA",
      rating = 4.5f,
      sourceName = "MANGADEX"
    )

    assertTrue(com.example.data.remote.OnlineMangaService.matchesSearchQuery(exactNano, "nano machine"))
    assertTrue(com.example.data.remote.OnlineMangaService.matchesSearchQuery(altTitleNano, "nano machine"))
    assertFalse(com.example.data.remote.OnlineMangaService.matchesSearchQuery(unrelated, "nano machine"))
    assertTrue(
      com.example.data.remote.OnlineMangaService.scoreSearchMatch(exactNano, "nano machine") >
        com.example.data.remote.OnlineMangaService.scoreSearchMatch(altTitleNano, "nano machine")
    )
  }

  @Test
  fun deriveSeriesUrlExtractsParentSeriesFromChapterUrls() {
    assertEquals(
      "https://asuracomic.net/series/solo-max-level-1234",
      com.example.data.remote.OnlineMangaService.deriveSeriesUrl(
        "https://asuracomic.net/series/solo-max-level-1234/chapter/15"
      )
    )
    assertEquals(
      "https://mangamelon.com/manga/nano-machine",
      com.example.data.remote.OnlineMangaService.deriveSeriesUrl(
        "https://mangamelon.com/manga/nano-machine/chapter-10/"
      )
    )
  }

  @Test
  fun recommendationEngineRanksMatchingGenresHigher() {
    val engine = RecommendationEngine()
    val readSeries = sampleManga(
      id = "read-1",
      title = "Solo Hunter",
      genres = "Action, Dungeon, Fantasy",
      comicType = "MANHWA",
      rating = 4.9f,
      sourceName = "ASURA",
      readingStatus = "READING",
      lastReadChapterNum = 5f
    )
    val matchingCandidate = sampleManga(
      id = "cand-match",
      title = "Dungeon Monarch",
      genres = "Action, Dungeon, Fantasy",
      comicType = "MANHWA",
      rating = 4.8f,
      sourceName = "MANGAMELON"
    )
    val unrelatedCandidate = sampleManga(
      id = "cand-other",
      title = "Cooking Slice",
      genres = "Slice of Life, Cooking",
      comicType = "MANGA",
      rating = 4.1f,
      sourceName = "MANGADEX"
    )

    val recs = engine.generateRecommendations(
      allMangas = listOf(readSeries, matchingCandidate, unrelatedCandidate),
      history = emptyList(),
      libraryMangas = listOf(readSeries)
    )

    assertEquals(3, recs.size)
    val matchRec = recs.first { it.mangaId == "cand-match" }
    val unrelatedRec = recs.first { it.mangaId == "cand-other" }
    assertTrue(matchRec.matchScorePercent > unrelatedRec.matchScorePercent)
  }

  @Test
  fun primarySourcesRankHigherThanSecondaryMirrors() {
    val asura = sampleManga("a", "Nano Machine", "Action", "MANHWA", 4.9f, "ASURA")
    val melon = sampleManga("m", "Nano Machine", "Action", "MANHWA", 4.8f, "MANGAMELON")
    val dex = sampleManga("d", "Nano Machine", "Action", "MANHWA", 4.9f, "MANGADEX")

    assertTrue(
      com.example.data.remote.OnlineMangaService.sourcePriority(asura.sourceName) >
        com.example.data.remote.OnlineMangaService.sourcePriority(dex.sourceName)
    )
    assertTrue(
      com.example.data.remote.OnlineMangaService.sourcePriority(melon.sourceName) >
        com.example.data.remote.OnlineMangaService.sourcePriority(dex.sourceName)
    )
    assertTrue(
      com.example.data.remote.OnlineMangaService.scoreSearchMatch(asura, "Nano Machine") >
        com.example.data.remote.OnlineMangaService.scoreSearchMatch(dex, "Nano Machine")
    )
    assertEquals(3, com.example.data.model.LeaderboardPeriod.entries.size)
  }

  @Test
  fun crossTitleAndSynopsisSearchReturnsOneUnifiedResult() {
    val asuraVersion = sampleManga(
      id = "asura-return-of-the-blossoming-blade",
      title = "Return of the Blossoming Blade",
      genres = "Action, Fantasy, Manhwa, Progression",
      comicType = "MANHWA",
      rating = 4.9f,
      sourceName = "ASURA"
    ).copy(
      altTitle = "AsuraComic Live • Korean Manhwa",
      synopsis = "Loaded live from AsuraComic."
    )

    val melonVersion = sampleManga(
      id = "melon-return-of-the-mount-hua-sect",
      title = "Return of the Mount Hua Sect",
      genres = "Action, Murim, Martial Arts",
      comicType = "MANHWA",
      rating = 4.8f,
      sourceName = "MANGAMELON"
    ).copy(
      altTitle = "MangaMelon Live",
      synopsis = "Loaded live from MangaMelon."
    )

    val dexMeta = sampleManga(
      id = "mdx-mount-hua",
      title = "Return of the Mount Hua Sect",
      genres = "Action, Martial Arts, Reincarnation",
      comicType = "MANHWA",
      rating = 4.85f,
      sourceName = "MANGADEX"
    ).copy(
      altTitle = "Return of the Blossoming Blade • Hwasan Gwihwan",
      synopsis = "Chung Myung, the 13th Disciple of the Mount Hua Sect, awakens a hundred years later to restore his fallen sect."
    )

    val unified = com.example.data.remote.OnlineMangaService.consolidateUnifiedResults(
      listOf(melonVersion, asuraVersion, dexMeta)
    )

    assertEquals(1, unified.size)
    val merged = unified.first()
    assertEquals("ASURA", merged.sourceName)
    assertEquals("Return of the Blossoming Blade", merged.title)
    assertTrue(merged.altTitle.contains("Return of the Mount Hua Sect"))
    assertTrue(merged.synopsis.contains("Chung Myung"))

    assertTrue(com.example.data.remote.OnlineMangaService.matchesSearchQuery(merged, "blossoming"))
    assertTrue(com.example.data.remote.OnlineMangaService.matchesSearchQuery(merged, "mount hua"))
    assertTrue(com.example.data.remote.OnlineMangaService.matchesSearchQuery(merged, "chung myung"))
    assertTrue(com.example.data.remote.OnlineMangaService.matchesSearchQuery(merged, "13th disciple"))
  }

  @Test
  fun githubUpdateVersionComparisonDetectsNewerReleases() {
    val checker = com.example.data.remote.AppUpdateChecker
    assertTrue(checker.isNewerVersion("v1.0.1", "1.0"))
    assertTrue(checker.isNewerVersion("v1.1", "1.0"))
    assertTrue(checker.isNewerVersion("2.0.0", "1.9.9"))
    assertTrue(checker.isNewerVersion("v1.1.0", "1.1.0-beta"))

    assertFalse(checker.isNewerVersion("v1.0", "1.0"))
    assertFalse(checker.isNewerVersion("v1.0.0", "1.0"))
    assertFalse(checker.isNewerVersion("v0.9.5", "1.0"))
    assertFalse(checker.isNewerVersion("v1.1.0-beta", "1.1.0"))

    assertEquals("1.2.3", checker.normalizeVersion("v1.2.3"))
    assertEquals("18.5 MB", checker.formatFileSize(18L * 1024L * 1024L + 512L * 1024L))
  }

  @Test
  fun normalizedTitleKeysMatchAcrossAliasesAndSources() {
    val manga = sampleManga(
      id = "asura-nano-machine",
      title = "Nano Machine",
      genres = "Action, Murim",
      comicType = "MANHWA",
      rating = 4.9f,
      sourceName = "ASURA"
    ).copy(altTitle = "Nanomachine • 나노마신")

    val keys = com.example.data.remote.OnlineMangaService.extractNormalizedTitleKeys(manga)
    val mainKey = com.example.data.remote.OnlineMangaService.normalizeSearchText("Nano Machine")
    val altKey = com.example.data.remote.OnlineMangaService.normalizeSearchText("Nanomachine")
    assertTrue(mainKey in keys)
    assertTrue(altKey in keys)
  }

  @Test
  fun parseAsuraNextPayloadHandlesNestedGenresAndOrder() {
    val service = com.example.data.remote.OnlineMangaService()
    val fakeNextHtml = """
      <script>self.__next_f.push([1,"{\"series\":[{\"id\":1,\"name\":\"Nano Machine\",\"genres\":[{\"id\":10,\"name\":\"Action\",\"slug\":\"action\"}],\"status\":{\"name\":\"Ongoing\"},\"slug\":\"nano-machine-a1b2c3\",\"thumb\":\"https://gg.asuracomic.net/storage/media/999/cover.webp\"},{\"id\":2,\"slug\":\"return-of-the-blossoming-blade-d4e5f6\",\"title\":\"Return of the Blossoming Blade\",\"cover\":\"https://gg.asuracomic.net/storage/media/888/cover.jpg\"}]}"])</script>
    """.trimIndent()

    val parsed = service.parseAsuraNextPayload(fakeNextHtml)
    assertEquals(2, parsed.size)
    assertEquals("Nano Machine", parsed[0].title)
    assertEquals("https://asuracomic.net/series/nano-machine-a1b2c3", parsed[0].sourceUrl)
    assertEquals("https://gg.asuracomic.net/storage/media/999/cover.webp", parsed[0].coverUrl)
    assertEquals("Return of the Blossoming Blade", parsed[1].title)
  }

  @Test
  fun normalizeBrowserUserAgentStripsWebViewToken() {
    val raw = "Mozilla/5.0 (Linux; Android 15; Pixel 9; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/133.0.6943.49 Mobile Safari/537.36"
    val normalized = KuroHttpClient.normalizeBrowserUserAgent(raw)
    assertFalse(normalized.contains("; wv"))
    assertFalse(normalized.contains("Version/4.0"))
    assertTrue(normalized.contains("Chrome/133.0.6943.49"))
    assertTrue(normalized.contains("(Linux; Android 15; Pixel 9)"))
    assertEquals(KuroHttpClient.FALLBACK_USER_AGENT, KuroHttpClient.normalizeBrowserUserAgent("   "))
  }

  @Test
  fun sourceParsersBuildEncodedUrlsAndDetectChallenges() {
    val fullUrl = SourceParsers.buildMangaDexSearchUrl(
      page = 2,
      query = "Return of the Mount Hua Sect",
      comicType = "MANHWA",
      minimal = false
    )
    assertTrue(fullUrl.startsWith("https://api.mangadex.org/manga?"))
    assertTrue(fullUrl.contains("offset=16"))
    assertTrue(fullUrl.contains("originalLanguage%5B%5D=ko") || fullUrl.contains("originalLanguage[]=ko"))
    assertTrue(fullUrl.contains("Return%20of%20the%20Mount%20Hua%20Sect") || fullUrl.contains("Return+of+the+Mount+Hua+Sect"))

    val minimalUrl = SourceParsers.buildMangaDexSearchUrl(page = 1, query = "solo", comicType = "ALL", minimal = true)
    assertFalse(minimalUrl.contains("hasAvailableChapters"))
    assertFalse(minimalUrl.contains("contentRating"))

    val asuraApiUrl = SourceParsers.buildAsuraApiUrl(page = 1, query = "Nano Machine")
    assertTrue(asuraApiUrl.startsWith("https://gg.asuracomic.net/api/series?"))
    assertTrue(asuraApiUrl.contains("name="))

    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.ASURA, "solo").contains("asuracomic.net/series"))
    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.MANGAMELON, "solo").contains("mangamelon.com"))
    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.MANGADEX, "solo").contains("mangadex.org/titles"))

    assertTrue(SourceParsers.isChallengeHtml("<html><head><title>Just a moment...</title></head><body>cf-turnstile</body></html>", 403))
    assertTrue(SourceParsers.isChallengeHtml("<html><body>Cloudflare rate limit</body></html>", 503))
    assertFalse(SourceParsers.isChallengeHtml("{\"result\":\"ok\",\"data\":[]}", 200))
    assertFalse(SourceParsers.isChallengeHtml("<html><title>AsuraComic</title><body>Series list</body></html>", 200))
  }

  @Test
  fun sourceParsersParseJsonAndMapExtractedCatalog() {
    val errJson = """{"result":"error","errors":[{"title":"Bad Request","detail":"Invalid query parameter"}]}"""
    assertEquals("Bad Request: Invalid query parameter", SourceParsers.extractMangaDexError(errJson))
    assertNull(SourceParsers.extractMangaDexError("""{"result":"ok","data":[]}"""))

    val asuraApiJson = """
      {"data":[{"slug":"solo-leveling-123","name":"Solo Leveling","thumb":"https://gg.asuracomic.net/storage/media/1.webp","status":{"name":"Completed"},"rating":4.9,"genres":[{"name":"Action"}]}]}
    """.trimIndent()
    val asuraParsed = SourceParsers.parseAsuraApiJson(asuraApiJson)
    assertEquals(1, asuraParsed.size)
    assertEquals("Solo Leveling", asuraParsed[0].title)
    assertEquals("ASURA", asuraParsed[0].sourceName)

    val melonAjaxJson = """
      {"success":true,"data":[{"title":"Return of the Mount Hua Sect","url":"https://mangamelon.com/manga/return-of-the-mount-hua-sect","img":"https://mangamelon.com/cover.jpg"}]}
    """.trimIndent()
    val melonParsed = SourceParsers.parseMangaMelonAjaxJson(melonAjaxJson)
    assertEquals(1, melonParsed.size)
    assertEquals("Return of the Mount Hua Sect", melonParsed[0].title)
    assertEquals("MANGAMELON", melonParsed[0].sourceName)

    val extractedJson = """
      [
        {"id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","title":"Omniscient Reader","url":"https://mangadex.org/title/aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","cover":"https://uploads.mangadex.org/covers/a/b.jpg"},
        {"title":"Random","url":"https://mangadex.org/title/random","cover":""}
      ]
    """.trimIndent()
    val mapped = SourceExtractionScripts.mapExtractedCatalogObjects(OnlineSource.MANGADEX, extractedJson)
    assertEquals(1, mapped.size)
    assertEquals("mdx-aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", mapped[0].id)
  }

  @Test
  fun sourceDiagnosticsFormatterIncludesStatuses() {
    val map = mapOf(
      OnlineSource.ASURA to SourceDiagnostic(
        source = OnlineSource.ASURA,
        state = SourceFetchState.NEEDS_VERIFICATION,
        method = SourceFetchMethod.WEBVIEW_DOM,
        httpStatus = 403,
        finalUrl = "https://asuracomic.net/series",
        pageTitle = "Just a moment...",
        summary = "Cloudflare verification required"
      ),
      OnlineSource.MANGADEX to SourceDiagnostic(
        source = OnlineSource.MANGADEX,
        state = SourceFetchState.SUCCESS,
        method = SourceFetchMethod.HTTP_API,
        itemCount = 16,
        httpStatus = 200,
        summary = "Loaded 16 titles"
      )
    )
    val report = SourceDiagnosticsFormatter.formatReport(map, browserUserAgent = "TestUA/1.0")
    assertTrue(report.contains("UA: TestUA/1.0"))
    assertTrue(report.contains("AsuraComic: Verify Needed"))
    assertTrue(report.contains("http=403"))
    assertTrue(report.contains("Cloudflare verification required"))
    assertTrue(report.contains("MangaDex: Ready"))
    assertTrue(report.contains("items=16"))
    assertEquals("asuracomic.net", SourceDiagnosticsFormatter.extractHost("https://www.asuracomic.net/series?page=1"))
  }
}
