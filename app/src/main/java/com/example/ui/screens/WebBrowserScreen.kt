package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.AdBlockerEngine
import com.example.data.remote.KuroHttpClient
import com.example.ui.MangaViewModel
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceDark
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import org.json.JSONObject
import java.net.URLEncoder

private data class FreeComicSiteShortcut(
  val name: String,
  val subtitle: String,
  val url: String,
  val badge: String,
  val accentColor: Color
)

private val freeComicSites = listOf(
  FreeComicSiteShortcut(
    name = "AsuraComic",
    subtitle = "Popular Manhwa & Action Scans",
    url = "https://asuracomic.net/",
    badge = "ASURA",
    accentColor = NeonViolet
  ),
  FreeComicSiteShortcut(
    name = "MangaMelon",
    subtitle = "Free Manga, Manhwa & Donghua",
    url = "https://mangamelon.com/",
    badge = "MELON",
    accentColor = EmeraldGreen
  ),
  FreeComicSiteShortcut(
    name = "MangaDex",
    subtitle = "Community Multi-Language Reader",
    url = "https://mangadex.org/",
    badge = "DEX",
    accentColor = CookieGold
  ),
  FreeComicSiteShortcut(
    name = "FlameComics",
    subtitle = "Murim, Cultivation & Fantasy",
    url = "https://flamecomics.xyz/",
    badge = "FLAME",
    accentColor = Color(0xFFF97316)
  ),
  FreeComicSiteShortcut(
    name = "WEBTOON",
    subtitle = "Official Vertical Webtoons",
    url = "https://www.webtoons.com/en/",
    badge = "OFFICIAL",
    accentColor = Color(0xFF22C55E)
  ),
  FreeComicSiteShortcut(
    name = "WeebCentral",
    subtitle = "Fast High-Res Aggregator • All Formats",
    url = "https://weebcentral.com/",
    badge = "WEEB",
    accentColor = ElectricCyan
  )
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(
  viewModel: MangaViewModel,
  modifier: Modifier = Modifier
) {
  val targetUrl by viewModel.browserTargetUrl.collectAsStateWithLifecycle()
  val adsBlockedCount by viewModel.adsBlockedCount.collectAsStateWithLifecycle()
  val toastMessage by viewModel.browserToastMessage.collectAsStateWithLifecycle()

  var activeUrl by remember { mutableStateOf<String?>(targetUrl) }
  var addressBarText by remember { mutableStateOf(targetUrl ?: "") }
  var currentPageTitle by remember { mutableStateOf("KuroManga Ad-Free Browser") }
  var pageProgress by remember { mutableIntStateOf(100) }
  var isLoadingPage by remember { mutableStateOf(false) }
  var canGoBack by remember { mutableStateOf(false) }
  var canGoForward by remember { mutableStateOf(false) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var showShieldDialog by remember { mutableStateOf(false) }

  val focusManager = LocalFocusManager.current

  LaunchedEffect(targetUrl) {
    if (!targetUrl.isNullOrBlank() && targetUrl != activeUrl) {
      activeUrl = targetUrl
      addressBarText = targetUrl!!
      webViewRef?.loadUrl(targetUrl!!)
    }
  }

  fun navigateInput(rawInput: String) {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return
    val resolved = when {
      trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
      trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
      else -> "https://duckduckgo.com/?q=${URLEncoder.encode("$trimmed manga manhwa read free", "UTF-8")}"
    }
    activeUrl = resolved
    addressBarText = resolved
    viewModel.setBrowserTargetUrl(resolved)
    webViewRef?.loadUrl(resolved)
    focusManager.clearFocus()
  }

  BackHandler(enabled = activeUrl != null) {
    val wv = webViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else {
      activeUrl = null
      addressBarText = ""
      viewModel.setBrowserTargetUrl(null)
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("web_browser_screen")
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top Address & Ad-Shield Bar
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(CookieSurfaceDark)
          .statusBarsPadding()
          .padding(horizontal = 12.dp, vertical = 8.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          // Ad-Block Shield Pill
          Row(
            modifier = Modifier
              .clip(RoundedCornerShape(10.dp))
              .background(EmeraldGreen.copy(alpha = 0.18f))
              .border(1.dp, EmeraldGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
              .clickable { showShieldDialog = true }
              .padding(horizontal = 8.dp, vertical = 8.dp)
              .testTag("browser_ad_shield_button"),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.Shield,
              contentDescription = "Ads Blocked",
              tint = EmeraldGreen,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "$adsBlockedCount",
              color = EmeraldGreen,
              fontSize = 11.sp,
              fontWeight = FontWeight.Black
            )
          }

          // URL / Search Bar
          Row(
            modifier = Modifier
              .weight(1f)
              .clip(RoundedCornerShape(12.dp))
              .background(CookieSurfaceVariantDark)
              .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = if (activeUrl?.startsWith("https") == true) Icons.Default.Lock else Icons.Default.Search,
              contentDescription = null,
              tint = if (activeUrl?.startsWith("https") == true) EmeraldGreen else CookieGold,
              modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            BasicTextField(
              value = addressBarText,
              onValueChange = { addressBarText = it },
              singleLine = true,
              textStyle = TextStyle(
                color = Color.White,
                fontSize = 13.sp
              ),
              cursorBrush = SolidColor(CookieGold),
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
              keyboardActions = KeyboardActions(onGo = { navigateInput(addressBarText) }),
              modifier = Modifier
                .weight(1f)
                .testTag("browser_url_input"),
              decorationBox = { innerTextField ->
                if (addressBarText.isEmpty()) {
                  Text(
                    text = "Search manga or enter site URL...",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
                innerTextField()
              }
            )
            if (addressBarText.isNotEmpty()) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear URL",
                tint = Color.White.copy(alpha = 0.6f),
                modifier = Modifier
                  .size(16.dp)
                  .clickable {
                    addressBarText = ""
                  }
              )
            }
          }

          // Go / Reload icon
          IconButton(
            onClick = {
              if (addressBarText.isNotBlank() && addressBarText != activeUrl) {
                navigateInput(addressBarText)
              } else {
                webViewRef?.reload()
              }
            },
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(CookieGold)
          ) {
            Icon(
              imageVector = if (addressBarText != activeUrl && addressBarText.isNotBlank()) Icons.AutoMirrored.Filled.ArrowForward else Icons.Default.Refresh,
              contentDescription = "Go",
              tint = Color.Black,
              modifier = Modifier.size(18.dp)
            )
          }
        }

        if (isLoadingPage && pageProgress in 1..99) {
          Spacer(modifier = Modifier.height(6.dp))
          LinearProgressIndicator(
            progress = { pageProgress / 100f },
            modifier = Modifier
              .fillMaxWidth()
              .height(2.5.dp)
              .clip(RoundedCornerShape(2.dp)),
            color = CookieGold,
            trackColor = CookieSurfaceHighlight
          )
        }
      }

      // Main Content: Speed Dial Home Portal OR Live Ad-Blocked WebView
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (activeUrl == null) {
          BrowserSpeedDialHome(
            adsBlocked = adsBlockedCount,
            onSiteClick = { siteUrl -> navigateInput(siteUrl) },
            onSearchTerm = { term -> navigateInput(term) }
          )
        } else {
          DisposableEffect(Unit) {
            onDispose {
              try {
                webViewRef?.apply {
                  stopLoading()
                  webViewClient = WebViewClient()
                  webChromeClient = null
                  (parent as? android.view.ViewGroup)?.removeView(this)
                  onPause()
                  destroy()
                }
              } catch (_: Throwable) {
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
                  databaseEnabled = true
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
                    isLoadingPage = newProgress < 100
                  }

                  override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) currentPageTitle = title
                  }

                  override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                  ): Boolean {
                    // Block popup windows
                    viewModel.incrementAdsBlocked()
                    return false
                  }
                }

                webViewClient = object : WebViewClient() {
                  override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                  ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    if (AdBlockerEngine.isBlockedUrl(reqUrl)) {
                      viewModel.incrementAdsBlocked()
                      return AdBlockerEngine.emptyResponse()
                    }
                    return super.shouldInterceptRequest(view, request)
                  }

                  override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                  ): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                      // Block intent:// or external store hijack redirects
                      viewModel.incrementAdsBlocked()
                      return true
                    }
                    if (AdBlockerEngine.isBlockedUrl(url)) {
                      viewModel.incrementAdsBlocked()
                      return true
                    }
                    return false
                  }

                  override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    isLoadingPage = true
                    if (!url.isNullOrBlank()) {
                      activeUrl = url
                      addressBarText = url
                    }
                    canGoBack = view?.canGoBack() == true
                    canGoForward = view?.canGoForward() == true
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    isLoadingPage = false
                    canGoBack = view?.canGoBack() == true
                    canGoForward = view?.canGoForward() == true
                    KuroHttpClient.flushCookies()
                    view?.evaluateJavascript(AdBlockerEngine.CLEANUP_AD_CSS_JS, null)
                  }

                  override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                  ): Boolean {
                    try {
                      view?.destroy()
                    } catch (_: Throwable) {
                    }
                    webViewRef = null
                    isLoadingPage = false
                    activeUrl = null
                    addressBarText = ""
                    return true
                  }
                }

                webViewRef = this
                loadUrl(activeUrl!!)
              }
            },
            update = { view ->
              webViewRef = view
            }
          )
        }

        // Toast / Feedback overlay
        if (!toastMessage.isNullOrBlank()) {
          Snackbar(
            modifier = Modifier
              .align(Alignment.TopCenter)
              .padding(12.dp),
            containerColor = CookieSurfaceVariantDark,
            contentColor = Color.White,
            action = {
              TextButton(onClick = { viewModel.clearBrowserToast() }) {
                Text("OK", color = CookieGold)
              }
            }
          ) {
            Text(toastMessage!!, fontSize = 12.sp)
          }
        }
      }

      // Bottom Browser Action Bar (Back, Forward, Home, Save Series, Read Clean in KuroReader)
      if (activeUrl != null) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(CookieSurfaceDark)
            .border(1.dp, Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) {
                  wv.goBack()
                } else {
                  activeUrl = null
                  addressBarText = ""
                  viewModel.setBrowserTargetUrl(null)
                }
              },
              modifier = Modifier.size(38.dp)
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
              )
            }

            IconButton(
              onClick = { webViewRef?.goForward() },
              enabled = canGoForward,
              modifier = Modifier.size(38.dp)
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Forward",
                tint = if (canGoForward) Color.White else Color.White.copy(alpha = 0.3f)
              )
            }

            IconButton(
              onClick = {
                activeUrl = null
                addressBarText = ""
                viewModel.setBrowserTargetUrl(null)
              },
              modifier = Modifier.size(38.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Home,
                contentDescription = "Browser Home",
                tint = CookieGold
              )
            }

            IconButton(
              onClick = {
                val url = activeUrl ?: return@IconButton
                viewModel.bookmarkWebPage(currentPageTitle, url, null)
              },
              modifier = Modifier.size(38.dp)
            ) {
              Icon(
                imageVector = Icons.Default.BookmarkAdd,
                contentDescription = "Save Series to Library",
                tint = EmeraldGreen
              )
            }
          }

          // Primary "Extract & Read Clean" Pill
          Button(
            onClick = {
              webViewRef?.evaluateJavascript(AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS) { rawJson ->
                try {
                  // evaluateJavascript returns a JSON-encoded string literal
                  val unquoted = if (rawJson.startsWith("\"") && rawJson.endsWith("\"")) {
                    org.json.JSONTokener(rawJson).nextValue().toString()
                  } else rawJson
                  val obj = JSONObject(unquoted)
                  val title = obj.optString("title", currentPageTitle)
                  val url = obj.optString("url", activeUrl ?: "")
                  val pagesArr = obj.optJSONArray("pages")
                  val pages = mutableListOf<String>()
                  if (pagesArr != null) {
                    for (i in 0 until pagesArr.length()) {
                      val u = pagesArr.optString(i)
                      if (u.isNotBlank()) pages.add(u)
                    }
                  }
                  viewModel.openExtractedWebChapter(title, url, pages)
                } catch (_: Exception) {
                  viewModel.openExtractedWebChapter(currentPageTitle, activeUrl ?: "", emptyList())
                }
              }
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = CookieGold,
              contentColor = Color.Black
            ),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.testTag("browser_read_clean_button")
          ) {
            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("Read Clean", fontSize = 12.sp, fontWeight = FontWeight.Black)
          }
        }
      }
    }
  }

  if (showShieldDialog) {
    AlertDialog(
      onDismissRequest = { showShieldDialog = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Shield, contentDescription = null, tint = EmeraldGreen)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Ad & Popup Blocker Active")
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Blocked $adsBlockedCount ad scripts, pop-unders, and redirect trackers during this session.",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = "• Navigate freely to AsuraComic, MangaMelon, MangaDex, or any comic site.\n• When you open a chapter, tap 'Read Clean' in the bottom bar to extract all chapter panels directly into KuroManga's distraction-free Reader with translation & smooth 3D page turns!",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      confirmButton = {
        TextButton(onClick = { showShieldDialog = false }) {
          Text("Got it", color = CookieGold)
        }
      }
    )
  }
}

