package com.example.data.remote

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Color
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.example.browser.AdBlockerEngine
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Reused, non-interactive Chromium WebView mounted at index 0 of `android.R.id.content`
 * strictly behind the opaque Compose root at `alpha = 1f` and `(0, 0)`.
 *
 * Mounting visibly on-screen behind the app surface ensures modern Android Chromium keeps
 * `document.visibilityState === "visible"` and runs `requestAnimationFrame`, intersection
 * observers, and SPA hydration identically to the visible Browser tab, while never rendering
 * over UI or intercepting touch/focus events.
 */
class HeadlessWebScraper(private val appContext: Context) {

  private val mutex = Mutex()
  private val recentTimeouts = ConcurrentHashMap<String, Long>()
  private var consecutiveRendererCrashes = 0
  @Volatile
  private var cooldownUntilMs = 0L
  private var activeEvalCont: CancellableContinuation<String?>? = null

  init {
    activeScraperRef = WeakReference(this)
  }

  fun isInCooldown(): Boolean = System.currentTimeMillis() < cooldownUntilMs

  fun clearCooldowns() {
    recentTimeouts.clear()
    cooldownUntilMs = 0L
    consecutiveRendererCrashes = 0
  }

  /**
   * Loads `url` in the behind-surface WebView and polls with the ACTUAL `extractorJs` until
   * at least `minItems` valid entries are returned (eliminating premature navbar-link readiness).
   */
  suspend fun extractCatalog(
    url: String,
    extractorJs: String,
    minItems: Int = 3,
    timeoutMs: Long = 18_000L,
    forceRetry: Boolean = false,
    searchInputQuery: String? = null,
    matchQuery: String? = null
  ): WebExtractionResult = mutex.withLock {
    val now = System.currentTimeMillis()
    if (forceRetry) {
      clearCooldowns()
    } else {
      if (now < cooldownUntilMs) {
        return@withLock WebExtractionResult(
          finalUrl = url,
          errorReason = "Browser engine cooling down after renderer crash"
        )
      }
      val lastTimeout = recentTimeouts[url]
      if (lastTimeout != null && now - lastTimeout < 12_000L) {
        return@withLock WebExtractionResult(
          finalUrl = url,
          timedOut = true,
          errorReason = "Recently timed out; tap Refresh to retry"
        )
      }
    }

    val lastResult = AtomicReference(WebExtractionResult(finalUrl = url, timedOut = true))
    val completed = withTimeoutOrNull(timeoutMs) {
      withContext(Dispatchers.Main) {
        runCatalogExtraction(url, extractorJs, minItems, searchInputQuery, matchQuery, lastResult)
      }
    }
    val finalRes = completed ?: lastResult.get().copy(
      timedOut = true,
      errorReason = lastResult.get().errorReason ?: "Timed out after ${timeoutMs / 1000}s"
    )
    if (finalRes.timedOut && finalRes.payload.isNullOrBlank()) {
      recentTimeouts[url] = System.currentTimeMillis()
    } else if (!finalRes.payload.isNullOrBlank()) {
      recentTimeouts.remove(url)
    }
    finalRes
  }

  /**
   * Fetches JSON from `apiUrl` using Chromium's networking stack (HTTP/3, DoH, cookies).
   * Tries direct navigation to `apiUrl` first (1 round-trip), then falls back to `fetch(apiUrl)`
   * from `originUrl`.
   */
  suspend fun fetchApiJsonDetailed(
    originUrl: String,
    apiUrl: String,
    timeoutMs: Long = 16_000L,
    forceRetry: Boolean = false
  ): WebExtractionResult = mutex.withLock {
    val now = System.currentTimeMillis()
    if (forceRetry) clearCooldowns()
    else if (now < cooldownUntilMs) {
      return@withLock WebExtractionResult(finalUrl = apiUrl, errorReason = "Browser engine cooling down")
    }

    val lastResult = AtomicReference(WebExtractionResult(finalUrl = apiUrl, timedOut = true))
    val completed = withTimeoutOrNull(timeoutMs) {
      withContext(Dispatchers.Main) {
        runApiFetch(originUrl, apiUrl, lastResult)
      }
    }
    completed ?: lastResult.get().copy(
      timedOut = true,
      errorReason = lastResult.get().errorReason ?: "Browser API fetch timed out"
    )
  }

  /** Legacy helper used by chapter-list and chapter-page extractors. */
  suspend fun extractJson(
    url: String,
    jsScript: String,
    minReadyCheckJs: String,
    timeoutMs: Long = 18_000L,
    forceRetry: Boolean = false,
    prepareJs: String? = null,
    countJs: String? = null
  ): String? = mutex.withLock {
    val now = System.currentTimeMillis()
    if (forceRetry) clearCooldowns()
    else if (now < cooldownUntilMs) return@withLock null

    withTimeoutOrNull(timeoutMs) {
      withContext(Dispatchers.Main) {
        runLegacyExtraction(url, jsScript, minReadyCheckJs, prepareJs, countJs)
      }
    }
  }

