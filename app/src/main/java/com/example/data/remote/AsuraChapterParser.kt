package com.example.data.remote

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Pure, Android-free URL normalization, legacy `asuracomic.net` → `asurascans.com` migration,
 * locked-chapter detection, and strict cover-free chapter-page extraction for Asura Scans.
 */
object AsuraChapterParser {

  const val PRIMARY_ORIGIN = "https://asurascans.com"
  const val PRIMARY_CDN_ORIGIN = "https://cdn.asurascans.com"

  private val trailingHexHashRegex = Regex("""-[0-9a-f]{6,10}$""", RegexOption.IGNORE_CASE)
  private val storageMediaIdRegex = Regex("""/storage/media/(\d+)""", RegexOption.IGNORE_CASE)
  private val asuraCoverPathRegex = Regex("""/asura-images/(?:covers?|posters?|comics?)/([^?#]+)""", RegexOption.IGNORE_CASE)
  private val variantSuffixRegex = Regex("""(?:-(?:thumb-small|thumb-large|thumbnail|thumb|optimized|small|medium|large))(?=\.[a-z0-9]+$)""", RegexOption.IGNORE_CASE)
  private val originRegex = Regex("""^(https?://[^/]+)""", RegexOption.IGNORE_CASE)
  private val numericSegmentRegex = Regex("""^\d+(?:\.\d+)?$""")
  private val comicsNumericChapterRegex = Regex("""/comics/[^/]+/\d+(?:\.\d+)?/?(?:[?#]|$)""", RegexOption.IGNORE_CASE)
  private val pagesArrayKeyRegex = Regex(
    """"(?:pages|chapter_pages|chapterPages|images|page_list|chapterImages|media|files)"\s*:\s*\[""",
    RegexOption.IGNORE_CASE
  )
  private val pageKeyNames = setOf(
    "pages", "chapter_pages", "chapterpages", "images", "page_list", "chapterimages", "media", "files"
  )
  private val coverJsonFieldNames = setOf(
    "thumb", "thumbnail", "cover", "cover_url", "coverurl", "cover_image", "coverimage",
    "poster", "poster_url", "banner", "series_thumb", "series_cover", "comic_cover"
  )
  private val coverJsonFieldRegex = Regex(
    """"(?:thumb|thumbnail|cover|cover_url|coverUrl|cover_image|coverImage|poster|poster_url|banner|series_thumb|series_cover|comic_cover)"\s*:\s*"((?:https?:|//|/)[^"\\]+)"""",
    RegexOption.IGNORE_CASE
  )
  private val metaImageRegex1 = Regex(
    """<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)["'][^>]+content=["']([^"']+)["']""",
    RegexOption.IGNORE_CASE
  )
  private val metaImageRegex2 = Regex(
    """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:image|twitter:image)["']""",
    RegexOption.IGNORE_CASE
  )
  private val scriptStyleChromeRegex = Regex(
    """<(script|style|header|nav|footer|aside|noscript)\b[^>]*>.*?</\1>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
  )
  private val anchorBlockRegex = Regex(
    """<a\b([^>]*)>(.*?)</a>""",
    setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
  )
  private val imgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
  private val altAttrRegex = Regex("""\balt=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
  private val hrefAttrRegex = Regex("""\bhref=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
  private val readerContainerOpenRegex = Regex(
    """<(div|section|main|article)\b[^>]*\b(?:class|id)=["'][^"']*(?:reader|chapter[-_]?(?:content|pages|images|reader|body)|reading[-_]?content|w-full\s+mx-auto|pages[-_]?container)[^"']*["'][^>]*>""",
    RegexOption.IGNORE_CASE
  )
  private val chapterPageAltRegex = Regex(
    """\b(?:chapter\s*(?:\d+\s*[-:]?\s*)?page|page\s*\d+|panel\s*\d+)\b""",
    RegexOption.IGNORE_CASE
  )
  private val coverAltRegex = Regex(
    """\b(?:poster|cover|thumbnail|thumb|avatar|logo|icon|banner)\b""",
    RegexOption.IGNORE_CASE
  )
  private val pageNumInAltRegex = Regex("""(\d+)""")
  private val imageExtRegex = Regex("""\.(?:webp|jpe?g|png|avif)(?:$|[?#])""", RegexOption.IGNORE_CASE)
  private val orderFieldRegex = Regex(""""(?:order|page|page_number|pageNumber)"\s*:\s*(\d+)""", RegexOption.IGNORE_CASE)
  private val nextImageUrlParamRegex = Regex("""[?&]url=([^&]+)""", RegexOption.IGNORE_CASE)
  private val htmlTagStripRegex = Regex("""<[^>]+>""")

  private val seriesObjectIndicatorKeys = setOf(
    "slug", "series_type", "series_status", "comic_type", "rating",
    "chapters", "chapters_count", "genres", "thumb", "thumbnail", "synopsis", "description"
  )

  private val globalJunkTokens = listOf(
    "discord", "paypal", "ko-fi", "patreon", "adserver", "spinner",
    "blank.gif", "spacer.", "favicon", ".svg", "recruitment",
    "asura-plus", "asuraplus", "watermark"
  )

  private val junkPathSegments = listOf(
    "/covers/", "/cover/", "/posters/", "/poster/", "/thumbs/", "/thumb/",
    "/thumbnails/", "/avatars/", "/avatar/", "/logos/", "/logo/",
    "/icons/", "/icon/", "/banners/", "/banner/", "/asura-images/covers/",
    "/asura-images/posters/", "/asura-images/banners/"
  )

  private val filenameJunkTokens = listOf(
    "thumb", "avatar", "logo", "icon", "banner", "poster",
    "cover-", "-cover.", "cover_", "_cover", "placeholder", "default-cover", "no-image"
  )

  private val lockedPhrases = listOf(
    "this chapter is locked",
    "unlock this chapter",
    "early access chapter",
    "subscribe to asura plus",
    "subscribe to asura+",
    "asura plus members",
    "login to read this chapter",
    "sign in to read this chapter",
    "sign in to unlock",
    "premium chapter",
    "available to read for free in",
    "public release in",
    "unlock with coins",
    "buy coins to unlock"
  )

  private data class IndexedPage(
    val order: Double?,
    val index: Int,
    val url: String
  )

  fun isAsuraUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase(Locale.ROOT)
    return lower.contains("asurascans") || lower.contains("asuracomic")
  }

  fun isLegacyAsuraComicUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    return url.lowercase(Locale.ROOT).contains("asuracomic")
  }

