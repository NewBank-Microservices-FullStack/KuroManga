package com.example

import com.example.browser.AdBlockerEngine
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.recommendation.RecommendationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    assertFalse(AdBlockerEngine.isBlockedUrl("https://uploads.mangadex.org/data/abc/1.jpg"))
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
}
