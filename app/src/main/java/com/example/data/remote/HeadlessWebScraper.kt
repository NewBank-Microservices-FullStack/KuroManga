package com.example.data.remote

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.browser.AdBlockerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Silent in-app headless WebView extractor.
 * Reuses a single persistent WebView instance (resetting via about:blank instead of calling
 * WebView.destroy() after every scrape), eliminating repeated Chromium renderer spin-up and
 * teardown crashes (`aw_browser_terminator.cc code -1`) and handling onRenderProcessGone safely.
 */
class HeadlessWebScraper(private val appContext: Context) {

  private val mutex = Mutex()

  @Volatile
  private var cachedWebView: WebView? = null

  private val recentTimeouts = ConcurrentHashMap<String, Long>()
  private var consecutiveRendererCrashes = 0
  private var cooldownUntilMs = 0L

  suspend fun extractJson(
    url: String,
    jsScript: String,
    minReadyCheckJs: String,
    timeoutMs: Long = 12_000L
  ): String? = mutex.withLock {
    val now = System.currentTimeMillis()
    if (now < cooldownUntilMs) return@withLock null

    // Skip hammering the exact same URL if it timed out within the last 20 seconds
    val lastTimeout = recentTimeouts[url]
    if (lastTimeout != null && now - lastTimeout < 20_000L) {
      return@withLock null
    }

    var timedOut = true
    val result = withTimeoutOrNull(timeoutMs) {
      withContext(Dispatchers.Main) {
        val extracted = runHeadlessExtraction(url, jsScript, minReadyCheckJs)
        timedOut = false
        extracted
      }
    }
    if (timedOut && result == null) {
      recentTimeouts[url] = System.currentTimeMillis()
    }
    result
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun getOrCreateWebView(): WebView {
    cachedWebView?.let { return it }
    CookieManager.getInstance().setAcceptCookie(true)
    return WebView(appContext.applicationContext).apply {
      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        loadWithOverviewMode = true
        useWideViewPort = true
        loadsImagesAutomatically = false
        blockNetworkImage = true
        mediaPlaybackRequiresUserGesture = true
        setGeolocationEnabled(false)
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        userAgentString = KuroHttpClient.USER_AGENT
      }
      layout(0, 0, 480, 800)
    }.also { cachedWebView = it }
  }

