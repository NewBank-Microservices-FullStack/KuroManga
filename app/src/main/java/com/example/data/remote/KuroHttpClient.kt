package com.example.data.remote

import android.content.Context
import android.webkit.CookieManager
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object KuroHttpClient {

  const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

  /**
   * Bridges Android WebView CookieManager with OkHttp so Cloudflare clearance and session
   * cookies obtained in-app are automatically sent on API, cover, and chapter page requests.
   */
  private val webViewCookieJar = object : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
      try {
        val cm = CookieManager.getInstance()
        val urlStr = url.toString()
        for (cookie in cookies) {
          cm.setCookie(urlStr, cookie.toString())
        }
      } catch (_: Throwable) {
        // Ignore in pure JVM unit tests where CookieManager is stubbed
      }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
      return try {
        val raw = CookieManager.getInstance().getCookie(url.toString()) ?: return emptyList()
        raw.split(";")
          .mapNotNull { part ->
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
          }
      } catch (_: Throwable) {
        emptyList()
      }
    }
  }

  private val headerInterceptor = Interceptor { chain ->
    val original = chain.request()
    val host = original.url.host.lowercase()

    val referer = when {
      host.contains("asuracomic") || host.contains("asurascans") -> "https://asuracomic.net/"
      host.contains("mangamelon") -> "https://mangamelon.com/"
      host.contains("mangadex") -> "https://mangadex.org/"
      host.contains("mangapill") || host.contains("readdetectiveconan") -> "https://mangapill.com/"
      host.contains("weebcentral") || host.contains("lowee.us") || host.contains("lastation.us") || host.contains("planeptune.us") -> "https://weebcentral.com/"
      host.contains("flamecomics") -> "https://flamecomics.xyz/"
      else -> "${original.url.scheme}://${original.url.host}/"
    }

    val builder = original.newBuilder()
      .header("User-Agent", USER_AGENT)
      .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8")
      .header("Accept-Language", "en-US,en;q=0.9")

    if (original.header("Referer") == null) {
      builder.header("Referer", referer)
    }

    chain.proceed(builder.build())
  }

  val okHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .cookieJar(webViewCookieJar)
      .addInterceptor(headerInterceptor)
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()
  }

  @Volatile
  private var imageLoaderInstance: ImageLoader? = null

  fun getImageLoader(context: Context): ImageLoader {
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
        .crossfade(true)
        .build()
        .also { imageLoaderInstance = it }
    }
  }
}
