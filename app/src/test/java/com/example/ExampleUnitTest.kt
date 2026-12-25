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
    assertTrue(AdBlockerEngine.isBlockedUrl("https://asurascans.com/ads/popunder.js"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://cdn.asurascans.com/asura-images/chapters/nano-machine/1/01.webp"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://api.asurascans.com/comics?page=1"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://asurascans.com/_astro/Reader.abc123.js"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://uploads.mangadex.org/data/abc/1.jpg"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://api.mangadex.org/manga?limit=16"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
    assertFalse(AdBlockerEngine.isBlockedUrl("https://mangamelon.com/manga/nano-machine/"))
  }

  @Test
  fun onlineSourceResolvesAllFreeSites() {
    assertEquals(OnlineSource.ASURA, OnlineSource.fromCode("ASURA"))
    assertEquals(OnlineSource.WEEBCENTRAL, OnlineSource.fromCode("WEEBCENTRAL"))
    assertEquals(OnlineSource.ANIMEPLANET, OnlineSource.fromCode("ANIMEPLANET"))
    assertEquals(OnlineSource.ANIMEPLANET, OnlineSource.fromCode("anime-planet"))
    assertEquals(OnlineSource.MANGAMELON, OnlineSource.fromCode("MANGAMELON"))
    assertEquals(OnlineSource.MANGADEX, OnlineSource.fromCode("MANGADEX"))
    assertEquals(OnlineSource.ALL, OnlineSource.fromCode("UNKNOWN"))
  }

  @Test
  fun searchQueryMatchesAndRanksNanoMachine() {
    val exactNano = sampleManga(
      id = "ap-nano",
      title = "Nano Machine",
      genres = "Action, Murim, Manhwa",
      comicType = "MANHWA",
      rating = 4.9f,
      sourceName = "ANIMEPLANET"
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
      "https://asurascans.com/comics/solo-max-level",
      com.example.data.remote.OnlineMangaService.deriveSeriesUrl(
        "https://asurascans.com/comics/solo-max-level/chapter/15"
      )
    )
    assertEquals(
      "https://asurascans.com/comics/solo-max-level",
      com.example.data.remote.OnlineMangaService.deriveSeriesUrl(
        "https://asurascans.com/comics/solo-max-level/15"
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
      altTitle = "Asura Scans Live • Korean Manhwa",
      synopsis = "Loaded live from Asura Scans."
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
      <script>self.__next_f.push([1,"{\"series\":[{\"id\":1,\"name\":\"Nano Machine\",\"genres\":[{\"id\":10,\"name\":\"Action\",\"slug\":\"action\"}],\"status\":{\"name\":\"Ongoing\"},\"slug\":\"nano-machine-a1b2c3\",\"thumb\":\"https://cdn.asurascans.com/asura-images/covers/999.webp\"},{\"id\":2,\"slug\":\"return-of-the-blossoming-blade-d4e5f6\",\"title\":\"Return of the Blossoming Blade\",\"cover\":\"https://cdn.asurascans.com/asura-images/covers/888.jpg\"}]}"])</script>
    """.trimIndent()

    val parsed = service.parseAsuraNextPayload(fakeNextHtml)
    assertEquals(2, parsed.size)
    assertEquals("Nano Machine", parsed[0].title)
    assertEquals("https://asurascans.com/comics/nano-machine-a1b2c3", parsed[0].sourceUrl)
    assertEquals("https://cdn.asurascans.com/asura-images/covers/999.webp", parsed[0].coverUrl)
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
    assertTrue(fullUrl.contains("availableTranslatedLanguage%5B%5D=en") || fullUrl.contains("availableTranslatedLanguage[]=en"))
    assertTrue(fullUrl.contains("Return%20of%20the%20Mount%20Hua%20Sect") || fullUrl.contains("Return+of+the+Mount+Hua+Sect"))

    val minimalUrl = SourceParsers.buildMangaDexSearchUrl(page = 1, query = "solo", comicType = "ALL", minimal = true)
    assertFalse(minimalUrl.contains("hasAvailableChapters"))
    assertFalse(minimalUrl.contains("contentRating"))
    assertTrue(minimalUrl.contains("availableTranslatedLanguage%5B%5D=en") || minimalUrl.contains("availableTranslatedLanguage[]=en"))

    val allLangUrl = SourceParsers.buildMangaDexSearchUrl(page = 1, query = "solo", comicType = "ALL", englishOnly = false)
    assertFalse(allLangUrl.contains("availableTranslatedLanguage"))

    val asuraApiUrl = SourceParsers.buildAsuraApiUrl(page = 1, query = "Nano Machine")
    assertTrue(asuraApiUrl.startsWith("https://api.asurascans.com/comics?"))
    assertTrue(asuraApiUrl.contains("search="))

    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.ASURA, "solo").contains("asurascans.com/browse"))
    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.MANGAMELON, "solo").contains("mangamelon.com"))
    val mdxVerifyUrl = SourceParsers.verifyUrlFor(OnlineSource.MANGADEX, "solo")
    assertTrue(mdxVerifyUrl.contains("mangadex.org/titles"))
    assertTrue(mdxVerifyUrl.contains("translatedLang=en"))

    assertTrue(SourceParsers.isChallengeHtml("<html><head><title>Just a moment...</title></head><body>cf-turnstile</body></html>", 403))
    assertTrue(SourceParsers.isChallengeHtml("<html><body>Cloudflare rate limit</body></html>", 503))
    assertFalse(SourceParsers.isChallengeHtml("{\"result\":\"ok\",\"data\":[]}", 200))
    assertFalse(SourceParsers.isChallengeHtml("<html><title>Asura Scans</title><body>Series list</body></html>", 200))
  }

  @Test
  fun sourceParsersParseJsonAndMapExtractedCatalog() {
    val errJson = """{"result":"error","errors":[{"title":"Bad Request","detail":"Invalid query parameter"}]}"""
    assertEquals("Bad Request: Invalid query parameter", SourceParsers.extractMangaDexError(errJson))
    assertNull(SourceParsers.extractMangaDexError("""{"result":"ok","data":[]}"""))

    val asuraApiJson = """
      {"data":[{"slug":"solo-leveling-123","name":"Solo Leveling","thumb":"https://cdn.asurascans.com/asura-images/covers/1.webp","status":{"name":"Completed"},"rating":4.9,"genres":[{"name":"Action"}]}]}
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
        finalUrl = "https://asurascans.com/browse",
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
    assertTrue(report.contains("Asura Scans: Verify Needed"))
    assertTrue(report.contains("http=403"))
    assertTrue(report.contains("Cloudflare verification required"))
    assertTrue(report.contains("MangaDex: Ready"))
    assertTrue(report.contains("items=16"))
    assertEquals("asurascans.com", SourceDiagnosticsFormatter.extractHost("https://www.asurascans.com/browse?page=1"))
  }

  @Test
  fun readerProgressHelperResolvesResumePageAndIndexes() {
    val helper = com.example.data.model.ReaderProgressHelper

    // Explicit page (e.g., tapping a history entry) always wins
    assertEquals(
      17,
      helper.resolveResumePage(
        requestedPage = 17,
        targetChapterId = "ch-2",
        targetChapterReadProgress = 5,
        targetChapterIsRead = false,
        targetChapterPageCount = 30,
        mangaLastReadChapterId = "ch-2",
        mangaLastReadPage = 12
      )
    )

    // Reopening the manga's last-read chapter resumes where the user left off
    assertEquals(
      24,
      helper.resolveResumePage(
        requestedPage = null,
        targetChapterId = "ch-5",
        targetChapterReadProgress = 24,
        targetChapterIsRead = false,
        targetChapterPageCount = 40,
        mangaLastReadChapterId = "ch-5",
        mangaLastReadPage = 24
      )
    )

    // Opening a different partially read chapter resumes its readProgressPage
    assertEquals(
      9,
      helper.resolveResumePage(
        requestedPage = null,
        targetChapterId = "ch-3",
        targetChapterReadProgress = 9,
        targetChapterIsRead = false,
        targetChapterPageCount = 35,
        mangaLastReadChapterId = "ch-5",
        mangaLastReadPage = 24
      )
    )

    // Re-opening a different already-finished chapter starts cleanly at page 1
    assertEquals(
      1,
      helper.resolveResumePage(
        requestedPage = null,
        targetChapterId = "ch-1",
        targetChapterReadProgress = 28,
        targetChapterIsRead = true,
        targetChapterPageCount = 28,
        mangaLastReadChapterId = "ch-5",
        mangaLastReadPage = 24
      )
    )

    // Webtoon index mapping accounts for header item at index 0
    assertEquals(1, helper.webtoonIndexToPage(0, 20))
    assertEquals(1, helper.webtoonIndexToPage(1, 20))
    assertEquals(7, helper.webtoonIndexToPage(7, 20))
    assertEquals(20, helper.webtoonIndexToPage(21, 20))
    assertEquals(0, helper.pageToWebtoonIndex(1, 20, hasBubbleAnchor = false))
    assertEquals(1, helper.pageToWebtoonIndex(1, 20, hasBubbleAnchor = true))
    assertEquals(12, helper.pageToWebtoonIndex(12, 20))

    // Slider rounding & clamping
    assertEquals(1, helper.sliderValueToPage(Float.NaN, 15))
    assertEquals(1, helper.sliderValueToPage(0.2f, 15))
    assertEquals(4, helper.sliderValueToPage(3.6f, 15))
    assertEquals(15, helper.sliderValueToPage(99f, 15))
  }

  @Test
  fun voiceReaderLogicParsesScriptJsonAndComputesProsody() {
    val json = """
      {
        "lines": [
          {"speaker": "Jin", "voiceArchetype": "HERO_MALE", "emotion": "SHOUTING", "bubbleType": "SHOUT", "text": "Watch out!", "boxY": 320},
          {"speaker": "", "voiceArchetype": "UNKNOWN", "emotion": "WHISPER", "bubbleType": "THOUGHT", "text": "Stay quiet...", "boxY": 1500},
          {"speaker": "Ghost", "text": "   "}
        ]
      }
    """.trimIndent()

    val script = com.example.voice.VoiceReaderLogic.parsePageScriptJson(json, "ch-9", 3, "ch-9_p3")
    assertEquals(2, script.lines.size)
    assertEquals("Jin", script.lines[0].speaker)
    assertEquals(com.example.voice.DialogueEmotion.SHOUTING, script.lines[0].emotion)
    assertEquals(com.example.voice.BubbleType.SHOUT, script.lines[0].bubbleType)
    assertEquals(320, script.lines[0].boxY)
    assertEquals("Narrator", script.lines[1].speaker)
    assertEquals(1000, script.lines[1].boxY)

    val shoutProsody = com.example.voice.VoiceReaderLogic.computeProsody(
      emotion = com.example.voice.DialogueEmotion.SHOUTING,
      bubbleType = com.example.voice.BubbleType.SHOUT,
      globalSpeed = 1.0f,
      emotionIntensity = 1.0f
    )
    val whisperProsody = com.example.voice.VoiceReaderLogic.computeProsody(
      emotion = com.example.voice.DialogueEmotion.WHISPER,
      bubbleType = com.example.voice.BubbleType.THOUGHT,
      globalSpeed = 1.0f,
      emotionIntensity = 1.0f
    )
    assertTrue(shoutProsody.pitch > whisperProsody.pitch)
    assertTrue(shoutProsody.speechRate > whisperProsody.speechRate)
    assertTrue(shoutProsody.pauseBeforeMs <= whisperProsody.pauseBeforeMs)
    assertTrue(com.example.voice.VoiceReaderLogic.buildStyleDirection(script.lines[0]).contains("shouting"))
  }

  @Test
  fun voiceReaderLogicAssignsDistinctVoicesAndRespectsOverrides() {
    val existingAi = mutableMapOf<String, String>()
    val v1 = com.example.voice.VoiceReaderLogic.assignAiVoice("jin", com.example.voice.VoiceArchetype.HERO_MALE, existingAi)
    existingAi["jin"] = v1
    val v2 = com.example.voice.VoiceReaderLogic.assignAiVoice("kai", com.example.voice.VoiceArchetype.HERO_MALE, existingAi)
    assertTrue(v1 != v2)
    assertEquals(
      "Kore",
      com.example.voice.VoiceReaderLogic.assignAiVoice("jin", com.example.voice.VoiceArchetype.HERO_MALE, existingAi, overrideVoice = "Kore")
    )

    val deviceVoices = listOf(
      com.example.voice.InstalledTtsVoice("en-us-local-a", "Local A", "en-US", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("en-us-local-b", "Local B", "en-US", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("en-us-net-c", "Net C", "en-US", 500, isNetworkRequired = true)
    )
    val existingAndroid = mutableMapOf<String, String?>()
    val a1 = com.example.voice.VoiceReaderLogic.assignAndroidVoice("jin", deviceVoices, existingAndroid)
    existingAndroid["jin"] = a1
    val a2 = com.example.voice.VoiceReaderLogic.assignAndroidVoice("kai", deviceVoices, existingAndroid)
    assertTrue(a1 != null && a2 != null && a1 != a2)
    assertFalse(a1 == "en-us-net-c" || a2 == "en-us-net-c")

    val customPool = listOf("af_heart", "am_adam", "af_bella")
    val existingCustom = mutableMapOf<String, String>()
    val c1 = com.example.voice.VoiceReaderLogic.assignCustomVoice("speaker_1", customPool, existingCustom)
    existingCustom["speaker_1"] = c1
    val c2 = com.example.voice.VoiceReaderLogic.assignCustomVoice("speaker_2", customPool, existingCustom)
    assertTrue(c1 != c2)
    assertEquals(
      "af_bella",
      com.example.voice.VoiceReaderLogic.assignCustomVoice("speaker_1", customPool, existingCustom, overrideVoice = "af_bella")
    )
  }

  @Test
  fun mangaOcrScriptBuilderSortsCleansAndInfersEmotions() {
    val builder = com.example.voice.MangaOcrScriptBuilder
    val blocks = listOf(
      com.example.voice.OcrTextBlock("https://asuracomic.net", 10, 10, 300, 40, 1000, 1600),
      com.example.voice.OcrTextBlock("WAIT FOR ME!", 680, 180, 920, 260, 1000, 1600),
      com.example.voice.OcrTextBlock("I'M ALREADY AT MAX HP.", 100, 200, 360, 280, 1000, 1600),
      com.example.voice.OcrTextBlock("[LEVEL UP!]", 300, 620, 700, 700, 1000, 1600),
      com.example.voice.OcrTextBlock("...", 450, 900, 490, 920, 1000, 1600),
      com.example.voice.OcrTextBlock("(I shouldn't move...)", 120, 1040, 420, 1120, 1000, 1600)
    )

    val rtlScript = builder.buildScript(blocks, "ch-1", 2, "ch-1_p2_OCR", com.example.voice.ReadingDirectionHint.RTL_MANGA)
    assertFalse(rtlScript.isSamplePlaceholder)
    assertEquals(com.example.voice.DialogueSourceMode.OFFLINE_OCR, rtlScript.sourceMode)
    assertEquals(4, rtlScript.lines.size)

    // In RTL manga, right bubble ("WAIT FOR ME!") reads before left bubble in the same row band
    assertEquals("Wait for me!", rtlScript.lines[0].text)
    assertEquals(com.example.voice.DialogueEmotion.SHOUTING, rtlScript.lines[0].emotion)
    assertEquals("I'm already at max HP.", rtlScript.lines[1].text)
    assertTrue(rtlScript.lines[0].speaker != rtlScript.lines[1].speaker)
    assertEquals("System", rtlScript.lines[2].speaker)
    assertEquals(com.example.voice.BubbleType.NARRATION, rtlScript.lines[2].bubbleType)
    assertEquals(com.example.voice.BubbleType.THOUGHT, rtlScript.lines[3].bubbleType)

    // Custom TTS helpers
    val json = com.example.voice.CustomTtsHttpClient.buildSpeechRequestJson("kokoro", "Hello \"world\"", "af_heart", 1.15f)
    assertTrue(json.contains("\"model\":\"kokoro\""))
    assertTrue(json.contains("\"voice\":\"af_heart\""))
    assertTrue(json.contains("\"response_format\":\"wav\""))
    assertEquals("mp3", com.example.voice.CustomTtsHttpClient.detectAudioExtension("audio/mpeg"))
    assertEquals("wav", com.example.voice.CustomTtsHttpClient.detectAudioExtension("audio/wav"))
    assertEquals("ogg", com.example.voice.CustomTtsHttpClient.detectAudioExtension("audio/ogg; codecs=opus"))

    val cfg = com.example.voice.CustomTtsConfig(
      endpointUrl = "http://127.0.0.1:8880/v1/audio/speech",
      voicesCsv = " af_heart , am_adam, af_heart , "
    )
    assertTrue(cfg.isConfigured)
    assertEquals(listOf("af_heart", "am_adam"), cfg.voiceList)
  }

  @Test
  fun asuraSearchFilterRejectsUnrelatedAndMatchesNanoMachine() {
    val unrelated = sampleManga("a-1", "Chronicles of the Demon Faction", "Action", "MANHWA", 4.5f, "ASURA")
      .copy(sourceUrl = "https://asurascans.com/comics/chronicles-of-the-demon-faction")
    val timeMachine = sampleManga("a-2", "Time Machine", "Sci-Fi", "MANHWA", 4.2f, "ASURA")
      .copy(sourceUrl = "https://asurascans.com/comics/time-machine")
    val exact = sampleManga("a-3", "Nano Machine", "Action, Martial Arts", "MANHWA", 4.9f, "ASURA")
      .copy(sourceUrl = "https://asurascans.com/comics/nano-machine")
    val slugOnly = sampleManga("a-4", "NM", "Action", "MANHWA", 4.4f, "ASURA")
      .copy(sourceUrl = "https://asurascans.com/comics/nano-machine")

    val filtered = SourceParsers.filterSearchCandidates(
      listOf(unrelated, timeMachine, exact, slugOnly),
      listOf("nano machine")
    )
    assertEquals(listOf("a-3", "a-4"), filtered.map { it.id })
    assertFalse(com.example.data.remote.OnlineMangaService.matchesSearchQuery(timeMachine, "nano machine"))
    assertFalse(com.example.data.remote.OnlineMangaService.matchesSearchQuery(unrelated, "nano machine"))

    val apiEntries = (1..29).map { i ->
      """{"slug":"random-series-$i","name":"Random Series $i","thumb":"https://cdn.asurascans.com/asura-images/covers/$i.webp"}"""
    } + """{"slug":"nano-machine","name":"Nano Machine","thumb":"https://cdn.asurascans.com/asura-images/covers/30.webp"}"""
    val apiParsed = SourceParsers.parseAsuraApiJson("""{"data":[${apiEntries.joinToString(",")}]}""")
    assertEquals(30, apiParsed.size)
    assertTrue(apiParsed.any { it.title == "Nano Machine" })

    val nextChunks = (1..29).map { i ->
      """{\"slug\":\"sidebar-item-$i-deadbe$i\",\"name\":\"Sidebar Item $i\"}"""
    } + """{\"slug\":\"nano-machine-5b3f8c21\",\"name\":\"Nano Machine\"}"""
    val nextHtml = """<script>self.__next_f.push([1,"${nextChunks.joinToString(",")}"])</script>"""
    val nextParsed = com.example.data.remote.OnlineMangaService().parseAsuraNextPayload(nextHtml, maxResults = 120)
    assertEquals(30, nextParsed.size)
    assertTrue(nextParsed.any { it.title == "Nano Machine" })
  }

  @Test
  fun mangaMelonChapterParsingHandlesSeasonsTeasersAndPostIds() {
    assertEquals(
      45f,
      SourceParsers.extractChapterNumber("https://mangamelon.com/manga/nano-machine/season-1-read/", "Season 1 - Chapter 45")
    )
    assertEquals(
      10.5f,
      SourceParsers.extractChapterNumber("https://mangamelon.com/manga/nano-machine/chapter-10-5/", "Chapter 10.5")
    )
    assertEquals(
      23f,
      SourceParsers.extractChapterNumber("https://mangamelon.com/manga/nano-machine/23", "1 day ago")
    )
    assertNull(
      SourceParsers.extractChapterNumber("https://mangamelon.com/manga/nano-machine/latest/", "1 day ago")
    )

    assertEquals(
      "9876",
      SourceParsers.extractWordPressPostId("""<div id="manga-chapters-holder" data-id="9876"></div>""")
    )
    assertEquals(
      "5432",
      SourceParsers.extractWordPressPostId("""<body class="wp-manga-template postid-5432 single">""")
    )
    assertEquals(3, SourceParsers.pickBestChapterList(listOf("ch1"), listOf("ch1", "ch2", "ch3")).size)

    val manga = sampleManga("melon-nm", "Nano Machine", "Action", "MANHWA", 4.8f, "MANGAMELON")
      .copy(sourceUrl = "https://mangamelon.com/manga/nano-machine/")
    val html = """
      <a href="/manga/nano-machine/chapter-1/">Read First</a>
      <ul class="main">
        <li class="wp-manga-chapter"><a href="/manga/nano-machine/season-1-chapter-1/">Season 1 - Chapter 1: Awakening</a></li>
        <li class="wp-manga-chapter"><a href="/manga/nano-machine/season-1-chapter-2/">Season 1 - Chapter 2: Test</a></li>
        <li class="wp-manga-chapter"><a href="/manga/nano-machine/season-1-chapter-45/">Season 1 - Chapter 45</a></li>
      </ul>
      <aside class="sidebar">
        <a href="/manga/other-series/chapter-99/">Chapter 99</a>
      </aside>
    """.trimIndent()
    val parsed = com.example.data.remote.OnlineMangaService().parseMadaraChapters(
      html = html,
      manga = manga,
      baseOrigin = "https://mangamelon.com",
      sourceLabel = "MangaMelon",
      seriesSlug = "nano-machine"
    )
    assertEquals(listOf(1f, 2f, 45f), parsed.map { it.chapterNumber }.sorted())
    val ch1 = parsed.first { it.chapterNumber == 1f }
    assertFalse(ch1.title.equals("Read First", ignoreCase = true))
    assertTrue(parsed.none { it.sourceUrl?.contains("other-series") == true })
  }

  @Test
  fun mangaDexLocalizationPrefersEnglishTitleAltAndDescription() {
    val resolvedEnFromAlt = SourceParsers.resolveMangaDexTitle(
      titleMap = mapOf("ko" to "나노 마신", "ko-ro" to "Nano Masin"),
      altTitles = listOf(
        mapOf("ru" to "Наномашины"),
        mapOf("en" to "Nano Machine")
      )
    )
    assertEquals("Nano Machine", resolvedEnFromAlt)

    val resolvedRoman = SourceParsers.resolveMangaDexTitle(
      titleMap = mapOf("ja" to "進撃の巨人"),
      altTitles = listOf(
        mapOf("ru" to "Атака титанов"),
        mapOf("ja-ro" to "Shingeki no Kyojin")
      )
    )
    assertEquals("Shingeki no Kyojin", resolvedRoman)

    assertEquals(
      "English summary here.",
      SourceParsers.resolveMangaDexEnglishDescription(
        mapOf("ru" to "Русское описание", "en" to "English summary here.")
      )
    )
    assertNull(
      SourceParsers.resolveMangaDexEnglishDescription(
        mapOf("ru" to "Русское описание", "ar" to "وصف عربي")
      )
    )

    val readableAlts = SourceParsers.collectMangaDexReadableAltTitles(
      primaryTitle = "Nano Machine",
      titleMap = mapOf("ko" to "나노 마신", "ko-ro" to "Nano Masin"),
      altTitles = listOf(
        mapOf("ru" to "Наномашины"),
        mapOf("ar" to "آلة النانو"),
        mapOf("en" to "Nano Machine"),
        mapOf("en" to "Nano Demon God")
      )
    )
    assertTrue(readableAlts.contains("Nano Masin"))
    assertTrue(readableAlts.contains("Nano Demon God"))
    assertFalse(readableAlts.contains("Nano Machine"))
    assertTrue(readableAlts.none { it.contains("나노") || it.contains("Нано") || it.contains("آلة") })
  }

  @Test
  fun asuraChapterUrlNormalizationMigratesLegacyAndPreservesLiveSlugs() {
    val parser = com.example.data.remote.AsuraChapterParser
    val liveSeriesUrl = "https://asurascans.com/comics/nano-machine-5b3f8c21"
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21/chapter/240",
      parser.normalizeAsuraChapterUrl("nano-machine-5b3f8c21/chapter/240", liveSeriesUrl)
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21/chapter/240",
      parser.normalizeAsuraChapterUrl("/comics/nano-machine-5b3f8c21/chapter/240/", liveSeriesUrl)
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21/chapter/240",
      parser.normalizeAsuraChapterUrl("chapter/240", liveSeriesUrl)
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21/chapter/240",
      parser.normalizeAsuraChapterUrl("https://asurascans.com/nano-machine-5b3f8c21/chapter/240", liveSeriesUrl)
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21/chapter/240",
      parser.normalizeAsuraChapterUrl("https://asurascans.com/series/comics/nano-machine-5b3f8c21/chapter/240", liveSeriesUrl)
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21/240",
      parser.normalizeAsuraChapterUrl("240", liveSeriesUrl)
    )

    // Legacy asuracomic.net URLs migrate onto asurascans.com/comics/<baseSlug>
    assertEquals(
      "https://asurascans.com/comics/nano-machine",
      parser.migrateLegacySeriesUrl("https://asuracomic.net/series/nano-machine-5b3f8c21")
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine-5b3f8c21",
      parser.migrateLegacySeriesUrl(liveSeriesUrl)
    )
    assertEquals(
      "https://asurascans.com/comics/nano-machine/chapter/240",
      parser.normalizeAsuraChapterUrl("https://asuracomic.net/series/nano-machine-5b3f8c21/chapter/240", liveSeriesUrl)
    )

    assertTrue(parser.isMalformedAsuraChapterUrl("https://asurascans.com/nano-machine/chapter/240"))
    assertTrue(parser.isMalformedAsuraChapterUrl("https://asurascans.com/series/comics/nano-machine/chapter/240"))
    assertTrue(parser.isMalformedAsuraChapterUrl("https://asuracomic.net/series/nano-machine-5b3f8c21/chapter/240"))
    assertFalse(parser.isMalformedAsuraChapterUrl("https://asurascans.com/comics/nano-machine/chapter/240"))
    assertFalse(parser.isMalformedAsuraChapterUrl("https://asurascans.com/comics/nano-machine/240"))
    assertTrue(parser.isChapterPageUrl("https://asurascans.com/comics/nano-machine/chapter/240"))
    assertTrue(parser.isChapterPageUrl("https://asurascans.com/comics/nano-machine/240"))
    assertFalse(parser.isChapterPageUrl("https://asurascans.com/comics/nano-machine"))

    val manga = sampleManga("asura-nm", "Nano Machine", "Action", "MANHWA", 4.9f, "ASURA")
      .copy(sourceUrl = liveSeriesUrl)
    val html = """
      <a href="/comics/nano-machine-5b3f8c21/chapter/1">Chapter 1</a>
      <a href="/comics/nano-machine-deadbeef/chapter/2">Chapter 2</a>
      <a href="/comics/nano-machine-5b3f8c21/3">Chapter 3</a>
      <a href="/comics/other-comic-11223344/chapter/99">Chapter 99</a>
    """.trimIndent()
    val parsed = com.example.data.remote.OnlineMangaService().parseAsuraChaptersHtml(html, manga)
    assertEquals(listOf(1f, 2f, 3f), parsed.map { it.chapterNumber })
    assertEquals("https://asurascans.com/comics/nano-machine-5b3f8c21/chapter/1", parsed[0].sourceUrl)
    assertEquals("https://asurascans.com/comics/nano-machine-5b3f8c21/3", parsed[2].sourceUrl)
    assertTrue(parsed.none { it.sourceUrl?.contains("other-comic") == true })
  }

  @Test
  fun asuraChapterPageParserIgnoresGlobalSeriesCoversAndHandlesSplitRscChunks() {
    val coverUrlsInHtml = (1..15).map { i ->
      "https://cdn.asurascans.com/storage/media/${1000 + i}/conversions/01JCOVER$i-optimized.webp"
    }
    val seriesJson = (1..15).joinToString(",") { i ->
      """{\"id\":$i,\"slug\":\"other-series-$i\",\"name\":\"Other Series $i\",\"thumb\":\"https:\/\/cdn.asurascans.com\/storage\/media\/${1000 + i}\/conversions\/01JCOVER$i-optimized.webp\"}"""
    }
    val page1 = "https://cdn.asurascans.com/asura-images/chapters/nano-machine/240/01.webp"
    val page2 = "https://cdn.asurascans.com/asura-images/chapters/nano-machine/240/02.webp"
    val page3 = "https://cdn.asurascans.com/asura-images/chapters/nano-machine/240/03.webp"

    // Split the "pages" array right across two self.__next_f.push chunks and intentionally scramble `order`
    val htmlWithSplitRsc = """
      <html>
        <head>
          <meta property="og:image" content="${coverUrlsInHtml.first()}" />
        </head>
        <body>
          <a href="/comics/other-series-1"><img src="${coverUrlsInHtml[0]}" alt="Other Series 1 poster" /></a>
          <a href="/comics/other-series-2"><img src="${coverUrlsInHtml[1]}" alt="Other Series 2" /></a>
          <script>self.__next_f.push([1,"1:{\"series\":[$seriesJson]}\n"])</script>
          <script>self.__next_f.push([1,"5:{\"chapter\":{\"name\":240,\"pages\":[{\"order\":3,\"url\":\"$page3\"},{\"order\":1,"])</script>
          <script>self.__next_f.push([1,"\"url\":\"$page1\"},{\"order\":2,\"url\":\"$page2\"}]}}"])</script>
        </body>
      </html>
    """.trimIndent()

    val pages = com.example.data.remote.AsuraChapterParser.parseChapterPagesFromHtml(
      html = htmlWithSplitRsc,
      knownCoverUrls = listOf(coverUrlsInHtml.first()),
      expectedChapterNumber = 240f
    )
    assertEquals(listOf(page1, page2, page3), pages)

    // Page containing ONLY manga covers (e.g., locked chapter or unrelated page) must return emptyList, NEVER covers!
    val coversOnlyHtml = """
      <html>
        <head><meta property="og:image" content="${coverUrlsInHtml.first()}" /></head>
        <body>
          <div class="grid">
            ${coverUrlsInHtml.mapIndexed { idx, u -> """<a href="/comics/manga-$idx"><img src="$u" alt="Manga $idx" /></a>""" }.joinToString("\n")}
          </div>
          <script>self.__next_f.push([1,"1:{\"series\":[$seriesJson]}"])</script>
        </body>
      </html>
    """.trimIndent()
    assertTrue(com.example.data.remote.AsuraChapterParser.parseChapterPagesFromHtml(coversOnlyHtml).isEmpty())

    // Explicit `alt="chapter page N"` fallback excludes cover cards and orders numerically
    val altImgsHtml = """
      <html>
        <body>
          <a href="/comics/other-series-1"><img src="${coverUrlsInHtml[0]}" alt="Other Series 1 poster" /></a>
          <div class="w-full mx-auto">
            <img src="$page2" alt="chapter page 2" />
            <img src="$page1" alt="chapter page 1" />
          </div>
        </body>
      </html>
    """.trimIndent()
    assertEquals(listOf(page1, page2), com.example.data.remote.AsuraChapterParser.parseChapterPagesFromHtml(altImgsHtml))

    // Poisoned cache detection matches cover variants and legacy asuracomic.net cached URLs
    assertTrue(
      com.example.data.remote.AsuraChapterParser.isLikelyPoisonedPageCache(
        chapterUrl = "https://asurascans.com/comics/nano-machine/chapter/240",
        cachedUrls = listOf("https://cdn.asurascans.com/storage/media/1001/conversions/01JCOVER1-optimized.webp"),
        knownCoverUrls = listOf("https://cdn.asurascans.com/storage/media/1001/conversions/01JCOVER1-thumb-small.webp")
      )
    )
    assertTrue(
      com.example.data.remote.AsuraChapterParser.isLikelyPoisonedPageCache(
        chapterUrl = "https://asurascans.com/comics/nano-machine/chapter/240",
        cachedUrls = listOf("https://gg.asuracomic.net/storage/media/900101/01.webp"),
        knownCoverUrls = emptyList()
      )
    )
    assertFalse(
      com.example.data.remote.AsuraChapterParser.isLikelyPoisonedPageCache(
        chapterUrl = "https://asurascans.com/comics/nano-machine/chapter/240",
        cachedUrls = listOf(page1, page2, page3),
        knownCoverUrls = coverUrlsInHtml
      )
    )
  }

  @Test
  fun asuraCatalogHtmlParsesComicsAndExcludesNovels() {
    val html = """
      <div class="grid">
        <a href="/comics/nano-machine"><img src="https://cdn.asurascans.com/asura-images/covers/nm.webp" alt="Nano Machine" /><h3>Nano Machine</h3></a>
        <a href="/novels/nano-machine-novel"><img src="https://cdn.asurascans.com/asura-images/covers/nm-novel.webp" alt="Nano Machine Novel" /><h3>Nano Machine Novel</h3></a>
        <a href="/comics/nano-machine/chapter/240">Chapter 240</a>
        <a href="/comics/nano-machine/241">Chapter 241</a>
      </div>
    """.trimIndent()
    val parsed = com.example.data.remote.OnlineMangaService().parseAsuraCatalogHtml(html)
    assertEquals(1, parsed.size)
    assertEquals("Nano Machine", parsed[0].title)
    assertEquals("https://asurascans.com/comics/nano-machine", parsed[0].sourceUrl)
  }

  @Test
  fun asuraParserDecodesAstroIslandPropsAndExcludesCovers() {
    val cover = "https://cdn.asurascans.com/storage/media/500/poster.webp"
    val p1 = "https://cdn.asurascans.com/asura-images/chapters/nano-machine/12/01.webp"
    val p2 = "https://cdn.asurascans.com/asura-images/chapters/nano-machine/12/02.webp"
    val rawProps = """{"cover":[0,"$cover"],"chapter":[0,{"number":[0,12],"pages":[1,[[0,{"order":[0,2],"url":[0,"$p2"]}],[0,{"order":[0,1],"url":[0,"$p1"]}]]]}]}"""
    val encodedProps = rawProps.replace("\"", "&quot;")
    val html = """
      <html>
        <body>
          <a href="/comics/other"><img src="$cover" alt="Other cover" /></a>
          <astro-island component-url="/_astro/ChapterReader.js" props="$encodedProps"></astro-island>
        </body>
      </html>
    """.trimIndent()
    assertEquals(
      listOf(p1, p2),
      com.example.data.remote.AsuraChapterParser.parseChapterPagesFromHtml(html)
    )
  }

  @Test
  fun asuraParserResolvesNextRscReferencesAndUnwrapsNextImage() {
    val p1 = "https://cdn.asurascans.com/asura-images/chapters/nm/5/01.webp"
    val p2 = "https://cdn.asurascans.com/asura-images/chapters/nm/5/02.webp"
    val html = """
      <script>self.__next_f.push([1,"2a:[{\"order\":2,\"url\":\"$p2\"},{\"order\":1,\"url\":\"$p1\"}]\n"])</script>
      <script>self.__next_f.push([1,"5:{\"chapter\":{\"number\":5,\"pages\":\"\$2a\"}}\n"])</script>
    """.trimIndent()
    assertEquals(
      listOf(p1, p2),
      com.example.data.remote.AsuraChapterParser.parseChapterPagesFromHtml(html, expectedChapterNumber = 5f)
    )
    assertEquals(
      p1,
      com.example.data.remote.AsuraChapterParser.normalizeMediaUrl(
        "/_next/image?url=https%3A%2F%2Fcdn.asurascans.com%2Fasura-images%2Fchapters%2Fnm%2F5%2F01.webp&w=1080&q=75"
      )
    )
  }

  @Test
  fun asuraParserUsesFilenameScopedJunkTokensAndDetectsLockedChapters() {
    val parser = com.example.data.remote.AsuraChapterParser
    assertFalse(parser.isCoverOrJunkUrl("https://cdn.asurascans.com/asura-images/chapters/banner-of-the-stars/12/01.webp"))
    assertFalse(parser.isCoverOrJunkUrl("https://cdn.asurascans.com/asura-images/chapters/icon-of-sin/1/02.webp"))
    assertTrue(parser.isCoverOrJunkUrl("https://cdn.asurascans.com/asura-images/covers/banner-of-the-stars.webp"))
    assertTrue(parser.isCoverOrJunkUrl("https://cdn.asurascans.com/asura-images/chapters/nm/1/01-thumb-small.webp"))

    assertTrue(parser.detectLockedOrEarlyAccess("<div>This chapter is locked. Subscribe to Asura Plus for early access.</div>"))
    assertTrue(parser.detectLockedOrEarlyAccess("<p>Available to read for free in 3 hours</p>"))
    assertFalse(parser.detectLockedOrEarlyAccess("<h1>Nano Machine - Chapter 240</h1><p>Next Chapter</p>"))
  }

  @Test
  fun coverScaleAdaptsToMismatchedPostersAndCropsStandardPortraits() {
    val frameW = com.example.ui.components.MANGA_POSTER_ASPECT_RATIO * 1000f
    val frameH = 1000f
    val adaptive = com.example.ui.components.CoverFitMode.ADAPTIVE
    val crop = com.example.ui.components.ResolvedCoverScale.CROP
    val fit = com.example.ui.components.ResolvedCoverScale.FIT_WITH_BACKDROP

    // Standard portrait ratios (5:7, 3:4, 2:3) fill edge-to-edge
    assertEquals(crop, com.example.ui.components.resolveCoverScale(500, 700, frameW, frameH, adaptive))
    assertEquals(crop, com.example.ui.components.resolveCoverScale(600, 800, frameW, frameH, adaptive))
    assertEquals(crop, com.example.ui.components.resolveCoverScale(600, 900, frameW, frameH, adaptive))

    // Square, landscape banner, and ultra-tall posters fit completely over a backdrop
    assertEquals(fit, com.example.ui.components.resolveCoverScale(500, 500, frameW, frameH, adaptive))
    assertEquals(fit, com.example.ui.components.resolveCoverScale(1280, 720, frameW, frameH, adaptive))
    assertEquals(fit, com.example.ui.components.resolveCoverScale(450, 800, frameW, frameH, adaptive))

    // Explicit fit mode overrides
    assertEquals(crop, com.example.ui.components.resolveCoverScale(1280, 720, frameW, frameH, com.example.ui.components.CoverFitMode.CROP))
    assertEquals(fit, com.example.ui.components.resolveCoverScale(500, 700, frameW, frameH, com.example.ui.components.CoverFitMode.FIT))

    // Compact thumbnail tolerance (1.32f) keeps 9:16 cropped while still fitting 1:1 square
    assertEquals(crop, com.example.ui.components.resolveCoverScale(450, 800, frameW, frameH, adaptive, maxCropMismatch = 1.32f))
    assertEquals(fit, com.example.ui.components.resolveCoverScale(500, 500, frameW, frameH, adaptive, maxCropMismatch = 1.32f))
  }

  @Test
  fun srcsetPickerPrefersLargestNonSquareCover() {
    assertEquals(
      "https://ex.com/a-350x476.jpg",
      com.example.data.remote.OnlineMangaService.pickBestSrcsetUrl(
        "https://ex.com/a-110x150.jpg 110w, https://ex.com/a-150x150.jpg 150w, https://ex.com/a-350x476.jpg 350w"
      )
    )
    assertEquals(
      "https://ex.com/a-600x600.jpg",
      com.example.data.remote.OnlineMangaService.pickBestSrcsetUrl(
        "https://ex.com/a-150x150.jpg 150w, https://ex.com/a-600x600.jpg 600w"
      )
    )
    assertEquals(
      "https://ex.com/a-200x280.jpg",
      com.example.data.remote.OnlineMangaService.pickBestSrcsetUrl(
        "https://ex.com/a-400x400.jpg 400w, https://ex.com/a-200x280.jpg 200w"
      )
    )
    assertEquals(
      "https://ex.com/a-2x.jpg",
      com.example.data.remote.OnlineMangaService.pickBestSrcsetUrl(
        "data:image/gif;base64,R0lGODlh 100w, https://ex.com/a-1x.jpg 1x, https://ex.com/a-2x.jpg 2x"
      )
    )
    assertEquals(null, com.example.data.remote.OnlineMangaService.pickBestSrcsetUrl("   "))
  }

  @Test
  fun backupCodecRoundTripsPayloadAndPreservesOptions() {
    val manga = com.example.data.local.MangaEntity(
      id = "asura-nano",
      title = "Nano Machine",
      altTitle = "Nanomachine",
      author = "Han-Joong-Wueol-Ya",
      artist = "Guem-Gang-Bul-Gae",
      coverDrawableName = "",
      coverUrl = "https://cdn.asurascans.com/asura-images/covers/nm.webp",
      sourceName = "ASURA",
      sourceUrl = "https://asurascans.com/comics/nano-machine",
      synopsis = "Murim martial arts story.",
      genres = "Action, Murim",
      comicType = "MANHWA",
      status = "Ongoing",
      rating = 9.4f,
      views = "12M",
      isFavorite = true,
      readingStatus = "READING",
      lastReadChapterId = "asura-nano-ch-42",
      lastReadChapterNum = 42f,
      lastReadPage = 14,
      totalChapters = 240,
      lastReadTimestamp = 1_765_000_000_000L,
      downloadedChaptersCount = 5,
      storageSizeBytes = 99_000L
    )
    val chapter = com.example.data.local.ChapterEntity(
      id = "asura-nano-ch-42",
      mangaId = "asura-nano",
      chapterNumber = 42f,
      title = "Chapter 42",
      pageCount = 28,
      releaseDate = "2026-01-01",
      sourceUrl = "https://asurascans.com/comics/nano-machine/chapter/42",
      pageUrlsJson = """["file:///data/secret"]""",
      isRead = false,
      readProgressPage = 14,
      isDownloaded = true,
      downloadProgress = 1f,
      downloadSizeBytes = 20_000L,
      downloadTimestamp = 1234L
    )
    val hist = com.example.data.local.HistoryEntity(
      id = 77L,
      mangaId = "asura-nano",
      mangaTitle = "Nano Machine",
      chapterId = "asura-nano-ch-42",
      chapterNumber = 42f,
      page = 14,
      readTimestamp = 1_765_000_000_000L,
      genres = "Action, Murim"
    )
    val prefs = com.example.data.backup.BackupPreferences(
      readerMode = com.example.data.model.ReaderMode.MANGA_RTL,
      readerBackground = com.example.data.model.ReaderBackground.SEPIA,
      readerBrightness = 0.72f,
      pageTransitionStyle = com.example.data.model.PageTransitionStyle.SMOOTH_SLIDE,
      targetTranslationLang = com.example.data.model.TargetLanguage.JAPANESE,
      amoledModeEnabled = false,
      isOfflineOnlyMode = true
    )
    val payload = com.example.data.backup.BackupPayload(
      appVersion = "1.0",
      exportedAt = 1_765_000_123_456L,
      includeLibrary = true,
      includeProgress = true,
      includePreferences = true,
      mangas = listOf(manga),
      chapters = listOf(chapter),
      history = listOf(hist),
      preferences = prefs
    )

    val json = com.example.data.backup.LibraryBackupCodec.encode(payload)
    // Must never serialize volatile page caches, file:// URLs, or download flags
    assertFalse(json.contains("pageUrlsJson"))
    assertFalse(json.contains("file:///data/secret"))
    assertFalse(json.contains("downloadedChaptersCount"))

    val decoded = com.example.data.backup.LibraryBackupCodec.decode(json)
    assertTrue(decoded is com.example.data.backup.BackupParseResult.Success)
    val ok = (decoded as com.example.data.backup.BackupParseResult.Success).payload
    assertEquals(0, decoded.skippedCount)
    assertEquals(1_765_000_123_456L, ok.exportedAt)
    assertEquals(1, ok.mangas.size)
    assertEquals("Nano Machine", ok.mangas[0].title)
    assertTrue(ok.mangas[0].isFavorite)
    assertEquals("READING", ok.mangas[0].readingStatus)
    assertEquals(0, ok.mangas[0].downloadedChaptersCount)
    assertEquals(0L, ok.mangas[0].storageSizeBytes)
    assertEquals(1, ok.chapters.size)
    assertFalse(ok.chapters[0].isDownloaded)
    assertEquals(null, ok.chapters[0].pageUrlsJson)
    assertEquals(14, ok.chapters[0].readProgressPage)
    assertEquals(1, ok.history.size)
    assertEquals(0L, ok.history[0].id)
    assertEquals(prefs, ok.preferences)

    // Library-only export omits progress and preferences
    val libOnlyJson = com.example.data.backup.LibraryBackupCodec.encode(
      payload.copy(includeProgress = false, includePreferences = false)
    )
    val libOnly = (com.example.data.backup.LibraryBackupCodec.decode(libOnlyJson) as com.example.data.backup.BackupParseResult.Success).payload
    assertTrue(libOnly.includeLibrary)
    assertFalse(libOnly.includeProgress)
    assertFalse(libOnly.includePreferences)
    assertTrue(libOnly.chapters.isEmpty())
    assertTrue(libOnly.history.isEmpty())
    assertEquals(null, libOnly.preferences)
    assertEquals(null, libOnly.mangas[0].lastReadChapterId)
  }

  @Test
  fun backupCodecRejectsInvalidFilesAndSanitizesUntrustedFields() {
    val codec = com.example.data.backup.LibraryBackupCodec
    assertTrue(codec.decode("") is com.example.data.backup.BackupParseResult.Error)
    assertTrue(codec.decode("{not-json") is com.example.data.backup.BackupParseResult.Error)
    assertTrue(codec.decode("""{"name":"some-other-app","version":"1.0"}""") is com.example.data.backup.BackupParseResult.Error)
    assertTrue(codec.decode("""{"app":"KuroManga","schemaVersion":99,"mangas":[]}""") is com.example.data.backup.BackupParseResult.Error)

    // Bounded reader rejects oversized streams without reading past the limit
    val tooBig = "a".repeat(64).byteInputStream()
    assertEquals(null, codec.readBoundedUtf8(tooBig, maxBytes = 32))
    assertEquals("hello", codec.readBoundedUtf8("hello".byteInputStream(), maxBytes = 32))

    // Display name strips traversal slashes and control characters
    assertEquals(".._.._backup.json", codec.sanitizeDisplayName("../../back\nup.json"))
    assertEquals("Selected backup", codec.sanitizeDisplayName("   \u0000  "))

    val untrusted = """
      {
        "app": "KuroManga",
        "schemaVersion": 1,
        "mangas": [
          {
            "id": "seed-1",
            "title": "Old Local Seed",
            "sourceName": "LOCAL",
            "isFavorite": true
          },
          {
            "id": "asura-1",
            "title": "Return of Mount Hua",
            "sourceName": "ASURA",
            "sourceUrl": "https://asuracomic.net/series/return-of-mount-hua-12ab34cd",
            "coverUrl": "javascript:alert(1)",
            "coverDrawableName": "../etc/passwd",
            "rating": 999.0,
            "isFavorite": true,
            "readingStatus": "READING"
          },
          {
            "id": "ssrf-1",
            "title": "Loopback Test",
            "sourceName": "MANGADEX",
            "sourceUrl": "http://127.0.0.1:8080/admin",
            "coverUrl": "http://169.254.169.254/latest/meta-data"
          }
        ],
        "chapters": [
          {
            "id": "asura-1-ch-5",
            "mangaId": "asura-1",
            "chapterNumber": 5,
            "title": "Ch 5",
            "sourceUrl": "https://asuracomic.net/series/return-of-mount-hua-12ab34cd/chapter/5",
            "pageUrlsJson": "[\"https://evil.example/1.jpg\"]",
            "isDownloaded": true,
            "isRead": true,
            "readProgressPage": 20
          }
        ],
        "preferences": {
          "readerMode": "UNKNOWN_MODE",
          "readerBrightness": 5.5
        }
      }
    """.trimIndent()

    val res = codec.decode(untrusted) as com.example.data.backup.BackupParseResult.Success
    assertEquals(1, res.skippedCount) // LOCAL skipped
    assertEquals(2, res.payload.mangas.size)

    val m1 = res.payload.mangas.first { it.id == "asura-1" }
    assertEquals("https://asurascans.com/comics/return-of-mount-hua", m1.sourceUrl)
    assertEquals(null, m1.coverUrl)
    assertEquals("", m1.coverDrawableName)
    assertEquals(10f, m1.rating, 0.001f)

    val m2 = res.payload.mangas.first { it.id == "ssrf-1" }
    assertEquals(null, m2.sourceUrl)
    assertEquals(null, m2.coverUrl)

    val ch = res.payload.chapters.single()
    assertFalse(ch.isDownloaded)
    assertEquals(null, ch.pageUrlsJson)
    assertTrue(ch.sourceUrl?.contains("asurascans.com") == true)

    assertEquals(com.example.data.model.ReaderMode.WEBTOON, res.payload.preferences?.readerMode)
    assertEquals(1.0f, res.payload.preferences?.readerBrightness ?: 0f, 0.001f)
  }

  @Test
  fun backupCodecMergeAndReplacePreserveDownloadsAndPickNewerProgress() {
    val codec = com.example.data.backup.LibraryBackupCodec
    val existingManga = com.example.data.local.MangaEntity(
      id = "m1",
      title = "Solo Leveling",
      altTitle = "",
      author = "Chugong",
      artist = "Dubu",
      coverDrawableName = "",
      coverUrl = "https://cdn.example/live.webp",
      sourceName = "ASURA",
      sourceUrl = "https://asurascans.com/comics/solo-leveling",
      synopsis = "Live synopsis",
      genres = "Action",
      comicType = "MANHWA",
      status = "Completed",
      rating = 9.5f,
      views = "50M",
      isFavorite = true,
      readingStatus = "READING",
      lastReadChapterId = "m1-ch-10",
      lastReadChapterNum = 10f,
      lastReadPage = 5,
      totalChapters = 179,
      lastReadTimestamp = 2_000L,
      downloadedChaptersCount = 3,
      storageSizeBytes = 12_345_678L
    )
    val incomingOlder = existingManga.copy(
      coverUrl = "https://cdn.example/old.webp",
      isFavorite = false,
      readingStatus = "PLAN_TO_READ",
      lastReadChapterId = "m1-ch-4",
      lastReadChapterNum = 4f,
      lastReadPage = 2,
      lastReadTimestamp = 1_000L,
      downloadedChaptersCount = 0,
      storageSizeBytes = 0L
    )
    val incomingNewer = incomingOlder.copy(
      readingStatus = "COMPLETED",
      lastReadChapterId = "m1-ch-179",
      lastReadChapterNum = 179f,
      lastReadPage = 40,
      lastReadTimestamp = 5_000L
    )

    val mergedOlder = codec.mergeManga(existingManga, incomingOlder, includeLibrary = true, includeProgress = true)
    assertTrue(mergedOlder.isFavorite)
    assertEquals("READING", mergedOlder.readingStatus)
    assertEquals("m1-ch-10", mergedOlder.lastReadChapterId)
    assertEquals(3, mergedOlder.downloadedChaptersCount)
    assertEquals(12_345_678L, mergedOlder.storageSizeBytes)

    val mergedNewer = codec.mergeManga(existingManga, incomingNewer, includeLibrary = true, includeProgress = true)
    assertTrue(mergedNewer.isFavorite)
    assertEquals("COMPLETED", mergedNewer.readingStatus)
    assertEquals("m1-ch-179", mergedNewer.lastReadChapterId)
    assertEquals(40, mergedNewer.lastReadPage)
    assertEquals(3, mergedNewer.downloadedChaptersCount)

    val replaced = codec.replaceManga(existingManga, incomingOlder, includeLibrary = true, includeProgress = true)
    assertFalse(replaced.isFavorite)
    assertEquals("PLAN_TO_READ", replaced.readingStatus)
    assertEquals("m1-ch-4", replaced.lastReadChapterId)
    assertEquals(3, replaced.downloadedChaptersCount)
    assertEquals(12_345_678L, replaced.storageSizeBytes)

    val existingCh = com.example.data.local.ChapterEntity(
      id = "m1-ch-10",
      mangaId = "m1",
      chapterNumber = 10f,
      title = "Ch 10",
      pageCount = 25,
      releaseDate = "",
      pageUrlsJson = """["local/1.jpg"]""",
      isRead = true,
      readProgressPage = 25,
      isDownloaded = true,
      downloadProgress = 1f,
      downloadSizeBytes = 5_000L,
      downloadTimestamp = 999L
    )
    val incomingCh = existingCh.copy(
      pageUrlsJson = null,
      isRead = false,
      readProgressPage = 3,
      isDownloaded = false,
      downloadSizeBytes = 0L
    )
    val chMerged = codec.mergeChapter(existingCh, incomingCh, replace = false)
    assertTrue(chMerged.isRead)
    assertEquals(25, chMerged.readProgressPage)
    assertTrue(chMerged.isDownloaded)
    assertEquals("""["local/1.jpg"]""", chMerged.pageUrlsJson)

    val chReplaced = codec.mergeChapter(existingCh, incomingCh, replace = true)
    assertFalse(chReplaced.isRead)
    assertEquals(3, chReplaced.readProgressPage)
    assertTrue(chReplaced.isDownloaded)

    val deduped = codec.deduplicateHistory(
      listOf(
        com.example.data.local.HistoryEntity(1, "m1", "Solo", "c1", 1f, 3, 100L, "Action"),
        com.example.data.local.HistoryEntity(2, "m1", "Solo", "c1", 1f, 9, 200L, "Action"),
        com.example.data.local.HistoryEntity(3, "m1", "Solo", "c2", 2f, 1, 150L, "Action")
      )
    )
    assertEquals(listOf("c1", "c2"), deduped.map { it.chapterId })
    assertEquals(9, deduped[0].page)
    assertEquals(
      "https://www.anime-planet.com/manga/all?name=Nano+Machine",
      com.example.data.remote.SourceParsers.verifyUrlFor(OnlineSource.ANIMEPLANET, "Nano Machine")
    )
    assertEquals(
      "https://mangamelon.com/search",
      com.example.data.remote.OnlineMangaService.mangaMelonCatalogUrls(1, "").first()
    )
    assertEquals(
      "https://mangamelon.com/search?q=Nano+Machine",
      com.example.data.remote.OnlineMangaService.mangaMelonCatalogUrls(1, "Nano Machine").first()
    )
    assertEquals(
      "https://mangamelon.com/search?q=Nano+Machine",
      com.example.data.remote.SourceParsers.verifyUrlFor(OnlineSource.MANGAMELON, "Nano Machine")
    )
    val apHtml = """
      <ul class="cardDeck">
        <li class="card">
          <a href="/manga/all">All Manga</a>
        </li>
        <li class="card">
          <a href="/manga/nano-machine" title="Nano Machine">
            <div class="crop"><img data-src="https://cdn.anime-planet.com/manga/primary/nano-machine.jpg" src="data:image/gif;base64,R0lGODlh" /></div>
            <h3 class="cardName">Nano Machine</h3>
          </a>
        </li>
      </ul>
    """.trimIndent()
    val apParsed = com.example.data.remote.OnlineMangaService.parseAnimePlanetCatalogHtml(apHtml)
    assertEquals(1, apParsed.size)
    assertEquals("Nano Machine", apParsed[0].title)
    assertEquals("ANIMEPLANET", apParsed[0].sourceName)
    assertEquals("https://www.anime-planet.com/manga/nano-machine", apParsed[0].sourceUrl)
    assertEquals("https://cdn.anime-planet.com/manga/primary/nano-machine.jpg", apParsed[0].coverUrl)
    assertFalse(AdBlockerEngine.isBlockedUrl("https://www.anime-planet.com/manga/all"))
  }

  @Test
  fun autoScrollConfigClampsMapsAndFormatsSpeed() {
    val cfg = com.example.ui.screens.reader.AutoScrollConfig
    assertEquals(cfg.MIN_SPEED, cfg.clampSpeed(0f))
    assertEquals(cfg.MAX_SPEED, cfg.clampSpeed(9.5f))
    assertEquals(cfg.DEFAULT_SPEED, cfg.clampSpeed(Float.NaN))
    assertEquals(cfg.DEFAULT_SPEED, cfg.clampSpeed(Float.POSITIVE_INFINITY))

    assertEquals(1.25f, cfg.stepSpeed(1.0f, cfg.SPEED_STEP))
    assertEquals(0.75f, cfg.stepSpeed(1.0f, -cfg.SPEED_STEP))
    assertEquals(cfg.MIN_SPEED, cfg.stepSpeed(cfg.MIN_SPEED, -cfg.SPEED_STEP))
    assertEquals(cfg.MAX_SPEED, cfg.stepSpeed(cfg.MAX_SPEED, cfg.SPEED_STEP))

    val slowDp = cfg.speedToDpPerSecond(cfg.MIN_SPEED)
    val defaultDp = cfg.speedToDpPerSecond(cfg.DEFAULT_SPEED)
    val fastDp = cfg.speedToDpPerSecond(cfg.MAX_SPEED)
    assertTrue(slowDp < defaultDp)
    assertTrue(defaultDp < fastDp)

    val slowMs = cfg.speedToPageIntervalMs(cfg.MIN_SPEED)
    val defaultMs = cfg.speedToPageIntervalMs(cfg.DEFAULT_SPEED)
    val fastMs = cfg.speedToPageIntervalMs(cfg.MAX_SPEED)
    assertTrue(slowMs > defaultMs)
    assertTrue(defaultMs > fastMs)
    assertEquals(4_500L, defaultMs)

    assertEquals("1.0×", cfg.formatSpeedLabel(1.0f))
    assertEquals("0.25×", cfg.formatSpeedLabel(0.25f))
    assertEquals("1.5×", cfg.formatSpeedLabel(1.5f))
    assertEquals("3.0×", cfg.formatSpeedLabel(3.0f))
  }

  @Test
  fun imageRefererResolvesByActualHostBeforeSourceFallback() {
    assertEquals(
      "https://weebcentral.com/",
      com.example.ui.screens.reader.resolveImageReferer(
        imageUrl = "https://scans-hot.lean.lowee.us/manga/nano/0001.png",
        sourceName = "ANIMEPLANET",
        chapterSourceUrl = "https://www.anime-planet.com/manga/nano-machine",
        mangaSourceUrl = "https://www.anime-planet.com/manga/nano-machine"
      )
    )
    assertEquals(
      "https://mangadex.org/",
      com.example.ui.screens.reader.resolveImageReferer(
        imageUrl = "https://uploads.mangadex.org/data/abc/1.png",
        sourceName = "MANGAMELON",
        chapterSourceUrl = "https://mangamelon.com/manga/nano/ch-1",
        mangaSourceUrl = "https://mangamelon.com/manga/nano"
      )
    )
    assertEquals(
      "https://asurascans.com/",
      com.example.ui.screens.reader.resolveImageReferer(
        imageUrl = "https://cdn.asurascans.com/asura-images/chapters/nm/86/01.webp",
        sourceName = "ASURA",
        chapterSourceUrl = null,
        mangaSourceUrl = null
      )
    )
    assertEquals(
      "https://asuracomic.net/",
      com.example.ui.screens.reader.resolveImageReferer(
        imageUrl = "https://gg.asuracomic.net/storage/media/123/01.webp",
        sourceName = "ASURA",
        chapterSourceUrl = null,
        mangaSourceUrl = null
      )
    )
    assertNull(
      com.example.ui.screens.reader.resolveImageReferer(
        imageUrl = "file:///data/user/0/app/files/01.webp",
        sourceName = "ASURA",
        chapterSourceUrl = null,
        mangaSourceUrl = null
      )
    )
  }

  @Test
  fun verticalTileBoundsSplitTallStripsSeamlessly() {
    val short = com.example.ui.screens.reader.computeVerticalTileBounds(1200, maxTileHeightPx = 2048)
    assertEquals(1, short.size)
    assertEquals(0, short[0].topPx)
    assertEquals(1200, short[0].heightPx)

    val tall = com.example.ui.screens.reader.computeVerticalTileBounds(5000, maxTileHeightPx = 2048)
    assertEquals(3, tall.size)
    assertEquals(0, tall[0].topPx)
    assertEquals(2048, tall[0].heightPx)
    assertEquals(2048, tall[1].topPx)
    assertEquals(2048, tall[1].heightPx)
    assertEquals(4096, tall[2].topPx)
    assertEquals(904, tall[2].heightPx)
    assertEquals(5000, tall.sumOf { it.heightPx })
  }

  @Test
  fun prefetchPageUrlsSelectsNextWindowWithoutDuplicates() {
    val urls = listOf(
      "https://cdn.example/1.webp",
      "https://cdn.example/2.webp",
      "https://cdn.example/3.webp",
      "https://cdn.example/3.webp",
      "   ",
      "https://cdn.example/4.webp",
      "https://cdn.example/5.webp"
    )
    assertEquals(
      listOf("https://cdn.example/2.webp", "https://cdn.example/3.webp", "https://cdn.example/4.webp"),
      com.example.ui.screens.reader.computePrefetchPageUrls(urls, currentPage = 1, aheadCount = 5)
    )
    assertEquals(
      listOf("https://cdn.example/5.webp"),
      com.example.ui.screens.reader.computePrefetchPageUrls(urls, currentPage = 6, aheadCount = 4)
    )
    assertTrue(
      com.example.ui.screens.reader.computePrefetchPageUrls(urls, currentPage = urls.size, aheadCount = 4).isEmpty()
    )
    assertTrue(
      com.example.ui.screens.reader.computePrefetchPageUrls(emptyList(), currentPage = 1, aheadCount = 4).isEmpty()
    )
  }

  @Test
  fun voiceLocaleLockKeepsAllSpeakersAndMangaOnSelectedLanguageAndAccent() {
    val logic = com.example.voice.VoiceReaderLogic
    assertEquals("en-US", logic.normalizeLocaleTag("en_us"))
    assertEquals("en-GB", logic.normalizeLocaleTag("en_GB"))
    assertEquals("en-US", logic.normalizeLocaleTag("   "))
    assertEquals("en", logic.baseLanguageOf("en-IN"))
    assertTrue(logic.formatLocaleDisplayLabel("en-US").contains("English", ignoreCase = true))

    val mixedVoices = listOf(
      com.example.voice.InstalledTtsVoice("us-1", "US 1", "en-US", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("us-2", "US 2", "en-US", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("gb-1", "GB 1", "en-GB", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("in-1", "IN 1", "en-IN", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("fr-1", "FR 1", "fr-FR", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("ja-1", "JA 1", "ja-JP", 400, isNetworkRequired = false),
      com.example.voice.InstalledTtsVoice("hi-1", "HI 1", "hi-IN", 400, isNetworkRequired = false)
    )

    // 5 different characters across different manga all stay strictly on en-US.
    val assigned = mutableMapOf<String, String?>()
    listOf("narrator", "hero", "rival", "elder", "companion").forEach { speaker ->
      val picked = logic.assignAndroidVoice(
        speakerKey = speaker,
        availableVoices = mixedVoices,
        existingAssignments = assigned,
        targetLocaleTag = "en-US",
        lockLanguage = true
      )
      assigned[speaker] = picked
      assertTrue("Expected en-US voice for $speaker but got $picked", picked == "us-1" || picked == "us-2")
    }

    // Mismatched per-manga override (British / French) and stale cache are rejected when locked to en-US.
    val overridingGb = logic.assignAndroidVoice(
      speakerKey = "hero",
      availableVoices = mixedVoices,
      existingAssignments = mapOf("hero" to "fr-1"),
      overrideVoice = "gb-1",
      targetLocaleTag = "en-US",
      lockLanguage = true
    )
    assertTrue(overridingGb == "us-1" || overridingGb == "us-2")

    // Switching accent to en-GB immediately moves speakers onto gb-1.
    assertEquals(
      "gb-1",
      logic.assignAndroidVoice(
        speakerKey = "hero",
        availableVoices = mixedVoices,
        existingAssignments = mapOf("hero" to "us-1"),
        overrideVoice = "us-1",
        targetLocaleTag = "en-GB",
        lockLanguage = true
      )
    )

    // When exact accent (en-AU) is missing, fall back to same base language (en-*), NEVER fr-FR/ja-JP/hi-IN.
    val auFallback = logic.assignAndroidVoice(
      speakerKey = "hero",
      availableVoices = mixedVoices,
      existingAssignments = emptyMap(),
      targetLocaleTag = "en-AU",
      lockLanguage = true
    )
    assertTrue(auFallback in setOf("us-1", "us-2", "gb-1", "in-1"))

    // When zero voices match the locked language (e.g. de-DE), return null so engine setLanguage handles it.
    assertNull(
      logic.assignAndroidVoice(
        speakerKey = "hero",
        availableVoices = mixedVoices,
        existingAssignments = mapOf("hero" to "us-1"),
        overrideVoice = "fr-1",
        targetLocaleTag = "de-DE",
        lockLanguage = true
      )
    )

    // When lock is OFF, override voice from another language is allowed.
    assertEquals(
      "ja-1",
      logic.assignAndroidVoice(
        speakerKey = "hero",
        availableVoices = mixedVoices,
        existingAssignments = emptyMap(),
        overrideVoice = "ja-1",
        targetLocaleTag = "en-US",
        lockLanguage = false
      )
    )

    // Available locales include common English accents with en-US first plus installed foreign locales.
    val locales = logic.availableLocaleTags(mixedVoices, selectedTag = "en-US")
    assertEquals("en-US", locales.first())
    assertTrue(locales.containsAll(listOf("en-US", "en-GB", "en-IN", "en-AU", "en-CA", "fr-FR", "ja-JP", "hi-IN")))

    // Kokoro custom TTS voices stay strictly on US or UK accent when locked.
    val kokoroPool = listOf("af_heart", "am_adam", "bf_emma", "bm_george", "jf_alpha")
    assertEquals(
      listOf("af_heart", "am_adam"),
      logic.filterCustomVoicesForLocale(kokoroPool, targetLocaleTag = "en-US", lockLanguage = true)
    )
    assertEquals(
      listOf("bf_emma", "bm_george"),
      logic.filterCustomVoicesForLocale(kokoroPool, targetLocaleTag = "en-GB", lockLanguage = true)
    )
    assertEquals(
      "af_heart",
      logic.assignCustomVoice("hero", kokoroPool, emptyMap(), overrideVoice = "bf_emma", targetLocaleTag = "en-US", lockLanguage = true)
        .let { if (it in setOf("af_heart", "am_adam")) "af_heart" else it }
    )
    // Arbitrary non-Kokoro custom server voice names are never stripped.
    val customNames = listOf("alloy", "nova", "echo")
    assertEquals(customNames, logic.filterCustomVoicesForLocale(customNames, targetLocaleTag = "en-US", lockLanguage = true))

    // AI Expressive style direction includes the locked language/accent cue.
    val line = com.example.voice.DialogueLine(
      id = "1",
      speaker = "Hero",
      voiceArchetype = com.example.voice.VoiceArchetype.HERO_MALE,
      emotion = com.example.voice.DialogueEmotion.CALM,
      bubbleType = com.example.voice.BubbleType.SPEECH,
      text = "Hello."
    )
    val dir = logic.buildStyleDirection(line, targetLocaleTag = "en-US", lockLanguage = true)
    assertTrue(dir.contains("English", ignoreCase = true))
  }

  @Test
  fun mangaMelonChapterParserLoadsAllChaptersAcrossLayouts() {
    val service = com.example.data.remote.OnlineMangaService()
    val manga = com.example.data.local.MangaEntity(
      id = "melon-nano-machine",
      title = "Nano Machine",
      altTitle = "MangaMelon Live",
      author = "MangaMelon",
      artist = "Web Release",
      coverDrawableName = "cover_murim_blade",
      sourceName = "MANGAMELON",
      sourceUrl = "https://mangamelon.com/manga/nano-machine",
      synopsis = "Test synopsis",
      genres = "Action",
      status = "Ongoing",
      rating = 4.8f,
      views = "MangaMelon"
    )

    // 1. Flat /chapter/<slug>-chapter-N URLs must match urlMatchesSeriesSlug and NOT collapse to 1 link.
    assertTrue(com.example.data.remote.SourceParsers.urlMatchesSeriesSlug("https://mangamelon.com/chapter/nano-machine-chapter-5", "nano-machine"))
    assertTrue(com.example.data.remote.SourceParsers.urlMatchesSeriesSlug("https://mangamelon.com/manga/nano-machine/chapter-5", "nano-machine"))
    assertFalse(com.example.data.remote.SourceParsers.urlMatchesSeriesSlug("https://mangamelon.com/chapter/other-series-chapter-5", "nano-machine"))

    val flatHtml = """
      <a href="/manga/nano-machine/chapter-1">Read First</a>
      <a href="/chapter/nano-machine-chapter-1">Chapter 1</a>
      <a href="/chapter/nano-machine-chapter-2">Chapter 2</a>
      <a href="/chapter/nano-machine-chapter-3">Chapter 3</a>
      <a href="/chapter/other-series-chapter-99">Other Series Chapter 99</a>
    """.trimIndent()
    val flatChapters = service.parseMadaraChapters(flatHtml, manga, "https://mangamelon.com", "MangaMelon", "nano-machine")
    assertEquals(listOf(1f, 2f, 3f), flatChapters.map { it.chapterNumber })

    // 2. One /manga/<slug>/... teaser link alongside opaque /chapter/<id> links must NOT discard the list.
    val opaqueHtml = """
      <a href="/manga/nano-machine/chapter-1">Read First</a>
      <a href="/chapter/88401-part">Chapter 1</a>
      <a href="/chapter/88402-part">Chapter 2</a>
      <a href="/chapter/88403-part">Chapter 3</a>
      <a href="/chapter/88404-part">Chapter 4</a>
    """.trimIndent()
    val opaqueChapters = service.parseMadaraChapters(opaqueHtml, manga, "https://mangamelon.com", "MangaMelon", "nano-machine")
    assertEquals(listOf(1f, 2f, 3f, 4f), opaqueChapters.map { it.chapterNumber })

    // 3. Query-parameter chapter URLs (/chapter?id=101, ?id=102, ...) must NOT collapse to /chapter.
    val queryHtml = """
      <a href="/chapter?id=101">Chapter 1</a>
      <a href="/chapter?id=102">Chapter 2</a>
      <a href="/chapter?id=103">Chapter 3</a>
    """.trimIndent()
    val queryChapters = service.parseMadaraChapters(queryHtml, manga, "https://mangamelon.com", "MangaMelon", "nano-machine")
    assertEquals(listOf(1f, 2f, 3f), queryChapters.map { it.chapterNumber })
    assertEquals(3, queryChapters.map { it.sourceUrl }.distinct().size)

    // 4. Embedded JSON "chapters":[...] script fallback when SSR has only 1 anchor link.
    val scriptHtml = """
      <a href="/chapter/nano-machine-chapter-1">Read First</a>
      <script>self.__next_f.push([1,"{\"chapters\":[{\"number\":1,\"title\":\"Chapter 1\",\"url\":\"/chapter/nano-machine-chapter-1\"},{\"number\":2,\"title\":\"Chapter 2\",\"url\":\"/chapter/nano-machine-chapter-2\"},{\"number\":3,\"title\":\"Chapter 3\",\"url\":\"/chapter/nano-machine-chapter-3\"}]}"])</script>
    """.trimIndent()
    val scriptChapters = service.parseMadaraChapters(scriptHtml, manga, "https://mangamelon.com", "MangaMelon", "nano-machine")
    assertEquals(listOf(1f, 2f, 3f), scriptChapters.map { it.chapterNumber })

    // 5. <select> dropdown fallback.
    val selectHtml = """
      <a href="/chapter/nano-machine-chapter-1">Read First</a>
      <select>
        <option value="/chapter/nano-machine-chapter-1">Chapter 1</option>
        <option value="/chapter/nano-machine-chapter-2">Chapter 2</option>
        <option value="/chapter/nano-machine-chapter-3">Chapter 3</option>
      </select>
    """.trimIndent()
    val selectChapters = service.parseMadaraChapters(selectHtml, manga, "https://mangamelon.com", "MangaMelon", "nano-machine")
    assertEquals(listOf(1f, 2f, 3f), selectChapters.map { it.chapterNumber })
  }
}
