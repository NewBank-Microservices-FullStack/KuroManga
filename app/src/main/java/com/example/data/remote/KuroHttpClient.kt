package com.example.data.remote

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.BuildConfig
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object KuroHttpClient {

  const val FALLBACK_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

  val MANGADEX_USER_AGENT: String
    get() = "KuroManga/${BuildConfig.VERSION_NAME} (https://github.com/YashMane424/KuroManga)"

  @Volatile
  private var resolvedBrowserUserAgent: String = FALLBACK_USER_AGENT

  @Volatile
  private var uaInitialized: Boolean = false

  val USER_AGENT: String
    get() = resolvedBrowserUserAgent

  /**
   * Strips the Android WebView `; wv` token so sites treat requests as standard mobile Chrome
   * while preserving the device's real Chromium version (matching `Sec-CH-UA` and TLS JA4).
   */
  fun normalizeBrowserUserAgent(rawUa: String): String {
    val trimmed = rawUa.trim()
    if (trimmed.isBlank()) return FALLBACK_USER_AGENT
    return trimmed
      .replace(Regex(""";\s*wv(?=\))""", RegexOption.IGNORE_CASE), "")
      .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*""", RegexOption.IGNORE_CASE), "")
      .replace(Regex("""\s{2,}"""), " ")
      .trim()
      .ifBlank { FALLBACK_USER_AGENT }
  }

  private val webViewInitLock = Any()

  /**
   * Resolves and caches the real system Chromium WebView User-Agent once per process so all
   * WebViews (Browser tab, background scraper, verify popup) and OkHttp share the exact same UA.
   */
  fun resolveBrowserUserAgent(context: Context?): String {
    if (uaInitialized || context == null) return resolvedBrowserUserAgent
    return synchronized(webViewInitLock) {
      if (uaInitialized) return@synchronized resolvedBrowserUserAgent
      try {
        val appCtx = context.applicationContext
        val raw = WebSettings.getDefaultUserAgent(appCtx)
        val normalized = normalizeBrowserUserAgent(raw)
        resolvedBrowserUserAgent = normalized
        uaInitialized = true
        runCatching { CookieManager.getInstance() }
        normalized
      } catch (_: Throwable) {
        resolvedBrowserUserAgent
      }
    }
  }

  fun flushCookies() {
    try {
      CookieManager.getInstance().flush()
    } catch (_: Throwable) {
      // Ignore in JVM unit tests where CookieManager is stubbed
    }
  }

  private val sharedConnectionPool = ConnectionPool(8, 5, TimeUnit.MINUTES)

  /**
   * Bridges Android WebView CookieManager with OkHttp so Cloudflare clearance and session
   * cookies obtained in any in-app WebView are sent on HTML, cover, and chapter page requests.
   */
  private val webViewCookieJar = object : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
      try {
        val cm = CookieManager.getInstance()
        val urlStr = url.toString()
        for (cookie in cookies) {
          runCatching { cm.setCookie(urlStr, cookie.toString()) }
        }
      } catch (_: Throwable) {
      }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
      return try {
        val raw = CookieManager.getInstance().getCookie(url.toString()) ?: return emptyList()
        raw.split(";")
          .mapNotNull { part ->
            runCatching {
              val trimmed = part.trim()
              val eqIdx = trimmed.indexOf('=')
              if (eqIdx <= 0) return@mapNotNull null
              val name = trimmed.substring(0, eqIdx).trim()
              val value = trimmed.substring(eqIdx + 1).trim()
              Cookie.Builder()
                .name(name)
                .value(value)
                .domain(url.host)
                .build()
            }.getOrNull()
          }
      } catch (_: Throwable) {
        emptyList()
      }
    }
  }

  private val headerInterceptor = Interceptor { chain ->
    val original = chain.request()
    val omitReferer = original.header(ImageRequestSupport.HEADER_OMIT_REFERER) == "1"

    val builder = original.newBuilder()
      .removeHeader(ImageRequestSupport.HEADER_OMIT_REFERER)
      .header("User-Agent", resolvedBrowserUserAgent)
      .header("Accept-Language", "en-US,en;q=0.9")

    if (original.header("Accept") == null) {
      builder.header(
        "Accept",
        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8"
      )
    }

    if (omitReferer) {
      builder.removeHeader("Referer")
    } else if (original.header("Referer") == null) {
      val referer = ImageRequestSupport.resolveRefererForImageUrl(original.url.toString())
      if (!referer.isNullOrBlank()) {
        builder.header("Referer", referer)
      }
    }

    chain.proceed(builder.build())
  }

  /**
   * Bounded transient retry interceptor for idempotent GET requests (429 / 5xx / timeout / reset).
   * Respects Retry-After headers when present and caps backoff so UI stays responsive.
   */
  private val transientRetryInterceptor = Interceptor { chain ->
    val request = chain.request()
    if (!request.method.equals("GET", ignoreCase = true)) {
      return@Interceptor chain.proceed(request)
    }

    val maxRetries = 2
    var attempt = 0
    while (attempt <= maxRetries) {
      try {
        val response = chain.proceed(request)
        if (!ImageRequestSupport.isRetryableHttpCode(response.code) || attempt >= maxRetries) {
          return@Interceptor response
        }
        val waitMs = ImageRequestSupport.parseRetryAfterMs(response.header("Retry-After"))
          ?: (350L * (attempt + 1))
        response.close()
        attempt++
        try {
          Thread.sleep(waitMs)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          throw java.io.InterruptedIOException("Retry interrupted")
        }
      } catch (e: java.io.IOException) {
        val isCancel = e.message?.contains("Canceled", ignoreCase = true) == true
        if (isCancel || attempt >= maxRetries || (e is java.io.InterruptedIOException && e.message == "Retry interrupted")) {
          throw e
        }
        attempt++
        try {
          Thread.sleep(350L * attempt)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          throw e
        }
      }
    }
    chain.proceed(request)
  }

  private val mangaDexHeaderInterceptor = Interceptor { chain ->
    val original = chain.request()
    val req = original.newBuilder()
      .header("User-Agent", MANGADEX_USER_AGENT)
      .header("Accept", "application/json")
      .header("Accept-Language", "en-US,en;q=0.9")
      .removeHeader("Referer")
      .build()
    chain.proceed(req)
  }

  val okHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectionPool(sharedConnectionPool)
      .cookieJar(webViewCookieJar)
      .addInterceptor(headerInterceptor)
      .addInterceptor(transientRetryInterceptor)
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()
  }

  /**
   * Dedicated client for `api.mangadex.org`: uses an honest application User-Agent,
   * JSON Accept header, and NO browser Referer or mangadex.org cookies per MangaDex API rules.
   */
  val mangaDexApiClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectionPool(sharedConnectionPool)
      .cookieJar(CookieJar.NO_COOKIES)
      .addInterceptor(mangaDexHeaderInterceptor)
      .addInterceptor(transientRetryInterceptor)
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(12, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()
  }

  @Volatile
  private var imageLoaderInstance: ImageLoader? = null

  fun getImageLoader(context: Context): ImageLoader {
    resolveBrowserUserAgent(context)
    return imageLoaderInstance ?: synchronized(this) {
      imageLoaderInstance ?: ImageLoader.Builder(context.applicationContext)
        .okHttpClient(okHttpClient)
        .memoryCache {
          MemoryCache.Builder(context.applicationContext)
            .maxSizePercent(0.25)
            .build()
        }
        .diskCache {
          DiskCache.Builder()
            .directory(context.applicationContext.cacheDir.resolve("coil_image_cache"))
            .maxSizeBytes(120L * 1024 * 1024)
            .build()
        }
        .build()
        .also { imageLoaderInstance = it }
    }
  }
}
