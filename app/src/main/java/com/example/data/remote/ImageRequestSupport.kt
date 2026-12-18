package com.example.data.remote

import org.json.JSONArray
import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.util.Locale

enum class RefererMode {
  AUTO_HOST,
  NO_REFERER
}

enum class ImageFormat(val extension: String) {
  JPEG("jpg"),
  PNG("png"),
  GIF("gif"),
  WEBP("webp"),
  AVIF("avif"),
  BMP("bmp")
}

object ImageRequestSupport {

  /**
   * Internal marker header stripped by [KuroHttpClient] before sending the request so callers
   * can cleanly request a Referer-free fallback pass on strict or hotlink-free CDNs.
   */
  const val HEADER_OMIT_REFERER = "X-Kuro-Omit-Referer"

  private val mangadexAtHomePathRegex = Regex("""/(?:data|data-saver)/[a-f0-9]{32}/""", RegexOption.IGNORE_CASE)
  private val expiringQueryParamRegex = Regex(
    """(?:^|[?&])(?:expires|exp|x-amz-expires|x-amz-signature|x-goog-expires|x-goog-signature|sig|signature|token|hdnts|policy|key-pair-id)=""",
    RegexOption.IGNORE_CASE
  )

  const val MANGADEX_AT_HOME_TTL_MS = 12L * 60L * 1000L
  const val EXPIRING_TOKEN_TTL_MS = 20L * 60L * 1000L
  const val DEFAULT_PAGE_CACHE_TTL_MS = 6L * 60L * 60L * 1000L

  const val MIN_VALID_IMAGE_BYTES = 512L

  fun extractHost(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val trimmed = url.trim()
    return runCatching {
      URI(trimmed).host?.lowercase(Locale.ROOT)?.trimEnd('.')
    }.getOrNull()?.takeIf { it.isNotBlank() }
      ?: Regex("""^https?://([^/:?#]+)""", RegexOption.IGNORE_CASE)
        .find(trimmed)
        ?.groupValues
        ?.getOrNull(1)
        ?.lowercase(Locale.ROOT)
        ?.trimEnd('.')
        ?.takeIf { it.isNotBlank() }
  }