@Composable
private fun BrowserSpeedDialHome(
  adsBlocked: Int,
  onSiteClick: (String) -> Unit,
  onSearchTerm: (String) -> Unit
) {
  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp),
    contentPadding = PaddingValues(top = 14.dp, bottom = 90.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Hero Ad-Free Browser Banner
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .background(
            Brush.linearGradient(
              listOf(
                NeonViolet.copy(alpha = 0.28f),
                CookieSurfaceVariantDark,
                EmeraldGreen.copy(alpha = 0.22f)
              )
            )
          )
          .border(1.dp, CookieGold.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
          .padding(16.dp)
      ) {
        Column {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Public, contentDescription = null, tint = CookieGold, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "KuroManga Web Portal",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = Color.White
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "Browse free comic websites like AsuraComic & MangaMelon without popup ads. Open any chapter and tap 'Read Clean' to stream into KuroReader!",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
            lineHeight = 18.sp
          )
          Spacer(modifier = Modifier.height(10.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(EmeraldGreen.copy(alpha = 0.2f))
                .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
              Text(
                text = "🛡️ Ad & Popup Shield Active ($adsBlocked blocked)",
                color = EmeraldGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
              )
            }
          }
        }
      }
    }

    item {
      Text(
        text = "Free Comic Websites (Tap to Browse)",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White
      )
    }

    // 2-column grid of speed dial sites
    val rows = freeComicSites.chunked(2)
    items(rows.size) { rowIndex ->
      val pair = rows[rowIndex]
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        for (site in pair) {
          SiteShortcutCard(
            site = site,
            onClick = { onSiteClick(site.url) },
            modifier = Modifier.weight(1f)
          )
        }
        if (pair.size == 1) {
          Spacer(modifier = Modifier.weight(1f))
        }
      }
    }

    // Quick Search Shortcuts
    item {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Quick Web Searches",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White
      )
      Spacer(modifier = Modifier.height(8.dp))
      val searches = listOf(
        "Solo Leveling Ragnarok AsuraComic",
        "Nano Machine MangaMelon",
        "Omniscient Reader's Viewpoint",
        "Martial Peak Donghua Manhua"
      )
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (s in searches) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CookieSurfaceDark)
              .clickable { onSearchTerm(s) }
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = CookieGold, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = s,
              color = Color.White.copy(alpha = 0.9f),
              fontSize = 13.sp,
              modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.Language, contentDescription = null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(16.dp))
          }
        }
      }
    }
  }
}

@Composable
private fun SiteShortcutCard(
  site: FreeComicSiteShortcut,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .clickable { onClick() }
      .testTag("site_shortcut_${site.badge.lowercase()}"),
    colors = CardDefaults.cardColors(containerColor = CookieSurfaceDark)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, site.accentColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
        .padding(12.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(site.accentColor.copy(alpha = 0.22f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
          Text(
            text = site.badge,
            color = site.accentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black
          )
        }
        Icon(
          imageVector = Icons.Default.Public,
          contentDescription = null,
          tint = Color.White.copy(alpha = 0.5f),
          modifier = Modifier.size(16.dp)
        )
      }

      Spacer(modifier = Modifier.height(8.dp))

      Text(
        text = site.name,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = site.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = 0.65f),
        fontSize = 11.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}
