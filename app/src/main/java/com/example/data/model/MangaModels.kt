package com.example.data.model

enum class ComicType(val code: String, val displayName: String, val flag: String) {
  ALL("ALL", "All Types", "🌐"),
  MANGA("MANGA", "Manga", "🇯🇵"),
  MANHWA("MANHWA", "Manhwa", "🇰🇷"),
  MANHUA("MANHUA", "Manhua / Donghua", "🇨🇳");

  companion object {
    fun fromCode(code: String): ComicType {
      return entries.find { it.code.equals(code, ignoreCase = true) } ?: MANGA
    }
  }
}

enum class ReadingStatus(val label: String) {
  NONE("Not in Library"),
  READING("Reading"),
  PLAN_TO_READ("Plan to Read"),
  COMPLETED("Completed"),
  ON_HOLD("On Hold"),
  DROPPED("Dropped");

  companion object {
    fun fromString(value: String): ReadingStatus {
      return entries.find { it.name.equals(value, ignoreCase = true) || it.label.equals(value, ignoreCase = true) } ?: NONE
    }
  }
}

enum class ReaderMode(val displayName: String) {
  WEBTOON("Webtoon (Continuous Vertical)"),
  MANGA_RTL("Manga (Right-to-Left)"),
  COMIC_LTR("Comic (Left-to-Right)")
}

enum class PageTransitionStyle(val displayName: String, val description: String) {
  PAGE_CURL_3D("3D Page Curl", "Realistic paper turn with depth shadow"),
  DEPTH_STACK("Depth Stack", "Smooth layered card transition"),
  SMOOTH_SLIDE("Smooth Slide", "Silky horizontal spring slide")
}

enum class TargetLanguage(val code: String, val label: String, val flag: String) {
  ENGLISH("EN", "English", "🇺🇸"),
  SPANISH("ES", "Español", "🇪🇸"),
  FRENCH("FR", "Français", "🇫🇷"),
  GERMAN("DE", "Deutsch", "🇩🇪"),
  INDONESIAN("ID", "Bahasa", "🇮🇩"),
  PORTUGUESE("PT", "Português", "🇧🇷"),
  JAPANESE("JA", "日本語", "🇯🇵"),
  KOREAN("KO", "한국어", "🇰🇷")
}

enum class ReaderBackground(val displayName: String) {
  AMOLED_BLACK("Pure AMOLED Black"),
  SLATE("Slate Midnight"),
  SEPIA("Warm Sepia"),
  LIGHT("Clean Day")
}

data class TranslationBubble(
  val bubbleId: Int,
  val speaker: String,
  val originalText: String,
  val originalLang: String,
  val translatedText: String,
  val romanization: String = "",
  val soundEffect: String = "",
  val sfxTranslated: String = "",
  val xPosition: Float = 0.5f, // 0.0f to 1.0f on panel
  val yPosition: Float = 0.5f
)

data class MangaPanel(
  val pageNumber: Int,
  val imageUrl: String? = null,
  val imageResId: Int? = null,
  val sceneTitle: String = "",
  val dialogueSnippet: String = "",
  val soundEffect: String = "",
  val translationBubbles: List<TranslationBubble> = emptyList()
)

enum class OnlineSource(
  val code: String,
  val displayName: String,
  val badge: String,
  val baseUrl: String
) {
  ALL("ALL", "All Sources", "🌐", ""),
  ASURA("ASURA", "Asura Scans", "⚔️", "https://asurascans.com"),
  MANGAMELON("MANGAMELON", "MangaMelon", "🍈", "https://mangamelon.com"),
  ANIMEPLANET("ANIMEPLANET", "Anime-Planet", "🪐", "https://www.anime-planet.com"),
  WEEBCENTRAL("WEEBCENTRAL", "WeebCentral", "⚡", "https://weebcentral.com"),
  MANGADEX("MANGADEX", "MangaDex", "🦊", "https://mangadex.org");

  companion object {
    fun fromCode(code: String): OnlineSource {
      val normalized = code.trim().uppercase()
      if (normalized == "ANIME-PLANET" || normalized == "ANIME_PLANET") return ANIMEPLANET
      return entries.find { it.code.equals(normalized, ignoreCase = true) } ?: ALL
    }
  }
}

enum class LeaderboardPeriod(val label: String, val badge: String) {
  WEEKLY("Weekly", "🔥"),
  MONTHLY("Monthly", "⭐"),
  ALL_TIME("All Time", "👑")
}

data class MangaRecommendation(
  val mangaId: String,
  val title: String,
  val coverDrawableName: String,
  val coverUrl: String? = null,
  val genres: List<String>,
  val comicType: String = "MANGA",
  val rating: Float,
  val matchScorePercent: Int,
  val matchReason: String,
  val sharedTags: List<String>
)

data class ReadingStats(
  val totalChaptersRead: Int,
  val readingMinutes: Int,
  val streakDays: Int,
  val completedMangaCount: Int,
  val topGenres: List<Pair<String, Int>>,
  val formatBreakdown: List<Pair<String, Int>> = listOf("Manhwa" to 55, "Manga" to 30, "Manhua/Donghua" to 15),
  val lastReadTimestamp: Long
)
