package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.browser.AdBlockerEngine
import com.example.data.model.OnlineSource
import com.example.data.remote.AsuraChapterParser
import com.example.data.remote.ChapterVerifyRequest
import com.example.data.remote.HeadlessWebScraper
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.SourceExtractionScripts
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceDark
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import com.example.ui.theme.TextPrimaryDark
import com.example.ui.theme.TextSecondaryDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * Interactive, crash-safe WebView dialog for solving verification challenges and capturing
 * chapter pages directly into KuroManga's native reader. Uses strict cover-filtering on Asura.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChapterVerifyDialog(
  request: ChapterVerifyRequest,
  onCaptured: (ChapterVerifyRequest, List<String>, String?) -> Unit,
  onRetry: () -> Unit,
  onDismiss: () -> Unit
) {
  var webViewRef by remember(request.chapterId, request.url) { mutableStateOf<WebView?>(null) }
  var isDestroyed by remember(request.chapterId, request.url) { mutableStateOf(false) }
  var isLoading by remember(request.chapterId, request.url) { mutableStateOf(true) }
  var loadProgress by remember(request.chapterId, request.url) { mutableIntStateOf(0) }
  var currentUrl by remember(request.chapterId, request.url) { mutableStateOf(request.url) }
  var statusText by remember(request.chapterId, request.url) {
    mutableStateOf("Complete any check if shown — pages capture automatically.")
  }
  var isCapturing by remember(request.chapterId, request.url) { mutableStateOf(false) }
  var rendererCrashed by remember(request.chapterId, request.url) { mutableStateOf(false) }
  var webViewGeneration by remember(request.chapterId, request.url) { mutableIntStateOf(0) }
  var hasDelivered by remember(request.chapterId, request.url) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()

  suspend fun runExtractionPass(includeHtmlFallback: Boolean): Pair<List<String>, String> {
    val wv = webViewRef ?: return emptyList<String>() to currentUrl
    if (isDestroyed || HeadlessWebScraper.isWebViewDestroyed(wv)) return emptyList<String>() to currentUrl
    val activeUrl = withContext(Dispatchers.Main.immediate) {
      if (HeadlessWebScraper.isWebViewDestroyed(wv)) currentUrl else runCatching { wv.url }.getOrNull() ?: currentUrl
    }
    val isAsura = request.source == OnlineSource.ASURA || AsuraChapterParser.isAsuraUrl(activeUrl)
    if (isAsura && !AsuraChapterParser.isChapterPageUrl(activeUrl)) {
      return emptyList<String>() to activeUrl
    }
    val isCf = evalChapterJs(wv, SourceExtractionScripts.CLOUDFLARE_CHALLENGE_CHECK_JS)
      ?.let { unquoteChapterJs(it) } == "true"
    if (isCf) {
      statusText = "Waiting for verification check to finish..."
      return emptyList<String>() to activeUrl
    }

    val script = if (isAsura) {
      SourceExtractionScripts.ASURA_CHAPTER_PAGES_EXTRACT_JS
    } else {
      AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS
    }
    val raw = evalChapterJs(wv, script)?.let { unquoteChapterJs(it) }.orEmpty()
    val (domPages, locked, landedUrl) = withContext(Dispatchers.Default) {
      parseExtractedChapterPayload(raw, activeUrl)
    }
    if (isAsura && !AsuraChapterParser.isChapterPageUrl(landedUrl)) {
      return emptyList<String>() to landedUrl
    }
    val filteredDom = if (isAsura) {
      withContext(Dispatchers.Default) {
        AsuraChapterParser.filterExtractedPages(domPages, request.knownCoverUrls)
      }
    } else {
      domPages.distinct()
    }
    if (filteredDom.isNotEmpty()) {
      return filteredDom to landedUrl
    }
    if (locked) {
      statusText = "This chapter appears locked or early access on ${request.source.displayName}."
    }

    if (includeHtmlFallback && isAsura && !isDestroyed && !HeadlessWebScraper.isWebViewDestroyed(wv)) {
      val html = evalChapterJs(wv, SourceExtractionScripts.PAGE_HTML_SNAPSHOT_JS, timeoutMs = 3_000L)
        ?.let { unquoteChapterJs(it) }.orEmpty()
      if (html.isNotBlank()) {
        val parsedHtml = withContext(Dispatchers.Default) {
          AsuraChapterParser.parseChapterPagesFromHtml(
            html = html,
            knownCoverUrls = request.knownCoverUrls,
            expectedChapterNumber = request.chapterNumber
          )
        }
        if (parsedHtml.isNotEmpty()) {
          return parsedHtml to landedUrl
        }
      }
    }
    return emptyList<String>() to landedUrl
  }

  // Auto-poll every 900ms while open to hand off pages smoothly once the chapter loads
  LaunchedEffect(request.chapterId, request.url, webViewGeneration) {
    var poll = 0
    while (!hasDelivered && !rendererCrashed && poll < 90) {
      delay(900L)
      poll++
      if (isDestroyed || webViewRef == null || isCapturing) continue
      val (pages, landedUrl) = runExtractionPass(includeHtmlFallback = poll >= 3 && poll % 2 == 1)
      if (pages.isNotEmpty() && !hasDelivered) {
        hasDelivered = true
        statusText = "Captured ${pages.size} pages — opening reader..."
        KuroHttpClient.flushCookies()
        HeadlessWebScraper.clearAllCooldowns()
        onCaptured(request, pages, landedUrl)
        return@LaunchedEffect
      }
    }
  }

  DisposableEffect(request.chapterId, request.url) {
    onDispose {
      isDestroyed = true
      KuroHttpClient.flushCookies()
      HeadlessWebScraper.safeDestroyWebView(webViewRef)
      webViewRef = null
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnClickOutside = false
    )
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.78f))
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(horizontal = 10.dp, vertical = 14.dp)
        .testTag("chapter_verify_dialog"),
      contentAlignment = Alignment.Center
    ) {
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .fillMaxHeight(0.92f),
        shape = RoundedCornerShape(20.dp),
        color = CookieSurfaceDark,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          // Header
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(CookieSurfaceVariantDark)
              .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.VerifiedUser,
              contentDescription = null,
              tint = ElectricCyan,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Verify & Capture Chapter",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimaryDark,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = "${request.source.displayName} • ${request.chapterTitle}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondaryDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            IconButton(
              onClick = {
                KuroHttpClient.flushCookies()
                onDismiss()
              },
              modifier = Modifier.testTag("chapter_verify_close_button")
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close chapter capture",
                tint = TextPrimaryDark
              )
            }
          }

          // Status strip
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(CookieSurfaceDark)
              .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (isLoading || isCapturing) {
              CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.6.dp,
                color = CookieGold
              )
              Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
              text = statusText,
              style = MaterialTheme.typography.labelSmall,
              color = if (hasDelivered) EmeraldGreen else TextSecondaryDark,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )
          }

          if (isLoading && loadProgress in 1..99) {
            LinearProgressIndicator(
              progress = { loadProgress / 100f },
              modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
              color = CookieGold,
              trackColor = Color.Transparent
            )
          } else {
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
          }

          // WebView body
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .background(Color.Black)
          ) {
            if (rendererCrashed) {
              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
              ) {
                Text(
                  text = "Browser view restarted to stay responsive.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = CoralRose,
                  fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = "Tap Reload below to reopen the chapter page.",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextMutedDark
                )
              }
            } else {
              key(webViewGeneration) {
                AndroidView(
                  modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(0.dp)),
                  factory = { ctx ->
                    val resolvedUa = KuroHttpClient.resolveBrowserUserAgent(ctx)
                    runCatching { CookieManager.getInstance().setAcceptCookie(true) }
                    WebView(ctx).apply {
                      setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                      settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        builtInZoomControls = true
                        displayZoomControls = false
                        setSupportMultipleWindows(false)
                        javaScriptCanOpenWindowsAutomatically = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        userAgentString = resolvedUa
                      }
                      runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(this, true) }
                      webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                          loadProgress = newProgress
                        }
                      }
                      webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                          view: WebView?,
                          req: WebResourceRequest?
                        ): WebResourceResponse? {
                          val u = req?.url?.toString()
                          val isMain = req?.isForMainFrame == true
                          if (!isMain && u != null && AdBlockerEngine.isBlockedUrl(u)) {
                            return AdBlockerEngine.emptyResponse()
                          }
                          return super.shouldInterceptRequest(view, req)
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                          isLoading = true
                          if (!url.isNullOrBlank()) currentUrl = url
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                          isLoading = false
                          if (!url.isNullOrBlank()) currentUrl = url
                          KuroHttpClient.flushCookies()
                        }

                        override fun onRenderProcessGone(
                          view: WebView?,
                          detail: RenderProcessGoneDetail?
                        ): Boolean {
                          isDestroyed = true
                          HeadlessWebScraper.safeDestroyWebView(view)
                          webViewRef = null
                          isLoading = false
                          rendererCrashed = true
                          return true
                        }
                      }
                      webViewRef = this
                      loadUrl(request.url, mapOf("Accept-Language" to "en-US,en;q=0.9"))
                    }
                  },
                  update = { view ->
                    if (!isDestroyed && !HeadlessWebScraper.isWebViewDestroyed(view)) {
                      webViewRef = view
                    }
                  }
                )
              }
            }
          }

          HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

          // Bottom Action Bar
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(CookieSurfaceVariantDark)
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            OutlinedButton(
              onClick = {
                if (rendererCrashed || webViewRef == null) {
                  isDestroyed = false
                  rendererCrashed = false
                  isLoading = true
                  webViewGeneration++
                } else {
                  isLoading = true
                  webViewRef?.reload()
                }
              },
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
              modifier = Modifier
                .weight(0.85f)
                .heightIn(min = 48.dp)
                .testTag("chapter_verify_reload_button")
            ) {
              Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = null,
                tint = TextPrimaryDark,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Reload", color = TextPrimaryDark, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }

            Button(
              onClick = {
                if (isCapturing || hasDelivered) return@Button
                scope.launch {
                  isCapturing = true
                  statusText = "Scanning page for comic panels..."
                  val (pages, landedUrl) = runExtractionPass(includeHtmlFallback = true)
                  isCapturing = false
                  if (pages.isNotEmpty() && !hasDelivered) {
                    hasDelivered = true
                    KuroHttpClient.flushCookies()
                    HeadlessWebScraper.clearAllCooldowns()
                    onCaptured(request, pages, landedUrl)
                  } else {
                    KuroHttpClient.flushCookies()
                    if (request.source == OnlineSource.ASURA && !AsuraChapterParser.isChapterPageUrl(landedUrl)) {
                      statusText = "Open the chapter page first, then tap Capture Pages."
                    } else {
                      statusText = "No comic panels found yet — wait for images to appear or retry."
                      if (rendererCrashed) onRetry()
                    }
                  }
                }
              },
              colors = ButtonDefaults.buttonColors(
                containerColor = CookieGold,
                contentColor = Color.Black
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .weight(1.35f)
                .heightIn(min = 48.dp)
                .testTag("chapter_verify_capture_button")
            ) {
              Icon(
                imageVector = Icons.Default.DownloadDone,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Capture Pages", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
          }
        }
      }
    }
  }
}

