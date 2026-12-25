package com.example.data.remote

import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.squareup.moshi.JsonReader
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import java.net.URLEncoder

internal sealed interface JsonNode {
  data class Obj(val fields: Map<String, JsonNode>) : JsonNode {
    fun str(key: String): String = (fields[key] as? Str)?.value?.trim().orEmpty()
    fun obj(key: String): Obj? = fields[key] as? Obj
    fun arr(key: String): Arr? = fields[key] as? Arr
    fun num(key: String, default: Double): Double = when (val v = fields[key]) {
      is Num -> v.value
      is Str -> v.value.trim().toDoubleOrNull() ?: default
      else -> default
    }
    fun int(key: String, default: Int): Int = when (val v = fields[key]) {
      is Num -> v.value.toInt()
      is Str -> v.value.trim().toIntOrNull() ?: default
      else -> default
    }
  }
  data class Arr(val items: List<JsonNode>) : JsonNode
  data class Str(val value: String) : JsonNode
  data class Num(val value: Double) : JsonNode
  data class Bool(val value: Boolean) : JsonNode
  data object Null : JsonNode
}

/**
 * Pure URL builders, Cloudflare HTML detectors, and JSON API parsers for AsuraComic,
 * MangaMelon, and MangaDex (Android-free via OkHttp + Moshi JsonReader for fast JVM unit testing).
 */
object SourceParsers {