  /**
   * Diagnostic-preserving chapter-page extraction. Polls with [extractorJs], stops early once pages
   * or a locked banner appear, reserves time before [timeoutMs] for a guaranteed final extraction +
   * optional HTML snapshot fallback, and retains the last diagnostic snapshot via [AtomicReference]
   * even if the outer timeout fires.
   */
  suspend fun extractChapterPagesDetailed(
    url: String,
    extractorJs: String,
    timeoutMs: Long = 20_000L,
    forceRetry: Boolean = false,
    captureHtmlFallback: Boolean = true
  ): WebExtractionResult = mutex.withLock {
    val now = System.currentTimeMillis()
    if (forceRetry) {
      clearCooldowns()
    } else if (now < cooldownUntilMs) {
      return@withLock WebExtractionResult(
        finalUrl = url,
        errorReason = "Browser engine cooling down after renderer crash"
      )
    }

    val lastResult = AtomicReference(
      WebExtractionResult(
        finalUrl = url,
        timedOut = true,
        errorReason = "Timed out loading chapter after ${timeoutMs / 1000}s"
      )
    )
    val completed = withTimeoutOrNull(timeoutMs) {
      withContext(Dispatchers.Main) {
        runChapterPagesExtraction(url, extractorJs, timeoutMs, captureHtmlFallback, lastResult)
      }
    }
    completed ?: lastResult.get().copy(
      timedOut = true,
      errorReason = lastResult.get().errorReason ?: "Timed out loading chapter after ${timeoutMs / 1000}s"
    )
  }

  /** Legacy helper used by MangaDex chapter feed & at-home calls. */
  suspend fun fetchApiTextViaWebView(
    originUrl: String,
    apiUrl: String,
    timeoutMs: Long = 15_000L
  ): String? = fetchApiJsonDetailed(originUrl, apiUrl, timeoutMs, forceRetry = false).payload

  private class NonInteractiveWebViewHost(context: Context) : FrameLayout(context) {
    init {
      isFocusable = false
      isFocusableInTouchMode = false
      isClickable = false
      isLongClickable = false
      importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
      setBackgroundColor(Color.BLACK)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun getOrCreateWebView(): WebView {
    val activity = hostActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    val contentRoot = activity?.findViewById<ViewGroup>(android.R.id.content)
      ?: (activity?.window?.decorView as? ViewGroup)

    val existing = cachedWebView
    if (existing != null && !isWebViewDestroyed(existing)) {
      cachedContextWrapper?.baseContext = activity ?: appContext.applicationContext
      if (contentRoot != null) {
        ensureMountedBehindRoot(existing, contentRoot, cachedContextWrapper ?: appContext.applicationContext)
      }
      return existing
    }
    if (existing != null) {
      cachedWebView = null
    }

    val baseCtx = activity ?: appContext.applicationContext
    val wrapper = MutableContextWrapper(baseCtx)
    cachedContextWrapper = wrapper
    val resolvedUa = KuroHttpClient.resolveBrowserUserAgent(wrapper)
    runCatching { CookieManager.getInstance().setAcceptCookie(true) }

    return WebView(wrapper).apply {
      // Opaque compact surface with software rendering avoids GPU/EGL/SwiftShader compositor SIGSEGV
      setBackgroundColor(Color.BLACK)
      setLayerType(View.LAYER_TYPE_SOFTWARE, null)
      isFocusable = false
      isFocusableInTouchMode = false
      isClickable = false
      importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
      webViewClient = createSafeIdleClient { crashed ->
        recordRendererCrash()
        destroyCachedWebView(crashed)
      }
      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = false
        allowFileAccess = false
        allowContentAccess = false
        loadWithOverviewMode = true
        useWideViewPort = true
        // DOM/JS extractors only read image URLs; skipping image decoding cuts renderer RAM & codec crashes
        loadsImagesAutomatically = false
        blockNetworkImage = true
        offscreenPreRaster = false
        mediaPlaybackRequiresUserGesture = true
        setGeolocationEnabled(false)
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        userAgentString = resolvedUa
      }
      webChromeClient = WebChromeClient()
      runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(this, true) }
      if (contentRoot != null) {
        ensureMountedBehindRoot(this, contentRoot, wrapper)
      } else {
        layout(0, 0, SCRAPER_WIDTH_PX, SCRAPER_HEIGHT_PX)
      }
    }.also { cachedWebView = it }
  }

  private fun ensureMountedBehindRoot(wv: WebView, contentRoot: ViewGroup, hostContext: Context) {
    try {
      var host = cachedHostView
      if (host == null) {
        host = NonInteractiveWebViewHost(hostContext)
        cachedHostView = host
      }
      if (wv.parent !== host) {
        (wv.parent as? ViewGroup)?.removeView(wv)
        host.addView(wv, FrameLayout.LayoutParams(SCRAPER_WIDTH_PX, SCRAPER_HEIGHT_PX))
      }
      host.alpha = 1f
      host.translationX = 0f
      host.translationY = 0f
      host.visibility = View.VISIBLE
      if (host.parent !== contentRoot) {
        (host.parent as? ViewGroup)?.removeView(host)
        // Index 0 places the host strictly behind the opaque ComposeView surface
        contentRoot.addView(host, 0, FrameLayout.LayoutParams(SCRAPER_WIDTH_PX, SCRAPER_HEIGHT_PX))
      } else if (contentRoot.indexOfChild(host) != 0) {
        contentRoot.removeView(host)
        contentRoot.addView(host, 0)
      }
    } catch (_: Throwable) {
    }
  }

  private data class PageLoadOutcome(
    val finished: Boolean,
    val httpStatus: Int?,
    val finalUrl: String?,
    val errorReason: String?,
    val rendererGone: Boolean
  )

  private fun abortActiveEval() {
    val cont = activeEvalCont
    activeEvalCont = null
    if (cont != null && cont.isActive) {
      cont.resume(null)
    }
  }