  fun extractOrigin(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val trimmed = url.trim()
    val match = Regex("""^(https?://[^/?#]+)""", RegexOption.IGNORE_CASE).find(trimmed)
    return match?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)?.let { "$it/" }
  }

  fun isMangaDexAtHomeUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase(Locale.ROOT)
    return lower.contains("mangadex.network") || mangadexAtHomePathRegex.containsMatchIn(lower)
  }

  fun hasExpiringTokenQuery(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    return expiringQueryParamRegex.containsMatchIn(url)
  }

  fun getCachedPageUrlTtlMs(pageUrls: List<String>): Long {
    if (pageUrls.isEmpty()) return 0L
    var ttl = DEFAULT_PAGE_CACHE_TTL_MS
    for (url in pageUrls) {
      if (isMangaDexAtHomeUrl(url)) {
        return MANGADEX_AT_HOME_TTL_MS
      }
      if (hasExpiringTokenQuery(url)) {
        ttl = minOf(ttl, EXPIRING_TOKEN_TTL_MS)
      }
    }
    return ttl
  }

  fun isCachedPageListFresh(cachedAtMs: Long, nowMs: Long, pageUrls: List<String>): Boolean {
    if (pageUrls.isEmpty()) return false
    if (cachedAtMs <= 0L || nowMs < cachedAtMs) return false
    return (nowMs - cachedAtMs) < getCachedPageUrlTtlMs(pageUrls)
  }

  /**
   * Resolves the Referer strictly from the image URL's actual host (never from a manga's
   * saved source label), preventing broken headers on cross-source mirrors and community CDNs.
   */
  fun resolveRefererForImageUrl(
    imageUrl: String,
    mode: RefererMode = RefererMode.AUTO_HOST
  ): String? {
    if (mode == RefererMode.NO_REFERER) return null
    val host = extractHost(imageUrl) ?: return null
    if (host.startsWith("api.mangadex.org")) return null

    return when {
      isMangaDexAtHomeUrl(imageUrl) || host.contains("mangadex") -> "https://mangadex.org/"
      host.contains("asurascans") -> "https://asurascans.com/"
      host.contains("asuracomic") -> "https://asuracomic.net/"
      host.contains("mangapill") || host.contains("readdetectiveconan") -> "https://mangapill.com/"
      host.contains("weebcentral") ||
        host.contains("lowee.us") ||
        host.contains("lastation.us") ||
        host.contains("planeptune.us") ||
        host.contains("compsci88") ||
        host.contains("mangasee") ||
        host.contains("manga4life") -> "https://weebcentral.com/"
      host.contains("mangamelon") -> "https://mangamelon.com/"
      host.contains("flamecomics") || host.contains("flamecdn") -> "https://flamecomics.xyz/"
      host.contains("bato.to") || host.contains("zbato") -> "https://bato.to/"
      host.contains("comick") -> "https://comick.io/"
      host.contains("manganato") || host.contains("mkklcdn") -> "https://chapmanganato.to/"
      else -> extractOrigin(imageUrl)
    }
  }

  fun isRetryableHttpCode(code: Int): Boolean {
    return code == 408 || code == 429 || code in 500..504 || code in 520..524
  }

  fun isLikelyExpiredLinkHttpCode(code: Int): Boolean {
    return code == 401 || code == 403 || code == 404 || code == 410
  }

  fun parseRetryAfterMs(headerValue: String?, maxMs: Long = 4_000L): Long? {
    val seconds = headerValue?.trim()?.toLongOrNull() ?: return null
    if (seconds <= 0L) return null
    return (seconds * 1000L).coerceAtMost(maxMs)
  }

  fun isLikelyHtmlOrErrorContentType(contentType: String?): Boolean {
    if (contentType.isNullOrBlank()) return false
    val lower = contentType.lowercase(Locale.ROOT)
    return lower.contains("text/html") ||
      lower.contains("application/json") ||
      lower.contains("text/plain") ||
      lower.contains("text/xml") ||
      lower.contains("application/xml") ||
      lower.contains("image/svg+xml")
  }

  fun detectImageFormat(bytes: ByteArray, length: Int = bytes.size): ImageFormat? {
    val len = minOf(length, bytes.size)
    if (len < 12) return null

    // JPEG: FF D8 FF
    if (b(bytes, 0) == 0xFF && b(bytes, 1) == 0xD8 && b(bytes, 2) == 0xFF) {
      return ImageFormat.JPEG
    }

    // PNG: 89 50 4E 47 0D 0A 1A 0A
    if (
      b(bytes, 0) == 0x89 && b(bytes, 1) == 0x50 && b(bytes, 2) == 0x4E && b(bytes, 3) == 0x47 &&
      b(bytes, 4) == 0x0D && b(bytes, 5) == 0x0A && b(bytes, 6) == 0x1A && b(bytes, 7) == 0x0A
    ) {
      return ImageFormat.PNG
    }

    // GIF: GIF87a or GIF89a
    if (
      b(bytes, 0) == 0x47 && b(bytes, 1) == 0x49 && b(bytes, 2) == 0x46 &&
      b(bytes, 3) == 0x38 && (b(bytes, 4) == 0x37 || b(bytes, 4) == 0x39) && b(bytes, 5) == 0x61
    ) {
      return ImageFormat.GIF
    }

    // WebP: RIFF????WEBP
    if (
      b(bytes, 0) == 0x52 && b(bytes, 1) == 0x49 && b(bytes, 2) == 0x46 && b(bytes, 3) == 0x46 &&
      b(bytes, 8) == 0x57 && b(bytes, 9) == 0x45 && b(bytes, 10) == 0x42 && b(bytes, 11) == 0x50
    ) {
      return ImageFormat.WEBP
    }

    // AVIF / HEIF: ????ftyp(avif|avis|heic|heix|hevc|mif1|msf1)
    if (
      b(bytes, 4) == 0x66 && b(bytes, 5) == 0x74 && b(bytes, 6) == 0x79 && b(bytes, 7) == 0x70
    ) {
      val brand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
      if (brand == "avif" || brand == "avis" || brand == "heic" || brand == "heix" ||
        brand == "hevc" || brand == "mif1" || brand == "msf1"
      ) {
        return ImageFormat.AVIF
      }
    }

    // BMP: BM
    if (b(bytes, 0) == 0x42 && b(bytes, 1) == 0x4D) {
      return ImageFormat.BMP
    }

    return null
  }

  fun isValidImageBytes(bytes: ByteArray, minBytes: Int = MIN_VALID_IMAGE_BYTES.toInt()): Boolean {
    if (bytes.size < minBytes) return false
    return detectImageFormat(bytes, bytes.size) != null
  }

  fun isValidLocalImageFile(file: File, minBytes: Long = MIN_VALID_IMAGE_BYTES): Boolean {
    if (!file.isFile || file.length() < minBytes) return false
    return runCatching {
      val header = ByteArray(32)
      val read = FileInputStream(file).use { it.read(header) }
      read >= 12 && detectImageFormat(header, read) != null
    }.getOrDefault(false)
  }

  fun isFileInsideDirectory(file: File, directory: File): Boolean {
    return runCatching {
      val dirPath = directory.canonicalFile.path
      val filePath = file.canonicalFile.path
      val prefix = if (dirPath.endsWith(File.separator)) dirPath else "$dirPath${File.separator}"
      filePath.startsWith(prefix)
    }.getOrDefault(false)
  }

  fun buildMangaDexAtHomePageUrls(
    baseUrl: String,
    hash: String,
    dataFiles: List<String>,
    dataSaverFiles: List<String>,
    preferDataSaver: Boolean
  ): List<String> {
    val cleanBase = baseUrl.trim().trimEnd('/')
    val cleanHash = hash.trim()
    if (cleanBase.isBlank() || cleanHash.isBlank()) return emptyList()

    val useSaver = (preferDataSaver && dataSaverFiles.isNotEmpty()) || dataFiles.isEmpty()
    val chosenFiles = if (useSaver) dataSaverFiles else dataFiles
    val folder = if (useSaver) "data-saver" else "data"

    return chosenFiles
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .map { "$cleanBase/$folder/$cleanHash/$it" }
  }

  fun jsonArrayToStrings(arr: JSONArray?): List<String> {
    if (arr == null || arr.length() == 0) return emptyList()
    val out = ArrayList<String>(arr.length())
    for (i in 0 until arr.length()) {
      val item = arr.optString(i)
      if (item.isNotBlank()) out.add(item)
    }
    return out
  }

  private fun b(bytes: ByteArray, idx: Int): Int = bytes[idx].toInt() and 0xFF
}