  internal fun parseJson(raw: String?): JsonNode? {
    if (raw.isNullOrBlank()) return null
    return try {
      JsonReader.of(Buffer().writeUtf8(raw.trim())).use { reader ->
        reader.isLenient = true
        readNode(reader)
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun readNode(reader: JsonReader): JsonNode = when (reader.peek()) {
    JsonReader.Token.BEGIN_OBJECT -> {
      val map = LinkedHashMap<String, JsonNode>()
      reader.beginObject()
      while (reader.hasNext()) {
        val name = reader.nextName()
        map[name] = readNode(reader)
      }
      reader.endObject()
      JsonNode.Obj(map)
    }
    JsonReader.Token.BEGIN_ARRAY -> {
      val list = ArrayList<JsonNode>()
      reader.beginArray()
      while (reader.hasNext()) {
        list.add(readNode(reader))
      }
      reader.endArray()
      JsonNode.Arr(list)
    }
    JsonReader.Token.STRING -> JsonNode.Str(reader.nextString())
    JsonReader.Token.NUMBER -> JsonNode.Num(reader.nextDouble())
    JsonReader.Token.BOOLEAN -> JsonNode.Bool(reader.nextBoolean())
    JsonReader.Token.NULL -> {
      reader.nextNull<Unit>()
      JsonNode.Null
    }
    else -> {
      reader.skipValue()
      JsonNode.Null
    }
  }

  fun verifyUrlFor(source: OnlineSource, query: String = ""): String {
    val trimmed = query.trim()
    val enc = if (trimmed.isNotBlank()) URLEncoder.encode(trimmed, "UTF-8") else ""
    return when (source) {
      OnlineSource.ASURA -> if (enc.isNotBlank()) "https://asurascans.com/browse?search=$enc" else "https://asurascans.com/browse"
      OnlineSource.MANGAMELON -> if (enc.isNotBlank()) "https://mangamelon.com/search?q=$enc" else "https://mangamelon.com/search"
      OnlineSource.MANGADEX -> if (enc.isNotBlank()) {
        "https://mangadex.org/titles?q=$enc&translatedLang=en"
      } else {
        "https://mangadex.org/titles?order=followedCount.desc&translatedLang=en&onlyAvailableChapters=true"
      }
      OnlineSource.WEEBCENTRAL -> if (enc.isNotBlank()) "https://weebcentral.com/search?text=$enc" else "https://weebcentral.com/"
      OnlineSource.ANIMEPLANET -> if (enc.isNotBlank()) "https://www.anime-planet.com/manga/all?name=$enc" else "https://www.anime-planet.com/manga/all"
      OnlineSource.ALL -> "https://asurascans.com/"
    }
  }

  fun buildMangaDexSearchUrl(
    page: Int,
    query: String,
    comicType: String,
    minimal: Boolean = false,
    englishOnly: Boolean = true
  ): String {
    val limit = 16
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val builder = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
      .addQueryParameter("limit", limit.toString())
      .addQueryParameter("offset", offset.toString())
      .addQueryParameter("includes[]", "cover_art")

    if (englishOnly) {
      builder.addQueryParameter("availableTranslatedLanguage[]", "en")
    }

    if (!minimal) {
      builder
        .addQueryParameter("includes[]", "author")
        .addQueryParameter("includes[]", "artist")
        .addQueryParameter("contentRating[]", "safe")
        .addQueryParameter("contentRating[]", "suggestive")
    }

    val trimmed = query.trim()
    if (trimmed.isNotBlank()) {
      builder.addQueryParameter("title", trimmed)
      if (!minimal) builder.addQueryParameter("order[relevance]", "desc")
    } else if (!minimal) {
      builder
        .addQueryParameter("hasAvailableChapters", "true")
        .addQueryParameter("order[followedCount]", "desc")
    } else {
      builder.addQueryParameter("order[followedCount]", "desc")
    }

    when (comicType.uppercase()) {
      "MANGA" -> builder.addQueryParameter("originalLanguage[]", "ja")
      "MANHWA" -> builder.addQueryParameter("originalLanguage[]", "ko")
      "MANHUA" -> {
        builder.addQueryParameter("originalLanguage[]", "zh")
        builder.addQueryParameter("originalLanguage[]", "zh-hk")
      }
    }
    return builder.build().toString()
  }

  fun buildAsuraApiUrl(page: Int, query: String): String {
    val builder = "https://api.asurascans.com/comics".toHttpUrl().newBuilder()
      .addQueryParameter("page", page.coerceAtLeast(1).toString())
      .addQueryParameter("order", "update")
    val trimmed = query.trim()
    if (trimmed.isNotBlank()) {
      builder.addQueryParameter("search", trimmed)
    }
    return builder.build().toString()
  }

  fun buildAsuraApiSearchUrls(page: Int, query: String): List<String> {
    val p = page.coerceAtLeast(1).toString()
    val trimmed = query.trim()
    if (trimmed.isBlank()) {
      return listOf(
        buildAsuraApiUrl(page, ""),
        "https://asurascans.com/api/comics?page=$p"
      ).distinct()
    }
    val apiBase = "https://api.asurascans.com/comics".toHttpUrl()
    val siteBase = "https://asurascans.com/api/comics".toHttpUrl()
    return listOf(
      buildAsuraApiUrl(page, trimmed),
      apiBase.newBuilder().addQueryParameter("page", p).addQueryParameter("q", trimmed).build().toString(),
      siteBase.newBuilder().addQueryParameter("page", p).addQueryParameter("search", trimmed).build().toString(),
      siteBase.newBuilder().addQueryParameter("page", p).addQueryParameter("q", trimmed).build().toString()
    ).distinct()
  }

  private val SEARCH_STOP_WORDS = setOf(
    "the", "of", "a", "an", "in", "to", "and", "for", "with", "on", "is", "by", "from", "at"
  )

  private val BOILERPLATE_ALT_PARTS = setOf(
    "asura scans live",
    "asura scans",
    "asurascans",
    "asuracomic live",
    "asuracomic",
    "korean manhwa",
    "mangamelon live",
    "mangamelon free web catalog",
    "mangamelon",
    "anime-planet live",
    "anime-planet",
    "mangapill live",
    "weebcentral live",
    "mangadex live",
    "mangadex",
    "webtoon",
    "ongoing",
    "completed"
  )

  private val ASURA_TRAILING_HASH_REGEX = Regex("""-[0-9a-f]{6,10}$""", RegexOption.IGNORE_CASE)
  private val EXPLICIT_URL_CHAPTER_REGEX = Regex(
    """(?:^|[/\-_?.=&])(?:chapters?|chap|ch|episodes?|ep)[.\-_/\s]*(\d+(?:[._\-]\d{1,3})?)(?=$|[/\-_?.&#]|[^\d])""",
    RegexOption.IGNORE_CASE
  )
  private val EXPLICIT_TITLE_CHAPTER_REGEX = Regex(
    """(?:^|[\s\-:(\[/])(?:chapters?|chap\.?|ch\.?|episodes?|ep\.?|#)\s*(\d+(?:\.\d{1,3})?)(?=$|[\s\-:)\]/.:,]|[^\d])""",
    RegexOption.IGNORE_CASE
  )
  private val URL_TRAILING_NUM_REGEX = Regex("""/(\d+(?:[._\-]\d{1,3})?)$""")
  private val TITLE_LEADING_NUM_REGEX = Regex("""^\s*(\d+(?:\.\d{1,3})?)(?:\s*[-–:.]\s*|\s|$)""")
  private val RELATIVE_TIME_REGEX = Regex("""^\s*\d+\s*(?:sec|second|min|minute|hr|hour|day|week|wk|month|mo|year|yr)s?\s+ago\b""", RegexOption.IGNORE_CASE)
  private val ISO_DATE_REGEX = Regex("""^\s*(?:19|20)\d{2}[-/]\d{1,2}[-/]\d{1,2}\b""")

  private fun normalizeCompact(raw: String): String =
    raw.lowercase().replace(Regex("[^a-z0-9]"), "")

  private fun tokenizeQuery(raw: String): List<String> {
    val all = raw.lowercase()
      .replace(Regex("[^a-z0-9\\s]"), " ")
      .split(Regex("\\s+"))
      .filter { it.isNotBlank() }
    val meaningful = all.filter { it.length >= 2 && it !in SEARCH_STOP_WORDS }
    return meaningful.ifEmpty { all.filter { it.length >= 2 } }.ifEmpty { all }
  }

  fun stripTrailingSlugHash(slug: String): String =
    slug.trim('/').replace(ASURA_TRAILING_HASH_REGEX, "")

  fun slugFromSeriesUrl(url: String?): String {
    if (url.isNullOrBlank()) return ""
    val clean = url.substringBefore('?').substringBefore('#').trimEnd('/')
    val match = Regex("""/(?:series|manga|comics?|manhwa|manhua|webtoon|titles?|read|work|book)/([^/]+)""", RegexOption.IGNORE_CASE)
      .find(clean)
    val raw = match?.groupValues?.get(1) ?: clean.substringAfterLast('/')
    return if (raw.equals("series", true) || raw.equals("manga", true) || raw.contains('.')) "" else raw
  }

  private fun isBoilerplateAlt(raw: String): Boolean {
    val low = raw.trim().lowercase()
    return low.isBlank() ||
      low in BOILERPLATE_ALT_PARTS ||
      low.startsWith("asura scans live") ||
      low.startsWith("asuracomic live") ||
      low.startsWith("mangamelon live") ||
      low.startsWith("mangamelon free") ||
      low.startsWith("mangadex live") ||
      low.startsWith("live from ") ||
      low.startsWith("bookmarked from ")
  }

  /**
   * Returns a relevance tier for strict search filtering:
   * 3 = exact/substring title or alt or slug match,
   * 2 = all meaningful query tokens present in title/alt/slug,
   * 1 = high token overlap (3+ token queries matching >= ceil(2n/3) tokens),
   * 0 = unrelated.
   */
  fun matchSearchTier(
    title: String,
    altTitle: String,
    sourceUrl: String?,
    query: String
  ): Int {
    val trimmed = query.trim()
    if (trimmed.isBlank()) return 3

    val slug = stripTrailingSlugHash(slugFromSeriesUrl(sourceUrl)).replace('-', ' ').replace('_', ' ')
    val altParts = altTitle.split(Regex("[•|,;/]"))
      .map { it.trim() }
      .filter { it.isNotBlank() && !isBoilerplateAlt(it) }
    val searchableFields = buildList {
      if (title.isNotBlank()) add(title)
      addAll(altParts)
      if (slug.isNotBlank()) add(slug)
    }
    if (searchableFields.isEmpty()) return 0

    val qCompact = normalizeCompact(trimmed)
    val qLower = trimmed.lowercase()

    // Support non-Latin queries (e.g. Korean/Japanese) via direct lowercase substring check
    if (qCompact.isEmpty()) {
      return if (searchableFields.any { it.lowercase().contains(qLower) }) 3 else 0
    }

    if (qCompact.length >= 3) {
      if (searchableFields.any { field ->
          val fc = normalizeCompact(field)
          fc == qCompact || fc.contains(qCompact)
        }
      ) {
        return 3
      }
    }

    val tokens = tokenizeQuery(trimmed)
    if (tokens.isEmpty()) return 0

    val combinedWords = searchableFields
      .joinToString(" ") { it.lowercase().replace(Regex("[^a-z0-9\\s]"), " ") }
      .split(Regex("\\s+"))
      .filter { it.isNotBlank() }
    val combinedLower = combinedWords.joinToString(" ")

    fun tokenMatches(tok: String): Boolean {
      return if (tok.length <= 2) {
        combinedWords.any { it == tok }
      } else {
        combinedLower.contains(tok)
      }
    }

    val matchedCount = tokens.count { tokenMatches(it) }
    if (matchedCount == tokens.size) return 2
    if (tokens.size >= 3) {
      val required = (tokens.size * 2 + 2) / 3
      if (matchedCount >= required) return 1
    }
    return 0
  }

  fun matchesRawItemQuery(title: String, url: String, query: String): Boolean =
    matchSearchTier(title = title, altTitle = "", sourceUrl = url, query = query) >= 2

  fun matchesSearchFilter(manga: MangaEntity, query: String): Boolean =
    matchSearchTier(manga.title, manga.altTitle, manga.sourceUrl, query) >= 1

  /**
   * Keeps only items genuinely matching at least one accepted query, preferring exact/all-token
   * matches over partial 3+-token matches so unfiltered sidebar or latest-update lists are dropped.
   */
  fun filterSearchCandidates(items: List<MangaEntity>, queries: List<String>): List<MangaEntity> {
    val active = queries.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    if (active.isEmpty() || items.isEmpty()) return items
    val scored = items.map { item ->
      val tier = active.maxOf { q -> matchSearchTier(item.title, item.altTitle, item.sourceUrl, q) }
      item to tier
    }
    val strong = scored.filter { it.second >= 2 }.sortedByDescending { it.second }.map { it.first }
    if (strong.isNotEmpty()) return strong
    return scored.filter { it.second >= 1 }.sortedByDescending { it.second }.map { it.first }
  }

  fun latinLetterRatio(text: String): Float {
    val letters = text.filter { it.isLetter() }
    if (letters.isEmpty()) return 1f
    val latin = letters.count { it in 'a'..'z' || it in 'A'..'Z' || it in '\u00C0'..'\u024F' }
    return latin.toFloat() / letters.length
  }

  private fun firstByKeys(map: Map<String, String>, keys: List<String>): String? {
    for (k in keys) {
      val v = map[k]?.trim()
      if (!v.isNullOrBlank()) return v
    }
    return null
  }

  /**
   * Resolves a MangaDex series title in English first (checking both `attributes.title` and
   * `attributes.altTitles`), then romanized (`ja-ro`/`ko-ro`/`zh-ro`), then any Latin-script
   * entry before falling back to the primary localized string.
   */
  fun resolveMangaDexTitle(
    titleMap: Map<String, String>,
    altTitles: List<Map<String, String>>
  ): String {
    val enKeys = listOf("en", "en-us", "en-gb")
    val romanKeys = listOf("ja-ro", "ko-ro", "zh-ro")

    firstByKeys(titleMap, enKeys)?.let { return it }
    for (alt in altTitles) {
      firstByKeys(alt, enKeys)?.let { return it }
    }
    firstByKeys(titleMap, romanKeys)?.let { return it }
    for (alt in altTitles) {
      firstByKeys(alt, romanKeys)?.let { return it }
    }
    titleMap.values.map { it.trim() }.firstOrNull { it.isNotBlank() && latinLetterRatio(it) >= 0.7f }?.let { return it }
    altTitles.asSequence()
      .flatMap { it.values.asSequence() }
      .map { it.trim() }
      .firstOrNull { it.length >= 2 && latinLetterRatio(it) >= 0.7f }
      ?.let { return it }
    return titleMap.values.map { it.trim() }.firstOrNull { it.isNotBlank() } ?: "Untitled Series"
  }

  /** Returns the English MangaDex description only (never an unrelated foreign-language synopsis). */
  fun resolveMangaDexEnglishDescription(descMap: Map<String, String>): String? =
    firstByKeys(descMap, listOf("en", "en-us", "en-gb"))

  /**
   * Collects readable alternate titles (English, romanized, and Latin-script aliases) so
   * details headers stay readable while keeping cross-source search aliases intact.
   */
  fun collectMangaDexReadableAltTitles(
    primaryTitle: String,
    titleMap: Map<String, String>,
    altTitles: List<Map<String, String>>,
    maxCount: Int = 8
  ): List<String> {
    val out = linkedSetOf<String>()
    val seenNorm = mutableSetOf(primaryTitle.trim().lowercase())
    fun addIfNew(raw: String?) {
      val clean = raw?.trim().orEmpty()
      if (clean.length < 2 || isBoilerplateAlt(clean)) return
      if (latinLetterRatio(clean) < 0.6f) return
      if (seenNorm.add(clean.lowercase())) out.add(clean)
    }

    val priorityKeys = listOf("en", "en-us", "en-gb", "ko-ro", "ja-ro", "zh-ro")
    for (k in priorityKeys) addIfNew(titleMap[k])
    for (alt in altTitles) {
      for (k in priorityKeys) addIfNew(alt[k])
    }
    for (alt in altTitles) {
      alt.values.forEach { addIfNew(it) }
    }
    return out.take(maxCount)
  }

  private fun parseDecimalToken(token: String): Float? {
    val normalized = token.replace('_', '.').replace('-', '.')
    return normalized.toFloatOrNull()
  }

  /**
   * Returns true when [url] belongs to [seriesSlug] using either nested paths
   * (`/manga/<slug>/chapter-1`) or flat chapter paths (`/chapter/<slug>-chapter-1`).
   */
  fun urlMatchesSeriesSlug(url: String, seriesSlug: String): Boolean {
    val slug = seriesSlug.trim().lowercase()
    if (slug.length < 3) return false
    val escaped = Regex.escape(slug)
    return Regex("""/$escaped(?:/|-|_|\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(url)
  }

  /**
   * Extracts a chapter number from a link URL and anchor text while avoiding common traps
   * like "Season 1 - Chapter 45" collapsing to 1, opaque URL IDs overriding "Chapter 12",
   * or "1 day ago" / "2024-01-15" dates.
   */
  fun extractChapterNumber(url: String, title: String): Float? {
    val cleanUrl = url.substringBefore('#').trimEnd('/')
    val cleanPath = cleanUrl.substringBefore('?').trimEnd('/')
    val query = cleanUrl.substringAfter('?', "")
    val cleanTitle = title.replace(Regex("""\s+"""), " ").trim()

    val titleExplicit = if (cleanTitle.isNotBlank()) {
      EXPLICIT_TITLE_CHAPTER_REGEX.findAll(cleanTitle).lastOrNull()?.let { m ->
        parseDecimalToken(m.groupValues[1])
      }
    } else null

    val urlExplicitMatch = EXPLICIT_URL_CHAPTER_REGEX.findAll(cleanPath).lastOrNull()
    val urlExplicit = urlExplicitMatch?.let { m -> parseDecimalToken(m.groupValues[1]) }

    val queryExplicit = if (query.isNotBlank()) {
      Regex("""(?:^|&)(?:chapter|chap|ch|ep|episode)=(\d+(?:\.\d{1,3})?)""", RegexOption.IGNORE_CASE)
        .find(query)?.groupValues?.get(1)?.let { parseDecimalToken(it) }
    } else null

    if (queryExplicit != null) return queryExplicit
    if (titleExplicit != null) {
      if (urlExplicit == null || urlExplicit == titleExplicit) return titleExplicit
      // Prefer the explicit human-readable title when the URL segment looks like a DB ID, year/date, or prefix.
      val looksLikeDateOrId = urlExplicit >= 10000f ||
        (urlExplicit in 1990f..2099f && titleExplicit < 1500f) ||
        Regex("""/chapters?/\d{4,}(?:[-_]|$)""", RegexOption.IGNORE_CASE).containsMatchIn(cleanPath) ||
        Regex("""/chapters?/\d+-[a-z]""", RegexOption.IGNORE_CASE).containsMatchIn(cleanPath)
      if (looksLikeDateOrId) return titleExplicit
      return titleExplicit
    }
    if (urlExplicit != null) return urlExplicit

    URL_TRAILING_NUM_REGEX.find(cleanPath)?.let { m ->
      val num = parseDecimalToken(m.groupValues[1])
      if (num != null && num in 0f..50000f) return num
    }

    if (cleanTitle.isNotBlank() && !RELATIVE_TIME_REGEX.containsMatchIn(cleanTitle) && !ISO_DATE_REGEX.containsMatchIn(cleanTitle)) {
      TITLE_LEADING_NUM_REGEX.find(cleanTitle)?.let { m ->
        val num = parseDecimalToken(m.groupValues[1])
        if (num != null && num in 0f..50000f) return num
      }
    }

    return null
  }

  fun extractWordPressPostId(html: String): String? {
    if (html.isBlank()) return null
    val patterns = listOf(
      Regex("""manga-chapters-holder[^>]+data-id=["'](\d+)["']""", RegexOption.IGNORE_CASE),
      Regex("""data-id=["'](\d+)["'][^>]+manga-chapters-holder""", RegexOption.IGNORE_CASE),
      Regex("""id=["']rating-post-id["'][^>]+value=["'](\d+)["']""", RegexOption.IGNORE_CASE),
      Regex("""name=["']rating-post-id["'][^>]+value=["'](\d+)["']""", RegexOption.IGNORE_CASE),
      Regex("""["']manga_id["']\s*[:=]\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE),
      Regex("""\bpostid-(\d+)\b""", RegexOption.IGNORE_CASE),
      Regex("""rel=["']shortlink["'][^>]+href=["'][^"']*[?&]p=(\d+)""", RegexOption.IGNORE_CASE)
    )
    for (p in patterns) {
      val id = p.find(html)?.groupValues?.get(1)?.trim()
      if (!id.isNullOrBlank()) return id
    }
    return null
  }

  fun <T> pickBestChapterList(vararg candidates: List<T>): List<T> =
    candidates.maxByOrNull { it.size } ?: emptyList()

  fun isChallengeHtml(body: String?, statusCode: Int? = null): Boolean {
    if (body.isNullOrBlank()) return false
    val trimmed = body.trimStart()
    if (trimmed.startsWith("{") || trimmed.startsWith("[")) return false
    val head = trimmed.take(3000).lowercase()
    val hasMarker = head.contains("just a moment...") ||
      head.contains("<title>just a moment</title>") ||
      head.contains("cf-browser-verification") ||
      head.contains("cf-turnstile") ||
      head.contains("challenges.cloudflare.com") ||
      head.contains("checking if the site connection is secure") ||
      head.contains("attention required! | cloudflare") ||
      head.contains("ddos-guard") ||
      head.contains("enable javascript and cookies to continue") ||
      head.contains("verify you are human")
    if (hasMarker) return true
    return statusCode in setOf(403, 503, 429) && head.contains("cloudflare")
  }

  fun extractMangaDexError(body: String?): String? {
    val root = parseJson(body) as? JsonNode.Obj ?: return null
    if (!root.str("result").equals("error", ignoreCase = true)) return null
    val first = root.arr("errors")?.items?.firstOrNull() as? JsonNode.Obj
    val title = first?.str("title").orEmpty()
    val detail = first?.str("detail").orEmpty()
    return listOf(title, detail).filter { it.isNotBlank() }.joinToString(": ").ifBlank { "MangaDex API error" }
  }

  /**
   * Parses Asura Scans' JSON backend (`api.asurascans.com/comics` / `asurascans.com/api/comics`),
   * handling `{ "data": [...] }`, `{ "comics": [...] }`, and `{ "series": [...] }` envelopes.
   */
  fun parseAsuraApiJson(body: String, maxItems: Int = 100): List<MangaEntity> {
    val arr = when (val root = parseJson(body)) {
      is JsonNode.Arr -> root.items
      is JsonNode.Obj -> (root.arr("data") ?: root.arr("comics") ?: root.arr("series") ?: root.arr("results"))?.items ?: return emptyList()
      else -> return emptyList()
    }
    val out = mutableListOf<MangaEntity>()
    val seen = mutableSetOf<String>()
    for (node in arr) {
      val obj = node as? JsonNode.Obj ?: continue
      val itemType = obj.str("type").ifBlank { obj.str("series_type") }.lowercase()
      if (itemType == "novel" || itemType == "webnovel" || itemType == "light_novel") continue
      val slug = obj.str("slug").trim('/')
      val name = obj.str("name").ifBlank { obj.str("title") }
      if (slug.isBlank() || name.isBlank() || !seen.add(slug)) continue
      val rawCover = obj.str("cover_url")
        .ifBlank { obj.str("coverUrl") }
        .ifBlank { obj.str("cover") }
        .ifBlank { obj.str("cover_image") }
        .ifBlank { obj.str("thumb") }
        .ifBlank { obj.str("thumbnail") }
        .ifBlank { obj.str("poster") }
        .ifBlank { obj.str("image") }
        .ifBlank { null }
      val cover = rawCover?.let { AsuraChapterParser.normalizeMediaUrl(it) ?: it }
      val status = obj.obj("status")?.str("name")?.ifBlank { null }
        ?: obj.str("status").ifBlank { null }
        ?: "Ongoing"
      val rating = obj.num("rating", 4.9).toFloat().let { if (it in 0.1f..5.0f) it else (it / 2f).coerceIn(3.5f, 5.0f) }
      val desc = obj.str("description")
        .ifBlank { obj.str("summary") }
        .ifBlank { obj.str("synopsis") }
        .replace(Regex("<[^>]*>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(900)
        .ifBlank { "Loaded live from Asura Scans." }
      val genres = obj.arr("genres")?.items?.take(4)?.mapNotNull { g ->
        when (g) {
          is JsonNode.Obj -> g.str("name").ifBlank { null }
          is JsonNode.Str -> g.value.trim().ifBlank { null }
          else -> null
        }
      }?.joinToString(", ")?.ifBlank { null } ?: "Action, Fantasy, Manhwa, Progression"

      out.add(
        MangaEntity(
          id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
          title = name,
          altTitle = "Asura Scans Live • Korean Manhwa",
          author = obj.str("author").ifBlank { "Asura Scans" },
          artist = obj.str("artist").ifBlank { "Asura Studio" },
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = cover,
          sourceName = "ASURA",
          sourceUrl = "https://asurascans.com/comics/$slug",
          synopsis = desc,
          genres = genres,
          comicType = "MANHWA",
          status = status,
          rating = rating,
          views = "Asura Live",
          totalChapters = obj.int("chapters_count", 0).takeIf { it > 0 } ?: obj.int("chapter_count", 0)
        )
      )
      if (out.size >= maxItems) break
    }
    return out
  }

  /** Parses WordPress Madara `wp-manga-search-manga` AJAX response: `{ "success": true, "data": [...] }`. */
  fun parseMangaMelonAjaxJson(body: String): List<MangaEntity> {
    val root = parseJson(body) as? JsonNode.Obj ?: return emptyList()
    val arr = root.arr("data")?.items ?: return emptyList()
    val out = mutableListOf<MangaEntity>()
    val seen = mutableSetOf<String>()
    for (node in arr) {
      val obj = node as? JsonNode.Obj ?: continue
      val title = obj.str("title")
      val url = obj.str("url")
      if (title.isBlank() || url.isBlank()) continue
      val normUrl = url.trimEnd('/') + "/"
      if (!seen.add(normUrl)) continue
      val slug = normUrl.trimEnd('/').substringAfterLast('/')
      val cover = obj.str("img").ifBlank { obj.str("thumbnail") }.ifBlank { null }
      out.add(
        MangaEntity(
          id = "melon-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
          title = title,
          altTitle = "MangaMelon Live",
          author = "MangaMelon",
          artist = "Web Release",
          coverDrawableName = "cover_murim_blade",
          coverUrl = cover,
          sourceName = "MANGAMELON",
          sourceUrl = normUrl,
          synopsis = "Loaded live from MangaMelon. Open to stream chapters ad-free.",
          genres = "Action, Fantasy, Adventure, Webtoon",
          comicType = "MANHWA",
          status = "Ongoing",
          rating = 4.8f,
          views = "MangaMelon",
          totalChapters = 0
        )
      )
    }
    return out
  }
}