  private fun handleRendererCrash(view: WebView?, onLocalGone: () -> Unit) {
    onLocalGone()
    recordRendererCrash()
    abortActiveEval()
    destroyCachedWebView(view)
  }

  private fun installPollingClient(wv: WebView, onLocalGone: () -> Unit) {
    if (isWebViewDestroyed(wv)) return
    wv.webViewClient = object : WebViewClient() {
      override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
      ): WebResourceResponse? {
        val reqUrl = request?.url?.toString()
        val isMain = request?.isForMainFrame == true
        return if (shouldBlockHeadlessSubresource(reqUrl, isMain)) {
          AdBlockerEngine.emptyResponse()
        } else {
          super.shouldInterceptRequest(view, request)
        }
      }

      override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?
      ): Boolean {
        handleRendererCrash(view, onLocalGone)
        return true
      }
    }
  }

  private suspend fun loadPage(
    wv: WebView,
    url: String,
    onRendererGone: () -> Unit
  ): PageLoadOutcome = suspendCancellableCoroutine { cont ->
    if (isWebViewDestroyed(wv)) {
      if (cont.isActive) {
        cont.resume(PageLoadOutcome(false, null, url, "Renderer process unavailable", true))
      }
      return@suspendCancellableCoroutine
    }
    var httpStatus: Int? = null
    var lastUrl: String? = url
    wv.webViewClient = object : WebViewClient() {
      override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
      ): WebResourceResponse? {
        val reqUrl = request?.url?.toString()
        val isMain = request?.isForMainFrame == true
        if (shouldBlockHeadlessSubresource(reqUrl, isMain)) {
          return AdBlockerEngine.emptyResponse()
        }
        return super.shouldInterceptRequest(view, request)
      }

      override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?
      ) {
        if (request?.isForMainFrame == true) {
          httpStatus = errorResponse?.statusCode
        }
      }

      override fun onPageFinished(view: WebView?, finishedUrl: String?) {
        if (finishedUrl == "about:blank") return
        if (!finishedUrl.isNullOrBlank()) lastUrl = finishedUrl
        if (cont.isActive) {
          cont.resume(PageLoadOutcome(true, httpStatus, lastUrl, null, false))
        }
      }

      override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
      ) {
        val reqUrl = request?.url?.toString()
        if (reqUrl == "about:blank") return
        if (request?.isForMainFrame == true && cont.isActive) {
          val reason = "WebView error ${error?.errorCode ?: -1}: ${error?.description ?: "load failed"}"
          cont.resume(PageLoadOutcome(false, httpStatus, lastUrl, reason, false))
        }
      }

      override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?
      ): Boolean {
        handleRendererCrash(view, onRendererGone)
        if (cont.isActive) {
          cont.resume(PageLoadOutcome(false, httpStatus, lastUrl, "Renderer process crashed", true))
        }
        return true
      }
    }
    try {
      wv.loadUrl(url, mapOf("Accept-Language" to "en-US,en;q=0.9"))
    } catch (t: Throwable) {
      if (cont.isActive) {
        cont.resume(PageLoadOutcome(false, httpStatus, lastUrl, t.message ?: "loadUrl failed", false))
      }
    }
  }

  private fun recordRendererCrash() {
    consecutiveRendererCrashes++
    val backoffMs = if (consecutiveRendererCrashes == 1) 20_000L else 60_000L
    cooldownUntilMs = maxOf(cooldownUntilMs, System.currentTimeMillis() + backoffMs)
  }

  private fun safeUrl(wv: WebView, fallback: String?): String? =
    if (isWebViewDestroyed(wv)) fallback else runCatching { wv.url }.getOrNull() ?: fallback

  private fun safeTitle(wv: WebView): String? =
    if (isWebViewDestroyed(wv)) null else runCatching { wv.title }.getOrNull()

  private suspend fun runCatalogExtraction(
    url: String,
    extractorJs: String,
    minItems: Int,
    searchInputQuery: String?,
    matchQuery: String?,
    lastResult: AtomicReference<WebExtractionResult>
  ): WebExtractionResult {
    var wv: WebView? = null
    var rendererGone = false
    return try {
      wv = getOrCreateWebView()
      setRendererImportant(wv, important = true)
      wv.onResume()

      val load = loadPage(wv, url) { rendererGone = true }
      if (load.rendererGone || rendererGone) {
        return WebExtractionResult(
          finalUrl = load.finalUrl,
          httpStatus = load.httpStatus,
          rendererCrashed = true,
          errorReason = "Renderer process crashed"
        ).also { lastResult.set(it) }
      }
      if (!load.finished) {
        return WebExtractionResult(
          finalUrl = load.finalUrl,
          httpStatus = load.httpStatus,
          errorReason = load.errorReason ?: "Failed to load page"
        ).also { lastResult.set(it) }
      }
      consecutiveRendererCrashes = 0

      // Install crash watcher for the polling phase so a mid-poll crash never terminates the app
      installPollingClient(wv) { rendererGone = true }

      // If caller requested interactive search-form submission (e.g. MangaMelon fallback), submit it now
      if (!searchInputQuery.isNullOrBlank()) {
        delay(500L)
        var status = evaluateJsString(wv, SourceExtractionScripts.buildSearchFormSubmitJs(searchInputQuery))
        if (status == "toggled") {
          delay(450L)
          status = evaluateJsString(wv, SourceExtractionScripts.buildSearchFormSubmitJs(searchInputQuery))
        }
        if (status == "submitted") {
          delay(1_200L)
        }
      }

      var sawChallenge = false
      var cfWaitTicks = 0
      var bestPayload: String? = null
      var bestCount = 0
      var bestMatchCount = 0
      val targetMin = minItems.coerceAtLeast(1)
      val activeMatchQuery = matchQuery?.trim()?.takeIf { it.isNotBlank() }

      fun countMatches(items: List<JSONObject>): Int {
        if (activeMatchQuery == null) return items.size
        return items.count { obj ->
          SourceParsers.matchesRawItemQuery(
            title = obj.optString("title", ""),
            url = obj.optString("url", ""),
            query = activeMatchQuery
          )
        }
      }

      for (attempt in 0 until 28) {
        if (rendererGone) break
        val isCf = evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) == "true"
        if (isCf) {
          sawChallenge = true
          cfWaitTicks++
          lastResult.set(
            WebExtractionResult(
              finalUrl = safeUrl(wv, load.finalUrl),
              pageTitle = safeTitle(wv),
              httpStatus = load.httpStatus,
              challengeDetected = true,
              errorReason = "Waiting for Cloudflare/security check"
            )
          )
          // Stop waiting early for interactive checks so the verify popup can open promptly
          if (cfWaitTicks >= 16) break
          delay(450L)
          continue
        }
        sawChallenge = false

        val extracted = evaluateJsString(wv, extractorJs)
        val parsedItems = SourceExtractionScripts.parseExtractedJsonArray(extracted)
        val count = parsedItems.size
        val matchCount = countMatches(parsedItems)
        if (matchCount > bestMatchCount || (matchCount == bestMatchCount && count > bestCount)) {
          bestMatchCount = matchCount
          bestCount = count
          bestPayload = extracted
        }

        val ready = if (activeMatchQuery != null) {
          bestMatchCount >= targetMin || (bestMatchCount >= 1 && attempt >= 4) ||
            (bestCount >= 1 && attempt >= (if (!searchInputQuery.isNullOrBlank()) 12 else 9))
        } else {
          bestCount >= targetMin || (bestCount >= 1 && attempt >= 5)
        }

        if (ready) {
          // One quick settle scroll to hydrate a few more lazy-loaded cards
          evaluateJsString(wv, "(function(){ window.scrollTo(0, 700); return 'ok'; })();")
          delay(250L)
          evaluateJsString(wv, "(function(){ window.scrollTo(0, 1500); return 'ok'; })();")
          delay(200L)
          val refreshed = evaluateJsString(wv, extractorJs)
          val refreshedItems = SourceExtractionScripts.parseExtractedJsonArray(refreshed)
          val refreshedCount = refreshedItems.size
          val refreshedMatches = countMatches(refreshedItems)
          if (refreshedMatches > bestMatchCount || (refreshedMatches == bestMatchCount && refreshedCount >= bestCount)) {
            bestMatchCount = refreshedMatches
            bestCount = refreshedCount
            bestPayload = refreshed
          }
          break
        }

        if (attempt == 3 || attempt == 7 || attempt == 12 || attempt == 18) {
          evaluateJsString(wv, "(function(){ window.scrollTo(0, ${(attempt + 1) * 180}); return 'ok'; })();")
        }
        delay(420L)
      }

      if (rendererGone) {
        return WebExtractionResult(
          finalUrl = load.finalUrl,
          httpStatus = load.httpStatus,
          rendererCrashed = true,
          errorReason = "Renderer process crashed during extraction"
        ).also { lastResult.set(it) }
      }

      KuroHttpClient.flushCookies()
      val diag = captureDiagnostics(wv, load.finalUrl)
      val stillCf = sawChallenge ||
        evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) == "true"

      WebExtractionResult(
        payload = if (bestCount > 0) bestPayload else null,
        httpStatus = load.httpStatus,
        finalUrl = diag.optString("url").ifBlank { load.finalUrl },
        pageTitle = diag.optString("title").ifBlank { safeTitle(wv) },
        challengeDetected = stillCf && bestCount == 0,
        linkCount = diag.optInt("links", 0),
        imageCount = diag.optInt("imgs", 0),
        textLength = diag.optInt("textLen", 0),
        sampleLinks = diag.optString("sample", ""),
        errorReason = when {
          bestCount > 0 -> null
          stillCf -> "Cloudflare or security verification required"
          load.httpStatus != null && load.httpStatus >= 400 -> "HTTP ${load.httpStatus}"
          else -> "0 titles matched (${diag.optInt("links")} links, ${diag.optInt("imgs")} imgs)"
        }
      ).also { lastResult.set(it) }
    } catch (t: Throwable) {
      WebExtractionResult(
        finalUrl = url,
        errorReason = t.message ?: t.javaClass.simpleName
      ).also { lastResult.set(it) }
    } finally {
      resetWebViewQuietly(wv, rendererGone)
    }
  }

  private suspend fun runApiFetch(
    originUrl: String,
    apiUrl: String,
    lastResult: AtomicReference<WebExtractionResult>
  ): WebExtractionResult {
    var wv: WebView? = null
    var rendererGone = false
    return try {
      wv = getOrCreateWebView()
      setRendererImportant(wv, important = true)
      wv.onResume()

      // Step 1: Direct Chromium navigation to apiUrl (fast single round-trip)
      val direct = loadPage(wv, apiUrl) { rendererGone = true }
      if (direct.rendererGone || rendererGone) {
        return WebExtractionResult(finalUrl = apiUrl, rendererCrashed = true, errorReason = "Renderer crashed")
          .also { lastResult.set(it) }
      }
      if (direct.finished) {
        installPollingClient(wv) { rendererGone = true }
        for (i in 0 until 10) {
          if (rendererGone) break
          val isCf = evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) == "true"
          if (isCf) {
            delay(450L)
            continue
          }
          val raw = evaluateJsString(
            wv,
            "(function(){ return (document.body && document.body.innerText) || (document.documentElement && document.documentElement.textContent) || ''; })();"
          )?.trim()
          if (!raw.isNullOrBlank() && raw.startsWith("{")) {
            KuroHttpClient.flushCookies()
            return WebExtractionResult(
              payload = raw,
              httpStatus = direct.httpStatus ?: 200,
              finalUrl = safeUrl(wv, apiUrl),
              pageTitle = safeTitle(wv)
            ).also { lastResult.set(it) }
          }
          delay(250L)
        }
      }
      if (rendererGone) {
        return WebExtractionResult(finalUrl = apiUrl, rendererCrashed = true, errorReason = "Renderer crashed")
          .also { lastResult.set(it) }
      }

      // Step 2: Load originUrl and call fetch(apiUrl)
      val originLoad = loadPage(wv, originUrl) { rendererGone = true }
      if (originLoad.rendererGone || rendererGone) {
        return WebExtractionResult(finalUrl = originUrl, rendererCrashed = true, errorReason = "Renderer crashed")
          .also { lastResult.set(it) }
      }
      if (!originLoad.finished) {
        return WebExtractionResult(
          finalUrl = originLoad.finalUrl,
          httpStatus = originLoad.httpStatus,
          errorReason = originLoad.errorReason ?: direct.errorReason ?: "Failed to load origin"
        ).also { lastResult.set(it) }
      }
      installPollingClient(wv) { rendererGone = true }

      var cfTicks = 0
      while (cfTicks < 12 && !rendererGone) {
        if (evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) != "true") break
        delay(450L)
        cfTicks++
      }
      if (rendererGone) {
        return WebExtractionResult(finalUrl = originUrl, rendererCrashed = true, errorReason = "Renderer crashed")
          .also { lastResult.set(it) }
      }
      if (evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) == "true") {
        return WebExtractionResult(
          finalUrl = safeUrl(wv, originUrl),
          pageTitle = safeTitle(wv),
          httpStatus = originLoad.httpStatus,
          challengeDetected = true,
          errorReason = "Cloudflare verification required"
        ).also { lastResult.set(it) }
      }

      val quoted = JSONObject.quote(apiUrl)
      evaluateJsString(
        wv,
        """
        (function() {
          window.__kuroFetch = { done: false, status: 0, body: '', err: '' };
          fetch($quoted, { headers: { 'Accept': 'application/json' } })
            .then(function(r) {
              return r.text().then(function(t) {
                window.__kuroFetch = { done: true, status: r.status, body: t, err: '' };
              });
            })
            .catch(function(e) {
              window.__kuroFetch = { done: true, status: 0, body: '', err: String(e) };
            });
          return 'ok';
        })();
        """.trimIndent()
      )

      var fetchJson: String? = null
      for (i in 0 until 20) {
        if (rendererGone) break
        val done = evaluateJsString(wv, "(function(){ return window.__kuroFetch && window.__kuroFetch.done ? 'true' : 'false'; })();")
        if (done == "true") {
          fetchJson = evaluateJsString(wv, "(function(){ return JSON.stringify(window.__kuroFetch); })();")
          break
        }
        delay(300L)
      }

      if (!fetchJson.isNullOrBlank()) {
        val obj = runCatching { JSONObject(fetchJson) }.getOrNull()
        val status = obj?.optInt("status", 0) ?: 0
        val body = obj?.optString("body", "").orEmpty().trim()
        val err = obj?.optString("err", "").orEmpty().trim()
        if (body.startsWith("{")) {
          KuroHttpClient.flushCookies()
          return WebExtractionResult(
            payload = body,
            httpStatus = status.takeIf { it > 0 },
            finalUrl = apiUrl,
            pageTitle = safeTitle(wv)
          ).also { lastResult.set(it) }
        }
        return WebExtractionResult(
          finalUrl = apiUrl,
          httpStatus = status.takeIf { it > 0 } ?: direct.httpStatus,
          pageTitle = safeTitle(wv),
          errorReason = err.ifBlank { "fetch returned HTTP $status" }
        ).also { lastResult.set(it) }
      }

      WebExtractionResult(
        finalUrl = apiUrl,
        httpStatus = direct.httpStatus,
        pageTitle = safeTitle(wv),
        rendererCrashed = rendererGone,
        errorReason = if (rendererGone) "Renderer crashed" else (direct.errorReason ?: "Browser fetch returned no response")
      ).also { lastResult.set(it) }
    } catch (t: Throwable) {
      WebExtractionResult(finalUrl = apiUrl, errorReason = t.message).also { lastResult.set(it) }
    } finally {
      resetWebViewQuietly(wv, rendererGone)
    }
  }

  private suspend fun runChapterPagesExtraction(
    url: String,
    extractorJs: String,
    timeoutMs: Long,
    captureHtmlFallback: Boolean,
    lastResult: AtomicReference<WebExtractionResult>
  ): WebExtractionResult {
    var wv: WebView? = null
    var rendererGone = false
    val startedAt = System.currentTimeMillis()
    // Reserve ~3.5s before outer timeout for final extraction, diagnostics, and HTML snapshot
    val pollDeadline = startedAt + (timeoutMs - 3_500L).coerceAtLeast(4_000L)
    return try {
      wv = getOrCreateWebView()
      setRendererImportant(wv, important = true)
      wv.onResume()

      val load = loadPage(wv, url) { rendererGone = true }
      if (load.rendererGone || rendererGone) {
        return WebExtractionResult(
          finalUrl = load.finalUrl,
          httpStatus = load.httpStatus,
          rendererCrashed = true,
          errorReason = "Renderer process crashed"
        ).also { lastResult.set(it) }
      }
      if (!load.finished) {
        return WebExtractionResult(
          finalUrl = load.finalUrl,
          httpStatus = load.httpStatus,
          errorReason = load.errorReason ?: "Failed to load chapter page"
        ).also { lastResult.set(it) }
      }
      consecutiveRendererCrashes = 0
      installPollingClient(wv) { rendererGone = true }

      var sawChallenge = false
      var cfTicks = 0
      var nonCfTicks = 0
      var bestPayload: String? = null
      var bestCount = 0
      var bestImgCount = 0
      var sawLocked = false
      var attempt = 0

      fun inspectPayload(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        val pagesArr = obj.optJSONArray("pages")
        val count = pagesArr?.length() ?: 0
        val imgs = obj.optInt("imgCount", 0)
        if (imgs > bestImgCount) bestImgCount = imgs
        if (obj.optBoolean("locked", false)) sawLocked = true
        if (count > bestCount || (bestPayload == null && obj.has("pages"))) {
          bestCount = count
          bestPayload = raw
        }
        return count
      }

      while (System.currentTimeMillis() < pollDeadline && !rendererGone) {
        val isCf = evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) == "true"
        if (isCf) {
          sawChallenge = true
          cfTicks++
          lastResult.set(
            WebExtractionResult(
              finalUrl = safeUrl(wv, load.finalUrl),
              pageTitle = safeTitle(wv),
              httpStatus = load.httpStatus,
              challengeDetected = true,
              errorReason = "Cloudflare or security verification required"
            )
          )
          if (cfTicks >= 14) break
          delay(450L)
          attempt++
          continue
        }
        sawChallenge = false
        nonCfTicks++

        val extracted = evaluateJsString(wv, extractorJs)
        inspectPayload(extracted)
        lastResult.set(
          WebExtractionResult(
            payload = bestPayload,
            httpStatus = load.httpStatus,
            finalUrl = safeUrl(wv, load.finalUrl),
            pageTitle = safeTitle(wv),
            imageCount = bestImgCount,
            errorReason = if (bestCount > 0) null else "Waiting for chapter images ($bestImgCount imgs seen)"
          )
        )

        if (bestCount >= 2 || (bestCount == 1 && nonCfTicks >= 5) || (sawLocked && nonCfTicks >= 2)) {
          break
        }
        if (attempt == 2 || attempt == 6 || attempt == 11) {
          evaluateJsString(wv, "(function(){ window.scrollTo(0, ${(attempt + 1) * 450}); return 'ok'; })();")
        }
        delay(400L)
        attempt++
      }

      if (rendererGone) {
        return WebExtractionResult(
          finalUrl = load.finalUrl,
          httpStatus = load.httpStatus,
          rendererCrashed = true,
          errorReason = "Renderer process crashed during chapter extraction"
        ).also { lastResult.set(it) }
      }

      // Guaranteed final extraction pass after light scroll if nothing captured yet
      if (bestCount == 0) {
        for (y in listOf(400, 1200, 2200)) {
          if (rendererGone) break
          evaluateJsString(wv, "(function(){ window.scrollTo(0, $y); return 'ok'; })();", timeoutMs = 1_000L)
          delay(100L)
        }
        if (!rendererGone) {
          inspectPayload(evaluateJsString(wv, extractorJs, timeoutMs = 2_500L))
        }
      }

      KuroHttpClient.flushCookies()
      val diag = captureDiagnostics(wv, load.finalUrl)
      val stillCf = sawChallenge ||
        evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS, timeoutMs = 1_500L) == "true"
      val htmlSnapshot = if (bestCount == 0 && !stillCf && captureHtmlFallback && !rendererGone) {
        evaluateJsString(wv, SourceExtractionScripts.PAGE_HTML_SNAPSHOT_JS, timeoutMs = 2_500L)
          ?.takeIf { it.isNotBlank() }
      } else {
        null
      }
      val resolvedImgs = maxOf(bestImgCount, diag.optInt("imgs", 0))

      WebExtractionResult(
        payload = bestPayload,
        httpStatus = load.httpStatus,
        finalUrl = diag.optString("url").ifBlank { safeUrl(wv, load.finalUrl) },
        pageTitle = diag.optString("title").ifBlank { safeTitle(wv) },
        challengeDetected = stillCf && bestCount == 0,
        linkCount = diag.optInt("links", 0),
        imageCount = resolvedImgs,
        textLength = diag.optInt("textLen", 0),
        sampleLinks = diag.optString("sample", ""),
        htmlSnapshot = htmlSnapshot,
        errorReason = when {
          bestCount > 0 -> null
          stillCf -> "Cloudflare or security verification required"
          sawLocked -> "Chapter appears locked or early access"
          load.httpStatus != null && load.httpStatus >= 400 -> "HTTP ${load.httpStatus}"
          else -> "0 chapter pages matched ($resolvedImgs imgs on page)"
        }
      ).also { lastResult.set(it) }
    } catch (t: Throwable) {
      WebExtractionResult(
        finalUrl = url,
        errorReason = t.message ?: t.javaClass.simpleName
      ).also { lastResult.set(it) }
    } finally {
      resetWebViewQuietly(wv, rendererGone)
    }
  }

  private suspend fun runLegacyExtraction(
    url: String,
    jsScript: String,
    minReadyCheckJs: String,
    prepareJs: String? = null,
    countJs: String? = null
  ): String? {
    var wv: WebView? = null
    var rendererGone = false
    return try {
      wv = getOrCreateWebView()
      setRendererImportant(wv, important = true)
      wv.onResume()
      val load = loadPage(wv, url) { rendererGone = true }
      if (!load.finished || load.rendererGone || rendererGone) return null
      consecutiveRendererCrashes = 0
      installPollingClient(wv) { rendererGone = true }

      var attempts = 0
      var nonCfTicks = 0
      var lastCount = -1
      var stableTicks = 0
      while (attempts < 28 && !rendererGone) {
        if (evaluateJsString(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS) == "true") {
          delay(450L)
          attempts++
          continue
        }
        nonCfTicks++
        if (prepareJs != null && (nonCfTicks == 1 || nonCfTicks == 5 || nonCfTicks == 10)) {
          evaluateJsString(wv, prepareJs)
        }
        if (countJs != null) {
          val curCount = evaluateJsString(wv, countJs)?.trim()?.toIntOrNull() ?: 0
          if (curCount == lastCount && curCount >= 4) {
            stableTicks++
            if (stableTicks >= 2 && nonCfTicks >= 3) break
          } else if (curCount == lastCount && curCount in 1..3) {
            stableTicks++
            if (stableTicks >= 8 && nonCfTicks >= 12) break
          } else {
            stableTicks = 0
            lastCount = curCount
          }
          if (curCount == 1 && nonCfTicks >= 18) break
        } else if (evaluateJsString(wv, minReadyCheckJs) == "true") {
          break
        }
        if (attempts == 4 || attempts == 10 || attempts == 18) {
          evaluateJsString(wv, "(function(){ window.scrollTo(0, ${attempts * 200}); return 'ok'; })();")
        }
        delay(400L)
        attempts++
      }
      if (rendererGone) return null
      for (y in listOf(500, 1400, 2400)) {
        evaluateJsString(wv, "(function(){ window.scrollTo(0, $y); return 'ok'; })();")
        delay(120L)
      }
      if (prepareJs != null) {
        evaluateJsString(wv, prepareJs)
        delay(350L)
      }
      KuroHttpClient.flushCookies()
      evaluateJsString(wv, jsScript)
    } catch (_: Throwable) {
      null
    } finally {
      resetWebViewQuietly(wv, rendererGone)
    }
  }

  private suspend fun captureDiagnostics(wv: WebView, fallbackUrl: String?): JSONObject {
    val raw = evaluateJsString(wv, SourceExtractionScripts.PAGE_DIAGNOSTIC_JS)
    return runCatching { if (!raw.isNullOrBlank()) JSONObject(raw) else JSONObject() }
      .getOrDefault(JSONObject().put("url", fallbackUrl ?: ""))
  }

  private fun setRendererImportant(wv: WebView, important: Boolean) {
    if (isWebViewDestroyed(wv)) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching {
        wv.setRendererPriorityPolicy(
          if (important) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_WAIVED,
          !important
        )
      }
    }
  }

  private suspend fun resetWebViewQuietly(wv: WebView?, rendererGone: Boolean) {
    withContext(NonCancellable + Dispatchers.Main) {
      abortActiveEval()
      try {
        cachedHostView?.visibility = View.INVISIBLE
        if (rendererGone || wv == null || isWebViewDestroyed(wv)) return@withContext
        setRendererImportant(wv, important = false)
        // Always keep a crash-safe WebViewClient installed so an idle renderer death never kills the app
        wv.webViewClient = createSafeIdleClient { crashed ->
          recordRendererCrash()
          destroyCachedWebView(crashed)
        }
        wv.stopLoading()
        wv.loadUrl("about:blank")
        wv.onPause()
      } catch (_: Throwable) {
      }
    }
  }

  private suspend fun evaluateJsString(
    wv: WebView,
    script: String,
    timeoutMs: Long = 4_000L
  ): String? {
    if (isWebViewDestroyed(wv)) return null
    return withTimeoutOrNull(timeoutMs) {
      suspendCancellableCoroutine { cont ->
        if (isWebViewDestroyed(wv)) {
          if (cont.isActive) cont.resume(null)
          return@suspendCancellableCoroutine
        }
        activeEvalCont = cont
        cont.invokeOnCancellation {
          if (activeEvalCont === cont) activeEvalCont = null
        }
        try {
          wv.evaluateJavascript(script) { raw ->
            if (activeEvalCont === cont) activeEvalCont = null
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
          if (activeEvalCont === cont) activeEvalCont = null
          if (cont.isActive) cont.resume(null)
        }
      }
    }
  }

  companion object {
    private const val SCRAPER_WIDTH_PX = 390
    private const val SCRAPER_HEIGHT_PX = 760

    private val blockedSubresourceExtRegex = Regex(
      """\.(?:png|jpe?g|webp|avif|gif|ico|bmp|svg|mp4|webm|m3u8|mpd|ts|m4s|mp3|ogg|wav|m4a|flac|woff2?|ttf|otf|eot)(?:$|[?#])""",
      RegexOption.IGNORE_CASE
    )

    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var activeScraperRef: WeakReference<HeadlessWebScraper>? = null

    @Volatile
    private var cachedWebView: WebView? = null

    @Volatile
    private var cachedContextWrapper: MutableContextWrapper? = null

    @Volatile
    private var cachedHostView: FrameLayout? = null

    private val destroyedWebViews: MutableSet<WebView> =
      Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    internal fun shouldBlockHeadlessSubresource(url: String?, isMainFrame: Boolean): Boolean {
      if (isMainFrame || url.isNullOrBlank()) return false
      val lower = url.lowercase()
      if (lower.startsWith("about:") || lower.startsWith("data:") || lower.startsWith("blob:")) return false
      // Always allow Cloudflare challenge resources untouched
      if (lower.contains("challenges.cloudflare.com") || lower.contains("/cdn-cgi/")) return false
      if (AdBlockerEngine.isBlockedUrl(url)) return true
      return blockedSubresourceExtRegex.containsMatchIn(lower)
    }

    internal fun isWebViewDestroyed(view: WebView?): Boolean =
      view == null || destroyedWebViews.contains(view)

    /**
     * WebViewClient that safely absorbs renderer crashes during idle or teardown states so
     * Android WebView never terminates the host application process.
     */
    internal fun createSafeIdleClient(onGone: (WebView?) -> Unit = { safeDestroyWebView(it) }): WebViewClient =
      object : WebViewClient() {
        override fun onRenderProcessGone(
          view: WebView?,
          detail: RenderProcessGoneDetail?
        ): Boolean {
          onGone(view)
          return true
        }
      }

    /**
     * Removes [view] from its parent before calling [WebView.destroy], guarded against double-destroy
     * and keeping a crash-safe [WebViewClient] attached during teardown.
     */
    internal fun safeDestroyWebView(view: WebView?) {
      if (view == null || !destroyedWebViews.add(view)) return
      runCatching { view.stopLoading() }
      runCatching { view.webChromeClient = null }
      runCatching { view.webViewClient = createSafeIdleClient {} }
      runCatching { (view.parent as? ViewGroup)?.removeView(view) }
      runCatching { view.onPause() }
      runCatching { view.destroy() }
    }

    fun attachHostActivity(activity: Activity) {
      KuroHttpClient.resolveBrowserUserAgent(activity)
      hostActivityRef = WeakReference(activity)
      cachedContextWrapper?.baseContext = activity
    }

    fun onHostStopped(activity: Activity) {
      if (hostActivityRef?.get() !== activity) return
      runCatching {
        cachedHostView?.visibility = View.INVISIBLE
        val wv = cachedWebView
        if (wv != null && !isWebViewDestroyed(wv)) {
          wv.onPause()
        }
      }
    }

    fun detachHostActivity(activity: Activity) {
      if (hostActivityRef?.get() === activity) {
        hostActivityRef = null
      }
      try {
        val host = cachedHostView
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content)
        val decorRoot = activity.window?.decorView as? ViewGroup
        if (host != null && (host.parent === contentRoot || host.parent === decorRoot)) {
          (host.parent as? ViewGroup)?.removeView(host)
        }
        val wv = cachedWebView
        if (wv != null && !isWebViewDestroyed(wv)) {
          wv.onPause()
        }
        cachedContextWrapper?.baseContext = activity.applicationContext
      } catch (_: Throwable) {
      }
    }

    private fun destroyCachedWebView(view: WebView?) {
      if (view == null || cachedWebView === view) {
        cachedWebView = null
      }
      runCatching { cachedHostView?.visibility = View.INVISIBLE }
      safeDestroyWebView(view)
    }

    fun clearAllCooldowns() {
      activeScraperRef?.get()?.clearCooldowns()
    }

    // Delegated constants preserving existing caller compatibility
    const val ASURA_CATALOG_EXTRACT_JS = SourceExtractionScripts.ASURA_CATALOG_EXTRACT_JS
    const val ASURA_CHAPTERS_READY_JS = SourceExtractionScripts.ASURA_CHAPTERS_READY_JS
    const val ASURA_CHAPTERS_EXTRACT_JS = SourceExtractionScripts.ASURA_CHAPTERS_EXTRACT_JS
    const val MELON_CATALOG_EXTRACT_JS = SourceExtractionScripts.MELON_CATALOG_EXTRACT_JS
    const val MELON_CHAPTERS_READY_JS = SourceExtractionScripts.MELON_CHAPTERS_READY_JS
    const val MELON_CHAPTERS_EXTRACT_JS = SourceExtractionScripts.MELON_CHAPTERS_EXTRACT_JS
    const val MANGADEX_CATALOG_EXTRACT_JS = SourceExtractionScripts.MANGADEX_CATALOG_EXTRACT_JS
    const val CHAPTER_PAGES_READY_JS = SourceExtractionScripts.CHAPTER_PAGES_READY_JS

    fun parseExtractedJsonArray(json: String?) = SourceExtractionScripts.parseExtractedJsonArray(json)
  }
}