  fun isChapterPageUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase(Locale.ROOT)
    return lower.contains("/chapter/") ||
      lower.contains("/chapter-") ||
      comicsNumericChapterRegex.containsMatchIn(lower)
  }

  fun isMalformedAsuraChapterUrl(url: String?): Boolean {
    if (!isAsuraUrl(url) || url.isNullOrBlank()) return false
    val lower = url.lowercase(Locale.ROOT)
    if (isLegacyAsuraComicUrl(lower)) return true
    if (lower.contains("/series/comics/")) return true
    return lower.contains("/chapter") && !lower.contains("/comics/") && !lower.contains("/series/")
  }

  fun extractSeriesSlug(url: String?): String {
    if (url.isNullOrBlank()) return ""
    var clean = url.trim().substringBefore('?').substringBefore('#').trimEnd('/')
    clean = clean.replace(Regex("""/series/comics/""", RegexOption.IGNORE_CASE), "/comics/")
    val marker = listOf("/comics/", "/series/")
      .map { it to clean.indexOf(it, ignoreCase = true) }
      .filter { it.second >= 0 }
      .minByOrNull { it.second }
      ?: return ""
    val after = clean.substring(marker.second + marker.first.length)
    val firstSeg = after.substringBefore("/").trim('/')
    return if (firstSeg.equals("chapter", true) || firstSeg.startsWith("chapter-", true)) "" else firstSeg
  }

  fun extractBaseSlug(url: String?): String {
    val slug = extractSeriesSlug(url).lowercase(Locale.ROOT)
    return if (slug.isBlank()) "" else slug.replace(trailingHexHashRegex, "")
  }

  /**
   * Migrates any legacy `asuracomic.net` series URL (or accidental `/series/comics/...` path)
   * onto `https://asurascans.com/comics/<slug>`, stripping the legacy 8-hex suffix when migrating
   * off `asuracomic.net`.
   */
  fun migrateLegacySeriesUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim().replace("\\/", "/").substringBefore('?').substringBefore('#').trimEnd('/')
    if (trimmed.isBlank()) return ""
    if (!isAsuraUrl(trimmed)) return trimmed
    val fromLegacy = isLegacyAsuraComicUrl(trimmed)
    val slug = if (fromLegacy) extractBaseSlug(trimmed) else extractSeriesSlug(trimmed)
    if (slug.isBlank()) {
      val path = originRegex.find(trimmed)?.let { trimmed.removePrefix(it.groupValues[1]) } ?: ""
      val repaired = path.replace(Regex("""^/series/comics/""", RegexOption.IGNORE_CASE), "/comics/")
      return "$PRIMARY_ORIGIN$repaired".trimEnd('/')
    }
    return "$PRIMARY_ORIGIN/comics/$slug"
  }

  /**
   * Normalizes relative/absolute Asura chapter URLs onto `https://asurascans.com/comics/...`.
   * Rewrites legacy `asuracomic.net` origins and strips their old trailing hex hash, repairs
   * `/series/comics/`, and preserves exact slugs on live `asurascans.com` links.
   */
  fun normalizeAsuraChapterUrl(rawHref: String, seriesUrl: String): String {
    val raw = rawHref.trim()
      .replace("\\/", "/")
      .substringBefore('?')
      .substringBefore('#')
      .trimEnd('/')
    if (raw.isBlank()) return ""

    val seriesFromLegacy = isLegacyAsuraComicUrl(seriesUrl)
    val seriesSlug = if (seriesFromLegacy) {
      extractBaseSlug(seriesUrl)
    } else {
      extractSeriesSlug(seriesUrl)
    }

    if (raw.startsWith("//")) {
      return normalizeAsuraChapterUrl("https:$raw", seriesUrl)
    }
    if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
      if (!isAsuraUrl(raw)) return raw
      val fromLegacy = isLegacyAsuraComicUrl(raw)
      val uOrigin = originRegex.find(raw)?.groupValues?.get(1).orEmpty()
      val path = raw.removePrefix(uOrigin)
      return normalizeAsuraPath(path, seriesSlug, fromLegacy = fromLegacy)
    }
    val path = if (raw.startsWith("/")) raw else "/$raw"
    return normalizeAsuraPath(path, seriesSlug, fromLegacy = seriesFromLegacy)
  }

  private fun normalizeAsuraPath(rawPath: String, seriesSlug: String, fromLegacy: Boolean): String {
    val repaired = rawPath.replace(Regex("""^/series/comics/""", RegexOption.IGNORE_CASE), "/comics/")
    val lower = repaired.lowercase(Locale.ROOT)
    val cleanSlug: (String) -> String = { s ->
      if (fromLegacy) s.replace(trailingHexHashRegex, "") else s
    }

    if (lower.startsWith("/comics/")) {
      val rest = repaired.removePrefix("/comics/").ifBlank { return "$PRIMARY_ORIGIN/comics" }
      val first = rest.substringBefore("/")
      val tail = if (rest.contains("/")) "/" + rest.substringAfter("/") else ""
      return "$PRIMARY_ORIGIN/comics/${cleanSlug(first)}$tail"
    }
    if (lower.startsWith("/series/")) {
      val rest = repaired.removePrefix("/series/").ifBlank { return "$PRIMARY_ORIGIN/browse" }
      val first = rest.substringBefore("/")
      val tail = if (rest.contains("/")) "/" + rest.substringAfter("/") else ""
      return "$PRIMARY_ORIGIN/comics/${cleanSlug(first)}$tail"
    }
    if ((lower.startsWith("/chapter/") || lower.startsWith("/chapter-")) && seriesSlug.isNotBlank()) {
      return "$PRIMARY_ORIGIN/comics/$seriesSlug$repaired"
    }
    if (lower.contains("/chapter/") || lower.contains("/chapter-")) {
      val trimmed = repaired.trimStart('/')
      val first = trimmed.substringBefore("/")
      val tail = if (trimmed.contains("/")) "/" + trimmed.substringAfter("/") else ""
      return "$PRIMARY_ORIGIN/comics/${cleanSlug(first)}$tail"
    }
    val bare = repaired.trim('/')
    if (numericSegmentRegex.matches(bare) && seriesSlug.isNotBlank()) {
      return "$PRIMARY_ORIGIN/comics/$seriesSlug/$bare"
    }
    return "$PRIMARY_ORIGIN$repaired"
  }

  /**
   * Stable media identity key used to match cover thumbnails against full/optimized variants.
   */
  fun mediaKey(url: String): String {
    val cleaned = normalizeMediaUrl(url) ?: url.trim().replace("\\/", "/")
    val idMatch = storageMediaIdRegex.find(cleaned)
    if (idMatch != null) return "asura-media:${idMatch.groupValues[1]}"
    val asuraCover = asuraCoverPathRegex.find(cleaned)
    if (asuraCover != null) {
      val normalized = asuraCover.groupValues[1].lowercase(Locale.ROOT).replace(variantSuffixRegex, "")
      return "asura-cover:$normalized"
    }
    return cleaned.substringBefore('?').substringBefore('#').trimEnd('/')
      .lowercase(Locale.ROOT)
      .replace(variantSuffixRegex, "")
  }

  /**
   * Checks whether a URL is clearly junk, promo, or cover artwork.
   * Filename-level tokens (`banner`, `icon`, `cover-`, etc.) are checked ONLY on the final
   * filename segment so series slugs like `/chapters/banner-of-the-stars/12/01.webp` are never dropped.
   */
  fun isCoverOrJunkUrl(url: String): Boolean {
    val cleaned = url.trim().replace("\\/", "/")
    val lower = cleaned.lowercase(Locale.ROOT)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return true
    if (lower.startsWith("data:") || lower.startsWith("blob:")) return true
    if (globalJunkTokens.any { lower.contains(it) }) return true

    val noQuery = lower.substringBefore('?').substringBefore('#')
    if (junkPathSegments.any { noQuery.contains(it) }) return true

    val path = try {
      URI(noQuery).path?.lowercase(Locale.ROOT) ?: noQuery
    } catch (_: Exception) {
      noQuery
    }
    val fileName = path.substringAfterLast('/')
    if (fileName.isNotBlank() && filenameJunkTokens.any { fileName.contains(it) }) {
      return true
    }
    return false
  }

  fun detectLockedOrEarlyAccess(htmlOrText: String?): Boolean {
    if (htmlOrText.isNullOrBlank()) return false
    val stripped = htmlTagStripRegex.replace(
      scriptStyleChromeRegex.replace(htmlOrText, " "),
      " "
    ).replace(Regex("""\s+"""), " ").lowercase(Locale.ROOT)
    if (lockedPhrases.any { stripped.contains(it) }) return true
    if ((stripped.contains("asura plus") || stripped.contains("asura+")) &&
      (stripped.contains("early access") || stripped.contains("unlock"))
    ) {
      return true
    }
    return false
  }

  fun isLikelyPoisonedPageCache(
    chapterUrl: String?,
    cachedUrls: List<String>,
    knownCoverUrls: Collection<String>
  ): Boolean {
    if (cachedUrls.isEmpty() || !isAsuraUrl(chapterUrl)) return false
    if (isMalformedAsuraChapterUrl(chapterUrl)) return true
    if (cachedUrls.any { isLegacyAsuraComicUrl(it) || isCoverOrJunkUrl(it) }) return true
    if (knownCoverUrls.isEmpty()) return false
    val coverKeys = knownCoverUrls.asSequence()
      .filter { it.isNotBlank() }
      .map { mediaKey(it) }
      .toHashSet()
    return cachedUrls.any { mediaKey(it) in coverKeys }
  }

  fun filterExtractedPages(
    urls: List<String>,
    knownCoverUrls: Collection<String> = emptyList()
  ): List<String> {
    val coverKeys = knownCoverUrls.asSequence()
      .filter { it.isNotBlank() }
      .map { mediaKey(it) }
      .toHashSet()
    val out = linkedSetOf<String>()
    for (raw in urls) {
      val normalized = normalizeMediaUrl(raw) ?: continue
      if (isCoverOrJunkUrl(normalized)) continue
      if (mediaKey(normalized) in coverKeys) continue
      out.add(normalized)
    }
    return out.toList()
  }

  fun parseChapterPagesFromHtml(
    html: String,
    knownCoverUrls: Collection<String> = emptyList(),
    expectedChapterNumber: Float? = null
  ): List<String> {
    if (html.isBlank()) return emptyList()

    val astroIslands = AsuraPayloadDecoder.extractAstroIslandProps(html)
    val rscStream = AsuraPayloadDecoder.extractNextFlightPayloads(html)
    val htmlUnescaped = html.replace("\\/", "/").replace("\\\"", "\"")
    val coverKeys = collectCoverKeys(
      html = html,
      unescapedText = if (rscStream.isNotBlank()) "$rscStream\n$htmlUnescaped" else htmlUnescaped,
      astroIslands = astroIslands,
      extraCoverUrls = knownCoverUrls
    )

    // Tier 1a: Decoded Astro <astro-island props="..."> objects
    if (astroIslands.isNotEmpty()) {
      val astroPages = extractFromAstroIslands(astroIslands, coverKeys)
      if (astroPages.isNotEmpty()) return astroPages
    }

    // Tier 1b: Referenced RSC flight arrays (`"pages":"$2a"` -> `2a:[...]`)
    if (rscStream.isNotBlank()) {
      val referenced = AsuraPayloadDecoder.resolveReferencedPagesArrays(rscStream)
      var bestRef: List<String> = emptyList()
      var bestRefScore = -1L
      for ((prefix, rawArray) in referenced) {
        val arr = SourceParsers.parseJson(rawArray) as? JsonNode.Arr ?: continue
        val scored = scoreAndExtractArray(arr, coverKeys, prefix, "\"pages\"", expectedChapterNumber)
        if (scored != null && scored.first > bestRefScore) {
          bestRefScore = scored.first
          bestRef = scored.second
        }
      }
      if (bestRef.isNotEmpty()) return bestRef
    }

    val candidateStreams = buildList {
      if (rscStream.isNotBlank()) {
        add(rscStream)
        if (rscStream.contains("\\\"")) {
          add(rscStream.replace("\\/", "/").replace("\\\"", "\""))
        }
      }
      add(htmlUnescaped)
    }

    // Tier 1c: Structured `"pages": [...]` / `"images": [...]` JSON arrays
    for (stream in candidateStreams) {
      val structured = extractFromPagesArrays(stream, coverKeys, expectedChapterNumber)
      if (structured.isNotEmpty()) return structured
    }

    // Tier 2: Individual ordered page objects (`"order"` / `"page"` + image URL)
    for (stream in candidateStreams) {
      val byOrder = extractFromOrderedPageObjects(stream, coverKeys)
      if (byOrder.isNotEmpty()) return byOrder
    }

    // Tier 3: Explicit `<img>` tags with `alt` matching "chapter page" / "page N"
    val strippedHtml = scriptStyleChromeRegex.replace(html, " ")
    val withoutSeriesCards = stripSeriesCardLinks(strippedHtml)
    val altPages = extractFromChapterPageAltImgs(withoutSeriesCards, coverKeys)
    if (altPages.isNotEmpty()) return altPages

    // Tier 4: Unlinked Asura CDN `<img>` tags (real pages are never wrapped in <a> links; covers are)
    val unlinkedHtml = anchorBlockRegex.replace(strippedHtml, " ")
    val unlinkedPages = extractFromUnlinkedMediaImgs(unlinkedHtml, coverKeys, requireAsuraHost = true)
    if (unlinkedPages.size >= 2) return unlinkedPages

    // Tier 5: Reader-container fallback for vertical strip images on a shared CDN host
    val containerPages = extractFromReaderContainers(strippedHtml, coverKeys)
    if (containerPages.size >= 2) return containerPages

    return emptyList()
  }

  private fun extractFromAstroIslands(islands: List<JsonNode.Obj>, coverKeys: Set<String>): List<String> {
    var bestScore = -1L
    var bestPages: List<String> = emptyList()

    fun visit(node: JsonNode, depth: Int) {
      if (depth > 8) return
      when (node) {
        is JsonNode.Obj -> {
          for ((key, value) in node.fields) {
            val keyLower = key.lowercase(Locale.ROOT)
            if (keyLower in pageKeyNames && value is JsonNode.Arr) {
              val scored = scoreAndExtractArray(value, coverKeys, "", "\"$keyLower\"", null)
              if (scored != null && scored.first > bestScore) {
                bestScore = scored.first
                bestPages = scored.second
              }
            } else {
              visit(value, depth + 1)
            }
          }
        }
        is JsonNode.Arr -> node.items.forEach { visit(it, depth + 1) }
        else -> Unit
      }
    }

    islands.forEach { visit(it, 0) }
    return bestPages
  }

  private fun extractFromPagesArrays(
    text: String,
    coverKeys: Set<String>,
    expectedChapterNumber: Float?
  ): List<String> {
    var bestScore = -1L
    var bestPages: List<String> = emptyList()

    for (match in pagesArrayKeyRegex.findAll(text)) {
      val openIdx = match.range.last
      val rawArray = AsuraPayloadDecoder.extractBalancedContainer(text, openIdx, '[', ']') ?: continue
      val arr = SourceParsers.parseJson(rawArray) as? JsonNode.Arr ?: continue
      val contextStart = (match.range.first - 260).coerceAtLeast(0)
      val prefix = text.substring(contextStart, match.range.first)
      val scored = scoreAndExtractArray(arr, coverKeys, prefix, match.value, expectedChapterNumber)
      if (scored != null && scored.first > bestScore) {
        bestScore = scored.first
        bestPages = scored.second
      }
    }
    return bestPages
  }

  private fun scoreAndExtractArray(
    arr: JsonNode.Arr,
    coverKeys: Set<String>,
    prefix: String,
    matchedKey: String,
    expectedChapterNumber: Float?
  ): Pair<Long, List<String>>? {
    if (arr.items.isEmpty()) return null
    val expectedNumStr = expectedChapterNumber?.let {
      if (it % 1f == 0f) it.toInt().toString() else it.toString()
    }

    var looksLikeSeriesList = false
    var explicitOrderCount = 0
    var mediaHostCount = 0
    val parsed = mutableListOf<IndexedPage>()

    for ((idx, item) in arr.items.withIndex()) {
      when (item) {
        is JsonNode.Obj -> {
          val indicatorHits = item.fields.keys.count { it.lowercase(Locale.ROOT) in seriesObjectIndicatorKeys }
          val rawUrl = extractUrlFromPageObject(item)
          if (indicatorHits >= 2 || (indicatorHits >= 1 && rawUrl.isBlank())) {
            looksLikeSeriesList = true
            break
          }
          val url = normalizeMediaUrl(rawUrl) ?: continue
          if (!looksLikePageImageUrl(url) || isCoverOrJunkUrl(url) || mediaKey(url) in coverKeys) continue
          val orderNode = item.fields["order"]
            ?: item.fields["page"]
            ?: item.fields["page_number"]
            ?: item.fields["pageNumber"]
            ?: item.fields["index"]
            ?: item.fields["number"]
          val order = when (orderNode) {
            is JsonNode.Num -> orderNode.value
            is JsonNode.Str -> orderNode.value.trim().toDoubleOrNull()
            else -> null
          }
          if (order != null) explicitOrderCount++
          if (isPreferredAsuraMediaUrl(url)) mediaHostCount++
          parsed.add(IndexedPage(order = order, index = idx, url = url))
        }
        is JsonNode.Str -> {
          val url = normalizeMediaUrl(item.value) ?: continue
          if (!looksLikePageImageUrl(url) || isCoverOrJunkUrl(url) || mediaKey(url) in coverKeys) continue
          if (isPreferredAsuraMediaUrl(url)) mediaHostCount++
          parsed.add(IndexedPage(order = null, index = idx, url = url))
        }
        else -> Unit
      }
    }

    if (looksLikeSeriesList || parsed.isEmpty()) return null

    val ordered = parsed
      .sortedWith(compareBy<IndexedPage>({ it.order ?: Double.MAX_VALUE }, { it.index }))
      .map { it.url }
      .distinct()

    val keyLower = matchedKey.lowercase(Locale.ROOT)
    var score = ordered.size.toLong() * 10L
    if (keyLower.startsWith("\"pages\"") || keyLower.startsWith("\"chapter_pages\"") ||
      keyLower.startsWith("\"chapterpages\"") || keyLower.startsWith("\"page_list\"")
    ) {
      score += 500L
    }
    if (explicitOrderCount > 0) score += 2_000L + explicitOrderCount * 5L
    if (mediaHostCount > 0) score += 1_000L
    if (expectedNumStr != null &&
      Regex(""""(?:name|number|chapter_number|chapterNumber)"\s*:\s*"?${Regex.escape(expectedNumStr)}"?(?:\D|$)""")
        .containsMatchIn(prefix)
    ) {
      score += 1_500L
    }
    return score to ordered
  }

  private fun extractUrlFromPageObject(item: JsonNode.Obj): String {
    return item.str("url")
      .ifBlank { item.str("image") }
      .ifBlank { item.str("image_url") }
      .ifBlank { item.str("imageUrl") }
      .ifBlank { item.str("src") }
      .ifBlank { item.str("file") }
      .ifBlank { item.str("path") }
  }

  private fun extractFromOrderedPageObjects(text: String, coverKeys: Set<String>): List<String> {
    if (!text.contains("\"order\"", ignoreCase = true) && !text.contains("\"page\"", ignoreCase = true)) {
      return emptyList()
    }
    val parsed = mutableListOf<IndexedPage>()
    val seenUrls = hashSetOf<String>()

    for (match in orderFieldRegex.findAll(text)) {
      val openIdx = AsuraPayloadDecoder.findEnclosingOpenBrace(text, match.range.first) ?: continue
      val rawObj = AsuraPayloadDecoder.extractBalancedContainer(text, openIdx, '{', '}') ?: continue
      if (rawObj.length > 1_200) continue
      val obj = SourceParsers.parseJson(rawObj) as? JsonNode.Obj ?: continue
      if (obj.fields.keys.count { it.lowercase(Locale.ROOT) in seriesObjectIndicatorKeys } >= 2) continue
      val url = normalizeMediaUrl(extractUrlFromPageObject(obj)) ?: continue
      if (!looksLikePageImageUrl(url) || isCoverOrJunkUrl(url) || mediaKey(url) in coverKeys) continue
      if (!seenUrls.add(url)) continue
      val order = match.groupValues[1].toDoubleOrNull()
      parsed.add(IndexedPage(order = order, index = parsed.size, url = url))
    }

    if (parsed.size < 2) return emptyList()
    return parsed
      .sortedWith(compareBy<IndexedPage>({ it.order ?: Double.MAX_VALUE }, { it.index }))
      .map { it.url }
  }

  private fun collectCoverKeys(
    html: String,
    unescapedText: String,
    astroIslands: List<JsonNode.Obj>,
    extraCoverUrls: Collection<String>
  ): Set<String> {
    val keys = hashSetOf<String>()
    fun record(raw: String?) {
      if (raw.isNullOrBlank()) return
      val norm = normalizeMediaUrl(raw) ?: return
      keys.add(mediaKey(norm))
    }

    extraCoverUrls.forEach { record(it) }
    metaImageRegex1.findAll(html).forEach { record(it.groupValues[1]) }
    metaImageRegex2.findAll(html).forEach { record(it.groupValues[1]) }
    coverJsonFieldRegex.findAll(unescapedText).forEach { record(it.groupValues[1]) }

    fun visitAstro(node: JsonNode, depth: Int) {
      if (depth > 8) return
      when (node) {
        is JsonNode.Obj -> node.fields.forEach { (k, v) ->
          if (k.lowercase(Locale.ROOT) in coverJsonFieldNames && v is JsonNode.Str) {
            record(v.value)
          } else {
            visitAstro(v, depth + 1)
          }
        }
        is JsonNode.Arr -> node.items.forEach { visitAstro(it, depth + 1) }
        else -> Unit
      }
    }
    astroIslands.forEach { visitAstro(it, 0) }

    for (imgMatch in imgTagRegex.findAll(html)) {
      val tag = imgMatch.value
      val alt = altAttrRegex.find(tag)?.groupValues?.get(1).orEmpty()
      if (alt.isNotBlank() && coverAltRegex.containsMatchIn(alt) && !chapterPageAltRegex.containsMatchIn(alt)) {
        record(extractImgSrcFromTag(tag))
      }
    }

    for (aMatch in anchorBlockRegex.findAll(html)) {
      val href = hrefAttrRegex.find(aMatch.groupValues[1])?.groupValues?.get(1).orEmpty()
      if (isSeriesCardHref(href)) {
        imgTagRegex.findAll(aMatch.groupValues[2]).forEach { img ->
          record(extractImgSrcFromTag(img.value))
        }
      }
    }

    return keys
  }

  private fun isSeriesCardHref(href: String): Boolean {
    val low = href.lowercase(Locale.ROOT)
    val isSeries = low.contains("/comics/") || low.contains("/series/") || low.contains("/novels/")
    return isSeries && !isChapterPageUrl(low)
  }

  private fun stripSeriesCardLinks(html: String): String {
    return anchorBlockRegex.replace(html) { m ->
      val href = hrefAttrRegex.find(m.groupValues[1])?.groupValues?.get(1).orEmpty()
      if (isSeriesCardHref(href)) " " else m.value
    }
  }

  private fun extractFromChapterPageAltImgs(html: String, coverKeys: Set<String>): List<String> {
    val entries = mutableListOf<IndexedPage>()
    val seen = hashSetOf<String>()
    for (imgMatch in imgTagRegex.findAll(html)) {
      val tag = imgMatch.value
      val alt = altAttrRegex.find(tag)?.groupValues?.get(1).orEmpty().trim()
      if (alt.isBlank() || !chapterPageAltRegex.containsMatchIn(alt) || coverAltRegex.containsMatchIn(alt)) continue
      val url = normalizeMediaUrl(extractImgSrcFromTag(tag)) ?: continue
      if (isCoverOrJunkUrl(url) || mediaKey(url) in coverKeys || !seen.add(url)) continue
      val num = pageNumInAltRegex.findAll(alt).lastOrNull()?.groupValues?.get(1)?.toDoubleOrNull()
      entries.add(IndexedPage(order = num, index = entries.size, url = url))
    }
    if (entries.isEmpty()) return emptyList()
    val distinctNums = entries.mapNotNull { it.order }.toSet()
    return if (distinctNums.size == entries.size) {
      entries.sortedBy { it.order }.map { it.url }
    } else {
      entries.map { it.url }
    }
  }

  private fun extractFromUnlinkedMediaImgs(
    unlinkedHtml: String,
    coverKeys: Set<String>,
    requireAsuraHost: Boolean
  ): List<String> {
    val out = linkedSetOf<String>()
    for (imgMatch in imgTagRegex.findAll(unlinkedHtml)) {
      val tag = imgMatch.value
      val alt = altAttrRegex.find(tag)?.groupValues?.get(1).orEmpty()
      if (alt.isNotBlank() && coverAltRegex.containsMatchIn(alt) && !chapterPageAltRegex.containsMatchIn(alt)) continue
      val url = normalizeMediaUrl(extractImgSrcFromTag(tag)) ?: continue
      if (requireAsuraHost && !isPreferredAsuraMediaUrl(url)) continue
      if (!looksLikePageImageUrl(url) || isCoverOrJunkUrl(url) || mediaKey(url) in coverKeys) continue
      out.add(url)
    }
    return out.toList()
  }

  private fun extractFromReaderContainers(strippedHtml: String, coverKeys: Set<String>): List<String> {
    var best: List<String> = emptyList()
    for (m in readerContainerOpenRegex.findAll(strippedHtml)) {
      val sliceEnd = (m.range.last + 1 + 120_000).coerceAtMost(strippedHtml.length)
      val window = strippedHtml.substring(m.range.last + 1, sliceEnd)
      val unlinked = anchorBlockRegex.replace(window, " ")
      val candidates = extractFromUnlinkedMediaImgs(unlinked, coverKeys, requireAsuraHost = false)
      if (candidates.size >= 2) {
        val grouped = candidates.groupBy { runCatching { URI(it).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("") }
        val dominantHost = grouped.maxByOrNull { it.value.size }?.value.orEmpty()
        val chosen = if (dominantHost.size >= 2) dominantHost else emptyList()
        if (chosen.size > best.size) best = chosen
      }
    }
    return best
  }

  private fun extractImgSrcFromTag(imgTag: String): String? {
    val attrs = listOf("data-src", "data-lazy-src", "data-original", "data-cfsrc", "src", "srcset")
    for (attr in attrs) {
      val m = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(imgTag) ?: continue
      val raw = m.groupValues[1].trim()
      val candidate = if (attr == "srcset") {
        raw.split(",").lastOrNull()?.trim()?.split(" ")?.firstOrNull().orEmpty()
      } else {
        raw
      }
      if (candidate.isNotBlank() && !candidate.startsWith("data:", ignoreCase = true)) {
        return candidate
      }
    }
    return null
  }

  private fun isPreferredAsuraMediaUrl(url: String): Boolean {
    val low = url.lowercase(Locale.ROOT)
    return low.contains("/asura-images/chapters/") ||
      low.contains("/asura-images/") ||
      low.contains("cdn.asurascans.com") ||
      low.contains("/storage/media/") ||
      isAsuraUrl(low)
  }

  private fun looksLikePageImageUrl(url: String): Boolean {
    val low = url.lowercase(Locale.ROOT)
    return low.contains("/asura-images/chapters/") ||
      low.contains("/storage/media/") ||
      imageExtRegex.containsMatchIn(low)
  }

  fun normalizeMediaUrl(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    var cleaned = raw.trim()
      .replace("\\/", "/")
      .replace("&amp;", "&")
    if (cleaned.startsWith("data:", ignoreCase = true) ||
      cleaned.startsWith("javascript:", ignoreCase = true) ||
      cleaned.startsWith("blob:", ignoreCase = true)
    ) {
      return null
    }
    if (cleaned.contains("/_next/image", ignoreCase = true)) {
      val encoded = nextImageUrlParamRegex.find(cleaned)?.groupValues?.get(1)
      if (!encoded.isNullOrBlank()) {
        val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
        if (!decoded.isNullOrBlank()) {
          cleaned = decoded
        }
      }
    }
    return when {
      cleaned.startsWith("http://", ignoreCase = true) || cleaned.startsWith("https://", ignoreCase = true) -> cleaned
      cleaned.startsWith("//") -> "https:$cleaned"
      cleaned.startsWith("/asura-images/", ignoreCase = true) -> "$PRIMARY_CDN_ORIGIN$cleaned"
      cleaned.startsWith("asura-images/", ignoreCase = true) -> "$PRIMARY_CDN_ORIGIN/$cleaned"
      cleaned.startsWith("/") -> "$PRIMARY_ORIGIN$cleaned"
      else -> null
    }
  }
}