private data class ParsedChapterPayload(
  val pages: List<String>,
  val locked: Boolean,
  val url: String
)

private fun parseExtractedChapterPayload(raw: String, fallbackUrl: String): ParsedChapterPayload {
  if (raw.isBlank()) return ParsedChapterPayload(emptyList(), false, fallbackUrl)
  return runCatching {
    val obj = JSONObject(raw)
    val url = obj.optString("url").ifBlank { fallbackUrl }
    val locked = obj.optBoolean("locked", false)
    val arr = obj.optJSONArray("pages")
    val list = mutableListOf<String>()
    if (arr != null) {
      for (i in 0 until arr.length()) {
        val s = arr.optString(i).trim()
        if (s.isNotBlank()) list.add(s)
      }
    }
    ParsedChapterPayload(list, locked, url)
  }.getOrDefault(ParsedChapterPayload(emptyList(), false, fallbackUrl))
}

private suspend fun evalChapterJs(
  webView: WebView,
  script: String,
  timeoutMs: Long = 3_000L
): String? = withTimeoutOrNull(timeoutMs) {
  withContext(Dispatchers.Main.immediate) {
    if (HeadlessWebScraper.isWebViewDestroyed(webView)) return@withContext null
    suspendCancellableCoroutine { cont ->
      try {
        webView.evaluateJavascript(script) { value ->
          if (cont.isActive) cont.resume(value)
        }
      } catch (_: Throwable) {
        if (cont.isActive) cont.resume(null)
      }
    }
  }
}

private fun unquoteChapterJs(raw: String): String {
  val trimmed = raw.trim()
  if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return ""
  return if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
    runCatching { JSONTokener(trimmed).nextValue()?.toString().orEmpty() }.getOrDefault(trimmed)
  } else {
    trimmed
  }
}
