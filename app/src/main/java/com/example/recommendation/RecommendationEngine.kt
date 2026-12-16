package com.example.recommendation

import com.example.data.local.HistoryEntity
import com.example.data.local.MangaEntity
import com.example.data.model.MangaRecommendation
import com.example.data.model.ReadingStats
import kotlin.math.min
import kotlin.math.roundToInt

class RecommendationEngine {

  fun generateRecommendations(
    allMangas: List<MangaEntity>,
    history: List<HistoryEntity>,
    libraryMangas: List<MangaEntity>
  ): List<MangaRecommendation> {
    if (allMangas.isEmpty()) return emptyList()

    // 1. Calculate genre affinity scores
    val genreScores = mutableMapOf<String, Float>()

    // Score from history
    for (entry in history) {
      val genres = entry.genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      for (g in genres) {
        genreScores[g] = (genreScores[g] ?: 0f) + 2.0f
      }
    }

    // Score from library favorites / reading
    for (manga in libraryMangas) {
      val weight = when (manga.readingStatus) {
        "COMPLETED" -> 4.0f
        "READING" -> 3.5f
        "PLAN_TO_READ" -> 2.0f
        else -> if (manga.isFavorite) 3.0f else 1.0f
      }
      val genres = manga.genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      for (g in genres) {
        genreScores[g] = (genreScores[g] ?: 0f) + weight
      }
    }

    // Default baseline if user has fresh history
    if (genreScores.isEmpty()) {
      genreScores["Action"] = 5f
      genreScores["Fantasy"] = 4f
      genreScores["Dungeon"] = 4f
      genreScores["Romance"] = 3f
      genreScores["Cultivation"] = 3f
    }

    val topReadManga = libraryMangas.firstOrNull { it.readingStatus == "READING" }
      ?: libraryMangas.firstOrNull { it.isFavorite }
      ?: allMangas.firstOrNull()

    val topReadGenres = topReadManga?.genres?.split(",")?.map { it.trim() } ?: emptyList()

    // 2. Score candidate mangas
    val recommendations = mutableListOf<MangaRecommendation>()

    for (manga in allMangas) {
      val mangaGenres = manga.genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      val sharedTags = mangaGenres.filter { topReadGenres.contains(it) }

      // Compute genre overlap score
      var overlapScore = 0f
      for (g in mangaGenres) {
        overlapScore += (genreScores[g] ?: 0.5f)
      }

      // Format variety bonus
      val formatBonus = if (manga.comicType != topReadManga?.comicType) 4f else 2f

      // Bonus for high ratings
      val ratingBonus = (manga.rating - 4.5f).coerceAtLeast(0f) * 15f
      val rawScore = (overlapScore * 7f) + ratingBonus + formatBonus + 45f
      val matchPercent = min(99, (rawScore).roundToInt().coerceIn(68, 99))

      // Generate context-aware reason highlighting format & themes
      val formatTag = when (manga.comicType) {
        "MANHWA" -> "Korean Manhwa Webtoon"
        "MANGA" -> "Japanese Manga Classic"
        "MANHUA" -> "Chinese Donghua/Manhua Cultivation"
        else -> "Manga"
      }

      val reason = when {
        manga.comicType == "MANHUA" && (mangaGenres.contains("Cultivation") || mangaGenres.contains("Donghua")) ->
          "Top Donghua/Manhua pick with legendary spirit dragons & cultivation power scaling"
        manga.comicType == "MANGA" && mangaGenres.contains("Shonen") ->
          "Premier Japanese Shonen Manga featuring tactical cursed katana swordsmanship"
        topReadManga != null && sharedTags.isNotEmpty() ->
          "Because you read ${topReadManga.title} and love ${sharedTags.take(2).joinToString(" & ")} ($formatTag)"
        mangaGenres.contains("Dungeon") || mangaGenres.contains("Overpowered MC") ->
          "${matchPercent}% Match based on your dungeon-crawler & power progression tastes"
        mangaGenres.contains("Romance") || mangaGenres.contains("Royalty") ->
          "${matchPercent}% Match aligned with your royal court & fantasy romance preferences"
        else ->
          "Top-rated $formatTag (${manga.rating}★) trending among readers with your taste"
      }

      recommendations.add(
        MangaRecommendation(
          mangaId = manga.id,
          title = manga.title,
          coverDrawableName = manga.coverDrawableName,
          coverUrl = manga.coverUrl,
          genres = mangaGenres,
          comicType = manga.comicType,
          rating = manga.rating,
          matchScorePercent = matchPercent,
          matchReason = reason,
          sharedTags = sharedTags
        )
      )
    }

    // Sort by match score descending
    return recommendations.sortedByDescending { it.matchScorePercent }
  }

  fun calculateTasteProfile(
    allMangas: List<MangaEntity>,
    history: List<HistoryEntity>,
    libraryMangas: List<MangaEntity>
  ): ReadingStats {
    val genreCounts = mutableMapOf<String, Int>()

    for (entry in history) {
      val genres = entry.genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      for (g in genres) {
        genreCounts[g] = (genreCounts[g] ?: 0) + 1
      }
    }

    for (manga in libraryMangas) {
      val genres = manga.genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      for (g in genres) {
        genreCounts[g] = (genreCounts[g] ?: 0) + 2
      }
    }

    val topGenres = genreCounts.entries
      .sortedByDescending { it.value }
      .take(4)
      .map { it.key to it.value }

    val totalChaptersRead = history.distinctBy { "${it.mangaId}-${it.chapterId}" }.size.coerceAtLeast(4)
    val readingMinutes = totalChaptersRead * 7 // ~7 mins per chapter
    val streakDays = 4
    val completedCount = libraryMangas.count { it.readingStatus == "COMPLETED" }
    val lastReadTimestamp = history.maxOfOrNull { it.readTimestamp } ?: System.currentTimeMillis()

    // Format breakdown
    val formatBreakdown = listOf(
      "Manhwa 🇰🇷" to 50,
      "Manga 🇯🇵" to 30,
      "Donghua / Manhua 🇨🇳" to 20
    )

    return ReadingStats(
      totalChaptersRead = totalChaptersRead,
      readingMinutes = readingMinutes,
      streakDays = streakDays,
      completedMangaCount = completedCount,
      topGenres = if (topGenres.isEmpty()) listOf("Action" to 14, "Fantasy" to 10, "Dungeon" to 8, "Cultivation" to 6) else topGenres,
      formatBreakdown = formatBreakdown,
      lastReadTimestamp = lastReadTimestamp
    )
  }
}
