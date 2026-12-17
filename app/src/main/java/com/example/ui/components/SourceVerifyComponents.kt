package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.browser.AdBlockerEngine
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.data.remote.HeadlessWebScraper
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.SourceDiagnostic
import com.example.data.remote.SourceDiagnosticsFormatter
import com.example.data.remote.SourceExtractionScripts
import com.example.data.remote.SourceFetchMethod
import com.example.data.remote.SourceFetchState
import com.example.data.remote.SourceVerifyRequest
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceDark
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import com.example.ui.theme.TextPrimaryDark
import com.example.ui.theme.TextSecondaryDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SourceVerifyDialog(
  request: SourceVerifyRequest,
  onCaptured: (List<MangaEntity>, String?) -> Unit,
  onRetry: () -> Unit,
  onDismiss: () -> Unit
) {
  val latestOnCaptured by rememberUpdatedState(onCaptured)
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var webViewGeneration by remember(request) { mutableIntStateOf(0) }
  var currentUrl by remember(request) { mutableStateOf(request.url) }
  var pageProgress by remember(request) { mutableIntStateOf(0) }
  var isLoading by remember(request) { mutableStateOf(true) }
  var rendererCrashed by remember(request) { mutableStateOf(false) }
  var statusBanner by remember(request) { mutableStateOf("Watching for comic titles to auto-import...") }

  LaunchedEffect(request, webViewGeneration) {
    var nonEmptyPolls = 0
    val extractorJs = SourceExtractionScripts.catalogExtractorFor(request.source)
    while (isActive) {
      delay(900L)
      val wv = webViewRef ?: continue
      if (rendererCrashed) continue

      val raw = withTimeoutOrNull(2_500L) {
        evaluateJsSuspend(wv, extractorJs)
      } ?: continue

      val unquoted = unquoteJsResult(raw)
      val items = SourceExtractionScripts.mapExtractedCatalogObjects(
        source = request.source,
        json = unquoted,
        comicTypeHint = request.comicType
      )
      if (items.isNotEmpty()) {
        nonEmptyPolls++
      }
      val hasQuery = request.query.isNotBlank()
      val matchedCount = if (hasQuery && items.isNotEmpty()) {
        com.example.data.remote.SourceParsers.filterSearchCandidates(items, listOf(request.query)).size
      } else {
        items.size
      }
      val ready = if (hasQuery) {
        matchedCount >= 1 || nonEmptyPolls >= 4
      } else {
        val minRequired = if (nonEmptyPolls < 4) 3 else 1
        items.size >= minRequired
      }
      if (ready && items.isNotEmpty()) {
        statusBanner = if (hasQuery && matchedCount > 0) {
          "Imported $matchedCount matching title(s)!"
        } else {
          "Imported ${items.size} titles!"
        }
        KuroHttpClient.flushCookies()
        latestOnCaptured(items, currentUrl)
        return@LaunchedEffect
      } else if (items.isNotEmpty()) {
        statusBanner = if (hasQuery) {
          "Page loaded, waiting for \"${request.query.trim()}\" results..."
        } else {
          "Found ${items.size} title(s), waiting for more..."
        }
      }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = true,
      dismissOnClickOutside = false
    )
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 10.dp, vertical = 20.dp),
      contentAlignment = Alignment.Center
    ) {
      Surface(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp)
          .testTag("source_verify_dialog"),
        shape = RoundedCornerShape(20.dp),
        color = CookieSurfaceDark,
        border = BorderStroke(1.dp, CookieGold.copy(alpha = 0.4f)),
        tonalElevation = 8.dp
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
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(CookieGold.copy(alpha = 0.18f))
                .border(1.dp, CookieGold.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
              Text(
                text = request.source.badge,
                color = CookieGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Verify ${request.source.displayName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimaryDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              val host = SourceDiagnosticsFormatter.extractHost(currentUrl)
              Text(
                text = host ?: request.reason,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondaryDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.testTag("verify_popup_close_button")
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close verification popup",
                tint = TextPrimaryDark
              )
            }
          }

          if (isLoading && pageProgress in 1..99) {
            LinearProgressIndicator(
              progress = { pageProgress / 100f },
              modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp),
              color = CookieGold,
              trackColor = CookieSurfaceHighlight
            )
          } else if (isLoading) {
            LinearProgressIndicator(
              modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp),
              color = CookieGold,
              trackColor = CookieSurfaceHighlight
            )
          }

          // Status strip
          val stripColor = if (rendererCrashed) CoralRose else ElectricCyan
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(stripColor.copy(alpha = 0.12f))
              .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = if (rendererCrashed) Icons.Default.Warning else Icons.Default.VerifiedUser,
              contentDescription = null,
              tint = stripColor,
              modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (rendererCrashed) "Web page restarted unexpectedly. Tap Reload below." else statusBanner,
              style = MaterialTheme.typography.labelSmall,
              color = stripColor,
              fontWeight = FontWeight.SemiBold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )
          }

          // Visible interactive WebView
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .background(Color.White)
          ) {
            if (rendererCrashed) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(CookieSurfaceDark),
                contentAlignment = Alignment.Center
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  modifier = Modifier.padding(24.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = CoralRose,
                    modifier = Modifier.size(36.dp)
                  )
                  Spacer(modifier = Modifier.height(10.dp))
                  Text(
                    text = "Page renderer closed",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimaryDark,
                    fontWeight = FontWeight.Bold
                  )
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(
                    text = "Tap Reload to open ${request.source.displayName} again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryDark,
                    textAlign = TextAlign.Center
                  )
                }
              }
            } else {
              key(request, webViewGeneration) {
                var isWebViewDestroyed by remember { mutableStateOf(false) }
                DisposableEffect(Unit) {
                  onDispose {
                    if (!isWebViewDestroyed) {
                      isWebViewDestroyed = true
                      HeadlessWebScraper.safeDestroyWebView(webViewRef)
                    }
                    webViewRef = null
                  }
                }

                AndroidView(
                  modifier = Modifier.fillMaxSize(),
                  factory = { ctx ->
                    WebView(ctx).apply {
                      val cm = CookieManager.getInstance()
                      cm.setAcceptCookie(true)
                      cm.setAcceptThirdPartyCookies(this, true)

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
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        userAgentString = KuroHttpClient.resolveBrowserUserAgent(ctx)
                      }

                      webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                          pageProgress = newProgress
                          isLoading = newProgress < 100
                        }
                      }

                      webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                          view: WebView?,
                          req: WebResourceRequest?
                        ): WebResourceResponse? {
                          val reqUrl = req?.url?.toString()
                          if (AdBlockerEngine.isBlockedUrl(reqUrl)) {
                            return AdBlockerEngine.emptyResponse()
                          }
                          return super.shouldInterceptRequest(view, req)
                        }

                        override fun shouldOverrideUrlLoading(
                          view: WebView?,
                          req: WebResourceRequest?
                        ): Boolean {
                          val target = req?.url?.toString() ?: return false
                          if (!target.startsWith("http://") && !target.startsWith("https://")) return true
                          return AdBlockerEngine.isBlockedUrl(target)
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
                          isWebViewDestroyed = true
                          HeadlessWebScraper.safeDestroyWebView(view)
                          webViewRef = null
                          isLoading = false
                          rendererCrashed = true
                          return true
                        }
                      }

                      webViewRef = this
                      loadUrl(request.url)
                    }
                  },
                  update = { view ->
                    if (!isWebViewDestroyed && !HeadlessWebScraper.isWebViewDestroyed(view)) {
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
                .weight(0.9f)
                .heightIn(min = 48.dp)
                .testTag("verify_popup_reload_button")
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
                KuroHttpClient.flushCookies()
                onRetry()
              },
              colors = ButtonDefaults.buttonColors(
                containerColor = CookieGold,
                contentColor = Color.Black
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .weight(1.3f)
                .heightIn(min = 48.dp)
                .testTag("verify_popup_retry_button")
            ) {
              Text("Retry Auto-Fetch", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceDiagnosticsSheet(
  diagnostics: Map<OnlineSource, SourceDiagnostic>,
  onRetrySource: (OnlineSource) -> Unit,
  onVerifySource: (OnlineSource) -> Unit,
  onCopyLog: () -> Unit,
  onDismiss: () -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var copied by remember { mutableStateOf(false) }

  LaunchedEffect(copied) {
    if (copied) {
      delay(2_000L)
      copied = false
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = CookieSurfaceDark,
    contentColor = TextPrimaryDark,
    modifier = Modifier.testTag("source_diagnostics_sheet")
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Source Diagnostics",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = TextPrimaryDark,
          modifier = Modifier.weight(1f)
        )
        TextButton(
          onClick = {
            onCopyLog()
            copied = true
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("diagnostics_copy_log_button")
        ) {
          Icon(
            imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
            contentDescription = null,
            tint = if (copied) EmeraldGreen else CookieGold,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (copied) "Copied!" else "Copy Log",
            color = if (copied) EmeraldGreen else CookieGold,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("diagnostics_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close diagnostics",
            tint = TextPrimaryDark
          )
        }
      }

      Text(
        text = "Live status for each manga server. Tap Verify to open a site in a quick popup and import its titles.",
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondaryDark
      )

      Spacer(modifier = Modifier.height(12.dp))

      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
      ) {
        items(SourceDiagnosticsFormatter.concreteSources, key = { it.code }) { source ->
          val diag = diagnostics[source] ?: SourceDiagnostic(source)
          SourceDiagnosticCard(
            diag = diag,
            onRetry = { onRetrySource(source) },
            onVerify = { onVerifySource(source) }
          )
        }
      }
    }
  }
}

@Composable
private fun SourceDiagnosticCard(
  diag: SourceDiagnostic,
  onRetry: () -> Unit,
  onVerify: () -> Unit
) {
  val accent = when (diag.state) {
    SourceFetchState.SUCCESS -> EmeraldGreen
    SourceFetchState.LOADING -> CookieGold
    SourceFetchState.NEEDS_VERIFICATION -> CoralRose
    SourceFetchState.ERROR -> CoralRose
    SourceFetchState.EMPTY, SourceFetchState.IDLE -> TextSecondaryDark
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(CookieSurfaceVariantDark)
      .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
      .padding(12.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "${diag.source.badge} ${diag.source.displayName}",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = TextPrimaryDark,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Spacer(modifier = Modifier.width(8.dp))
      Row(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(accent.copy(alpha = 0.16f))
          .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (diag.state == SourceFetchState.LOADING) {
          CircularProgressIndicator(
            modifier = Modifier.size(10.dp),
            strokeWidth = 1.5.dp,
            color = accent
          )
          Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
          text = diag.state.label,
          color = accent,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold
        )
      }
    }

    if (diag.method != SourceFetchMethod.NONE || diag.itemCount > 0 || diag.httpStatus != null) {
      Spacer(modifier = Modifier.height(6.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (diag.method != SourceFetchMethod.NONE) {
          DiagMetaChip(text = diag.method.label, color = ElectricCyan)
        }
        if (diag.itemCount > 0) {
          DiagMetaChip(text = "${diag.itemCount} titles", color = EmeraldGreen)
        }
        if (diag.httpStatus != null) {
          val httpColor = if (diag.httpStatus in 200..299) EmeraldGreen else CoralRose
          DiagMetaChip(text = "HTTP ${diag.httpStatus}", color = httpColor)
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = diag.summary,
      style = MaterialTheme.typography.bodySmall,
      color = TextPrimaryDark.copy(alpha = 0.92f)
    )

    val host = SourceDiagnosticsFormatter.extractHost(diag.finalUrl)
    val pageMeta = listOfNotNull(
      host?.takeIf { it.isNotBlank() },
      diag.pageTitle?.trim()?.takeIf { it.isNotBlank() }?.take(60)
    ).joinToString(" • ")
    if (pageMeta.isNotBlank()) {
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = pageMeta,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondaryDark,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    if (diag.debugDetail.isNotBlank()) {
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = diag.debugDetail,
        style = MaterialTheme.typography.labelSmall,
        color = TextMutedDark,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }

    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      OutlinedButton(
        onClick = onVerify,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CookieGold.copy(alpha = 0.55f)),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("diagnostics_verify_${diag.source.code.lowercase()}")
      ) {
        Icon(
          imageVector = Icons.Default.VerifiedUser,
          contentDescription = null,
          tint = CookieGold,
          modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "Verify / Capture",
          color = CookieGold,
          fontSize = 12.sp,
          fontWeight = FontWeight.SemiBold
        )
      }

      IconButton(
        onClick = onRetry,
        enabled = diag.state != SourceFetchState.LOADING,
        modifier = Modifier.testTag("diagnostics_retry_${diag.source.code.lowercase()}")
      ) {
        Icon(
          imageVector = Icons.Default.Refresh,
          contentDescription = "Retry ${diag.source.displayName}",
          tint = if (diag.state == SourceFetchState.LOADING) TextMutedDark else TextPrimaryDark
        )
      }
    }
  }
}

@Composable
private fun DiagMetaChip(text: String, color: Color) {
  Box(
    modifier = Modifier
      .clip(RoundedCornerShape(6.dp))
      .background(color.copy(alpha = 0.14f))
      .padding(horizontal = 6.dp, vertical = 2.dp)
  ) {
    Text(
      text = text,
      color = color,
      fontSize = 10.sp,
      fontWeight = FontWeight.SemiBold
    )
  }
}

private suspend fun evaluateJsSuspend(webView: WebView, script: String): String? =
  withTimeoutOrNull(4_000L) {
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

private fun unquoteJsResult(raw: String): String {
  val trimmed = raw.trim()
  if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return ""
  return if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
    try {
      JSONTokener(trimmed).nextValue()?.toString().orEmpty()
    } catch (_: Exception) {
      trimmed
    }
  } else {
    trimmed
  }
}
