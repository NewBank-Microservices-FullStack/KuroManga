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
      OnlineSource.ASURA -> if (enc.isNotBlank()) "https://asuracomic.net/series?page=1&name=$enc" else "https://asuracomic.net/series?page=1"
      OnlineSource.MANGAMELON -> if (enc.isNotBlank()) "https://mangamelon.com/?s=$enc&post_type=wp-manga" else "https://mangamelon.com/"
      OnlineSource.MANGADEX -> if (enc.isNotBlank()) "https://mangadex.org/titles?q=$enc" else "https://mangadex.org/titles?order=followedCount.desc"
      OnlineSource.WEEBCENTRAL -> if (enc.isNotBlank()) "https://weebcentral.com/search?text=$enc" else "https://weebcentral.com/"
      OnlineSource.MANGAPILL -> if (enc.isNotBlank()) "https://mangapill.com/search?q=$enc" else "https://mangapill.com/"
      OnlineSource.ALL -> "https://asuracomic.net/"
    }
  }

  fun buildMangaDexSearchUrl(
    page: Int,
    query: String,
    comicType: String,
    minimal: Boolean = false
  ): String {
    val limit = 16
    val offset = ((page - 1).coerceAtLeast(0)) * limit
    val builder = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
      .addQueryParameter("limit", limit.toString())
      .addQueryParameter("offset", offset.toString())
      .addQueryParameter("includes[]", "cover_art")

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
    val builder = "https://gg.asuracomic.net/api/series".toHttpUrl().newBuilder()
      .addQueryParameter("page", page.coerceAtLeast(1).toString())
      .addQueryParameter("order", "update")
    val trimmed = query.trim()
    if (trimmed.isNotBlank()) {
      builder.addQueryParameter("name", trimmed)
    }
    return builder.build().toString()
  }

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
   * Parses AsuraComic's JSON backend (`gg.asuracomic.net/api/series`), handling both
   * `{ "data": [...] }` and `{ "series": [...] }` envelopes.
   */
  fun parseAsuraApiJson(body: String): List<MangaEntity> {
    val arr = when (val root = parseJson(body)) {
      is JsonNode.Arr -> root.items
      is JsonNode.Obj -> (root.arr("data") ?: root.arr("series"))?.items ?: return emptyList()
      else -> return emptyList()
    }
    val out = mutableListOf<MangaEntity>()
    val seen = mutableSetOf<String>()
    for (node in arr) {
      val obj = node as? JsonNode.Obj ?: continue
      val slug = obj.str("slug").trim('/')
      val name = obj.str("name").ifBlank { obj.str("title") }
      if (slug.isBlank() || name.isBlank() || !seen.add(slug)) continue
      val cover = obj.str("thumb")
        .ifBlank { obj.str("cover") }
        .ifBlank { obj.str("poster") }
        .ifBlank { null }
      val status = obj.obj("status")?.str("name")?.ifBlank { null }
        ?: obj.str("status").ifBlank { null }
        ?: "Ongoing"
      val rating = obj.num("rating", 4.9).toFloat().let { if (it in 0.1f..5.0f) it else (it / 2f).coerceIn(3.5f, 5.0f) }
      val desc = obj.str("description")
        .ifBlank { obj.str("summary") }
        .replace(Regex("<[^>]*>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(900)
        .ifBlank { "Loaded live from AsuraComic." }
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
          altTitle = "AsuraComic Live • Korean Manhwa",
          author = obj.str("author").ifBlank { "Asura Scans" },
          artist = obj.str("artist").ifBlank { "Asura Studio" },
          coverDrawableName = "cover_shadow_hunter",
          coverUrl = cover,
          sourceName = "ASURA",
          sourceUrl = "https://asuracomic.net/series/$slug",
          synopsis = desc,
          genres = genres,
          comicType = "MANHWA",
          status = status,
          rating = rating,
          views = "Asura Live",
          totalChapters = obj.int("chapters_count", 0)
        )
      )
      if (out.size >= 24) break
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
