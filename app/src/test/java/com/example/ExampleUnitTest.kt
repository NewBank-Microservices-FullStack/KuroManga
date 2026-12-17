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
    assertTrue(fullUrl.contains("availableTranslatedLanguage%5B%5D=en") || fullUrl.contains("availableTranslatedLanguage[]=en"))
    assertTrue(fullUrl.contains("Return%20of%20the%20Mount%20Hua%20Sect") || fullUrl.contains("Return+of+the+Mount+Hua+Sect"))

    val minimalUrl = SourceParsers.buildMangaDexSearchUrl(page = 1, query = "solo", comicType = "ALL", minimal = true)
    assertFalse(minimalUrl.contains("hasAvailableChapters"))
    assertFalse(minimalUrl.contains("contentRating"))
    assertTrue(minimalUrl.contains("availableTranslatedLanguage%5B%5D=en") || minimalUrl.contains("availableTranslatedLanguage[]=en"))

    val allLangUrl = SourceParsers.buildMangaDexSearchUrl(page = 1, query = "solo", comicType = "ALL", englishOnly = false)
    assertFalse(allLangUrl.contains("availableTranslatedLanguage"))

    val asuraApiUrl = SourceParsers.buildAsuraApiUrl(page = 1, query = "Nano Machine")
    assertTrue(asuraApiUrl.startsWith("https://gg.asuracomic.net/api/series?"))
    assertTrue(asuraApiUrl.contains("name="))

    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.ASURA, "solo").contains("asuracomic.net/series"))
    assertTrue(SourceParsers.verifyUrlFor(OnlineSource.MANGAMELON, "solo").contains("mangamelon.com"))
    val mdxVerifyUrl = SourceParsers.verifyUrlFor(OnlineSource.MANGADEX, "solo")
    assertTrue(mdxVerifyUrl.contains("mangadex.org/titles"))
    assertTrue(mdxVerifyUrl.contains("translatedLang=en"))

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
      .copy(sourceUrl = "https://asuracomic.net/series/chronicles-of-the-demon-faction-1a2b3c4d")
    val timeMachine = sampleManga("a-2", "Time Machine", "Sci-Fi", "MANHWA", 4.2f, "ASURA")
      .copy(sourceUrl = "https://asuracomic.net/series/time-machine-9e8d7c6b")
    val exact = sampleManga("a-3", "Nano Machine", "Action, Martial Arts", "MANHWA", 4.9f, "ASURA")
      .copy(sourceUrl = "https://asuracomic.net/series/nano-machine-5b3f8c21")
    val slugOnly = sampleManga("a-4", "NM", "Action", "MANHWA", 4.4f, "ASURA")
      .copy(sourceUrl = "https://asuracomic.net/series/nano-machine-5b3f8c21")

    val filtered = SourceParsers.filterSearchCandidates(
      listOf(unrelated, timeMachine, exact, slugOnly),
      listOf("nano machine")
    )
    assertEquals(listOf("a-3", "a-4"), filtered.map { it.id })
    assertFalse(com.example.data.remote.OnlineMangaService.matchesSearchQuery(timeMachine, "nano machine"))
    assertFalse(com.example.data.remote.OnlineMangaService.matchesSearchQuery(unrelated, "nano machine"))

    val apiEntries = (1..29).map { i ->
      """{"slug":"random-series-$i-aabbcc$i","name":"Random Series $i","thumb":"https://gg.asuracomic.net/storage/media/$i.webp"}"""
    } + """{"slug":"nano-machine-5b3f8c21","name":"Nano Machine","thumb":"https://gg.asuracomic.net/storage/media/30.webp"}"""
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
}