  private suspend fun runHeadlessExtraction(
    url: String,
    jsScript: String,
    minReadyCheckJs: String
  ): String? {
    var wv: WebView? = null
    var rendererGone = false
    return try {
      wv = getOrCreateWebView()
      wv.onResume()

      val pageFinished = suspendCancellableCoroutine<Boolean> { cont ->
        wv.webViewClient = object : WebViewClient() {
          override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
          ): WebResourceResponse? {
            val reqUrl = request?.url?.toString()
            if (AdBlockerEngine.isBlockedUrl(reqUrl)) {
              return AdBlockerEngine.emptyResponse()
            }
            return super.shouldInterceptRequest(view, request)
          }

          override fun onPageFinished(view: WebView?, finishedUrl: String?) {
            if (finishedUrl == "about:blank") return
            if (cont.isActive) cont.resume(true)
          }

          override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
          ) {
            val reqUrl = request?.url?.toString()
            if (reqUrl == "about:blank") return
            if (request?.isForMainFrame == true && cont.isActive) {
              cont.resume(false)
            }
          }

          override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?
          ): Boolean {
            rendererGone = true
            consecutiveRendererCrashes++
            if (consecutiveRendererCrashes >= 2) {
              cooldownUntilMs = System.currentTimeMillis() + 45_000L
              consecutiveRendererCrashes = 0
            }
            cachedWebView = null
            try {
              (view?.parent as? ViewGroup)?.removeView(view)
              view?.destroy()
            } catch (_: Throwable) {
            }
            if (cont.isActive) cont.resume(false)
            return true
          }
        }
        wv.loadUrl(url)
      }

      if (!pageFinished || rendererGone) return null
      consecutiveRendererCrashes = 0

      var attempts = 0
      while (attempts < 14 && !rendererGone) {
        val ready = evaluateJsString(wv, minReadyCheckJs)
        if (ready == "true") break
        delay(350L)
        attempts++
      }

      if (rendererGone) return null

      // Trigger progressive lazy-loading observers across the page
      for (y in listOf(500, 1800)) {
        if (rendererGone) return null
        evaluateJsString(wv, "(function(){ window.scrollTo(0, $y); return 'ok'; })();")
        delay(120L)
      }

      if (rendererGone) return null

      CookieManager.getInstance().flush()
      evaluateJsString(wv, jsScript)
    } catch (_: Throwable) {
      null
    } finally {
      if (!rendererGone && wv != null) {
        withContext(NonCancellable + Dispatchers.Main) {
          try {
            wv.webViewClient = WebViewClient()
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.onPause()
          } catch (_: Throwable) {
          }
        }
      }
    }
  }

  private suspend fun evaluateJsString(wv: WebView, script: String): String? =
    suspendCancellableCoroutine { cont ->
      try {
        wv.evaluateJavascript(script) { raw ->
          if (!cont.isActive) return@evaluateJavascript
          if (raw == null || raw == "null") {
            cont.resume(null)
            return@evaluateJavascript
          }
          val unquoted = try {
            if (raw.startsWith("\"") && raw.endsWith("\"")) {
              JSONTokener(raw).nextValue().toString()
            } else {
              raw
            }
          } catch (_: Exception) {
            raw
          }
          cont.resume(unquoted)
        }
      } catch (_: Throwable) {
        if (cont.isActive) cont.resume(null)
      }
    }

  companion object {
    const val ASURA_CATALOG_READY_JS =
      "(function(){ return (document.querySelectorAll('a[href*=\"series/\"]').length >= 3) ? 'true' : 'false'; })();"

    const val ASURA_CATALOG_EXTRACT_JS = """
      (function() {
        var links = document.querySelectorAll('a[href*="series/"]');
        var out = [];
        var seen = {};
        for (var i = 0; i < links.length; i++) {
          var a = links[i];
          var href = a.getAttribute('href') || '';
          if (!href || href.indexOf('/chapter/') !== -1) continue;
          var abs = href.indexOf('http') === 0 ? href : (window.location.origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].replace(/\/+$/, '');
          if (seen[norm]) continue;
          var img = a.querySelector('img');
          if (!img && a.parentElement) img = a.parentElement.querySelector('img');
          var cover = '';
          if (img) {
            cover = img.getAttribute('data-src') || img.getAttribute('src') || '';
            if (cover.indexOf('//') === 0) cover = 'https:' + cover;
            else if (cover.indexOf('/') === 0) cover = window.location.origin + cover;
          }
          var titleEl = a.querySelector('span.font-bold, span.font-medium, h3, h4, p') || a;
          var title = (titleEl.textContent || '').replace(/\s+/g, ' ').trim();
          if (!title && img) title = (img.getAttribute('alt') || '').trim();
          if (title.length < 2 || title.toLowerCase().indexOf('chapter') === 0) continue;
          seen[norm] = true;
          out.push({ title: title, url: norm, cover: cover });
          if (out.length >= 24) break;
        }
        return JSON.stringify(out);
      })();
    """

    const val ASURA_CHAPTERS_READY_JS =
      "(function(){ return (document.querySelectorAll('a[href*=\"/chapter/\"]').length >= 1) ? 'true' : 'false'; })();"

    const val ASURA_CHAPTERS_EXTRACT_JS = """
      (function() {
        var links = document.querySelectorAll('a[href*="/chapter/"]');
        var chapters = [];
        var seen = {};
        for (var i = 0; i < links.length; i++) {
          var a = links[i];
          var href = a.getAttribute('href') || '';
          if (!href) continue;
          var abs = href.indexOf('http') === 0 ? href : (window.location.origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].replace(/\/+$/, '');
          if (seen[norm]) continue;
          seen[norm] = true;
          var txt = (a.textContent || '').replace(/\s+/g, ' ').trim();
          chapters.push({ title: txt, url: norm });
        }
        var synEl = document.querySelector('span.font-medium.text-sm, div.col-span-12 p, [class*="synopsis"], .summary__content');
        var synopsis = synEl ? (synEl.textContent || '').replace(/\s+/g, ' ').trim() : '';
        var imgEl = document.querySelector('img[alt*="poster"], img[src*="storage/media"], .summary_image img');
        var cover = imgEl ? (imgEl.getAttribute('src') || imgEl.getAttribute('data-src') || '') : '';
        return JSON.stringify({ synopsis: synopsis, cover: cover, chapters: chapters });
      })();
    """

    const val MELON_CATALOG_READY_JS =
      "(function(){ return (document.querySelectorAll('a[href*=\"/manga/\"], a[href*=\"/series/\"]').length >= 3) ? 'true' : 'false'; })();"

    const val MELON_CATALOG_EXTRACT_JS = """
      (function() {
        var cards = document.querySelectorAll('.page-item-detail, .c-tabs-item__content, .bsx, .manga-item, article');
        var out = [];
        var seen = {};
        function addEntry(href, title, cover) {
          if (!href || href.indexOf('/chapter') !== -1) return;
          var abs = href.indexOf('http') === 0 ? href : (window.location.origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].replace(/\/+$/, '');
          if (seen[norm]) return;
          var cleanTitle = (title || '').replace(/\s+/g, ' ').trim();
          if (cleanTitle.length < 2) return;
          if (cover && cover.indexOf('//') === 0) cover = 'https:' + cover;
          else if (cover && cover.indexOf('/') === 0) cover = window.location.origin + cover;
          seen[norm] = true;
          out.push({ title: cleanTitle, url: norm, cover: cover || '' });
        }
        for (var i = 0; i < cards.length; i++) {
          var c = cards[i];
          var a = c.querySelector('a[href*="/manga/"], a[href*="/series/"], a[href*="/comic/"]');
          if (!a) continue;
          var img = c.querySelector('img');
          var cover = img ? (img.getAttribute('data-src') || img.getAttribute('data-lazy-src') || img.getAttribute('src') || '') : '';
          var t = a.getAttribute('title') || (c.querySelector('h3, h4, .post-title, .tt') || a).textContent || '';
          addEntry(a.getAttribute('href'), t, cover);
          if (out.length >= 24) break;
        }
        if (out.length === 0) {
          var allLinks = document.querySelectorAll('a[href*="/manga/"], a[href*="/series/"]');
          for (var j = 0; j < allLinks.length; j++) {
            var lnk = allLinks[j];
            var im = lnk.querySelector('img');
            var cov = im ? (im.getAttribute('data-src') || im.getAttribute('src') || '') : '';
            var tt = lnk.getAttribute('title') || lnk.textContent || (im ? im.getAttribute('alt') : '');
            addEntry(lnk.getAttribute('href'), tt, cov);
            if (out.length >= 24) break;
          }
        }
        return JSON.stringify(out);
      })();
    """

    const val MELON_CHAPTERS_READY_JS =
      "(function(){ return (document.querySelectorAll('.wp-manga-chapter a, li.wp-manga-chapter a, a[href*=\"chapter\"]').length >= 1) ? 'true' : 'false'; })();"

    const val MELON_CHAPTERS_EXTRACT_JS = """
      (function() {
        var links = document.querySelectorAll('.wp-manga-chapter a, li.wp-manga-chapter a, .eplister a, a[href*="chapter"]');
        var chapters = [];
        var seen = {};
        for (var i = 0; i < links.length; i++) {
          var a = links[i];
          var href = a.getAttribute('href') || '';
          if (!href || href === '#') continue;
          var abs = href.indexOf('http') === 0 ? href : (window.location.origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].replace(/\/+$/, '');
          if (seen[norm]) continue;
          seen[norm] = true;
          var txt = (a.textContent || '').replace(/\s+/g, ' ').trim();
          chapters.push({ title: txt, url: norm });
        }
        var synEl = document.querySelector('.summary__content, .description-summary, .entry-content');
        var synopsis = synEl ? (synEl.textContent || '').replace(/\s+/g, ' ').trim() : '';
        var imgEl = document.querySelector('.summary_image img, .thumb img');
        var cover = imgEl ? (imgEl.getAttribute('data-src') || imgEl.getAttribute('src') || '') : '';
        return JSON.stringify({ synopsis: synopsis, cover: cover, chapters: chapters });
      })();
    """

    const val CHAPTER_PAGES_READY_JS =
      "(function(){ return (document.querySelectorAll('.reading-content img, #readerarea img, .chapter-content img, img.js-page, img[src*=\"storage/media\"], img[data-src*=\"http\"], section img[src*=\"http\"]').length >= 2) ? 'true' : 'false'; })();"

    fun parseExtractedJsonArray(json: String?): List<JSONObject> {
      if (json.isNullOrBlank()) return emptyList()
      return try {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
      } catch (_: Exception) {
        emptyList()
      }
    }
  }
}
