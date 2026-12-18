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
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.data.remote.AsuraChapterParser
import com.example.data.remote.HeadlessWebScraper
import com.example.data.remote.KuroHttpClient
import com.example.data.remote.SourceExtractionScripts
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
    name = "Asura Scans",
    subtitle = "Popular Manhwa & Action Scans",
    url = "https://asurascans.com/",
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
  onOpenDrawer: () -> Unit = {},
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
  var crashNotice by remember { mutableStateOf<String?>(null) }

  val focusManager = LocalFocusManager.current

  LaunchedEffect(targetUrl) {
    if (!targetUrl.isNullOrBlank() && targetUrl != activeUrl) {
      crashNotice = null
      activeUrl = targetUrl
      addressBarText = targetUrl!!
      webViewRef?.takeIf { !HeadlessWebScraper.isWebViewDestroyed(it) }?.loadUrl(targetUrl!!)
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
    crashNotice = null
    activeUrl = resolved
    addressBarText = resolved
    viewModel.setBrowserTargetUrl(resolved)
    webViewRef?.takeIf { !HeadlessWebScraper.isWebViewDestroyed(it) }?.loadUrl(resolved)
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
      // Calm top address bar (Scaffold innerPadding already applies status bar inset)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.background)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.testTag("open_side_drawer_button")
          ) {
            Icon(
              imageVector = Icons.Rounded.Menu,
              contentDescription = "Open menu",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp)
            )
          }

          // URL / Search Bar
          Row(
            modifier = Modifier
              .weight(1f)
              .clip(RoundedCornerShape(14.dp))
              .background(MaterialTheme.colorScheme.surface)
              .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
              .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = if (activeUrl?.startsWith("https") == true) Icons.Outlined.Lock else Icons.Outlined.Search,
              contentDescription = null,
              tint = if (activeUrl?.startsWith("https") == true) EmeraldGreen else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicTextField(
              value = addressBarText,
              onValueChange = { addressBarText = it },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface
              ),
              cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
              keyboardActions = KeyboardActions(onGo = { navigateInput(addressBarText) }),
              modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp)
                .testTag("browser_url_input"),
              decorationBox = { innerTextField ->
                if (addressBarText.isEmpty()) {
                  Text(
                    text = "Search or enter URL…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
                innerTextField()
              }
            )
            if (addressBarText.isNotEmpty()) {
              IconButton(
                onClick = { addressBarText = "" }
              ) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Clear URL",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(17.dp)
                )
              }
            }
          }

          // Shield info or Go button
          if (addressBarText.isNotBlank() && addressBarText != activeUrl) {
            IconButton(
              onClick = { navigateInput(addressBarText) }
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Go",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
              )
            }
          } else {
            IconButton(
              onClick = { showShieldDialog = true },
              modifier = Modifier.testTag("browser_ad_shield_button")
            ) {
              Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = "Ad blocker status",
                tint = EmeraldGreen,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }

        if (isLoadingPage && pageProgress in 1..99) {
          LinearProgressIndicator(
            progress = { pageProgress / 100f },
            modifier = Modifier
              .fillMaxWidth()
              .height(1.5.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.Transparent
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
                    isWebViewDestroyed = true
                    HeadlessWebScraper.safeDestroyWebView(view)
                    webViewRef = null
                    isLoadingPage = false
                    canGoBack = false
                    canGoForward = false
                    activeUrl = null
                    addressBarText = ""
                    viewModel.setBrowserTargetUrl(null)
                    crashNotice = "The web page stopped unexpectedly. Tap a site to reload it."
                    return true
                  }
                }

                webViewRef = this
                loadUrl(activeUrl!!)
              }
            },
            update = { view ->
              if (!isWebViewDestroyed && !HeadlessWebScraper.isWebViewDestroyed(view)) {
                webViewRef = view
              }
            }
          )
        }

        // Toast / Feedback overlay
        val bannerMessage = toastMessage?.takeIf { it.isNotBlank() } ?: crashNotice
        if (bannerMessage != null) {
          Snackbar(
            modifier = Modifier
              .align(Alignment.TopCenter)
              .padding(12.dp),
            containerColor = CookieSurfaceVariantDark,
            contentColor = Color.White,
            action = {
              TextButton(
                onClick = {
                  viewModel.clearBrowserToast()
                  crashNotice = null
                }
              ) {
                Text("OK", color = CookieGold)
              }
            }
          ) {
            Text(bannerMessage, fontSize = 12.sp)
          }
        }
      }

      // Slim browser action bar with full 48dp touch targets
      if (activeUrl != null) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 4.dp, vertical = 2.dp),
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
              }
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
              )
            }

            IconButton(
              onClick = { webViewRef?.goForward() },
              enabled = canGoForward
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Forward",
                tint = if (canGoForward) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp)
              )
            }

            IconButton(
              onClick = {
                activeUrl = null
                addressBarText = ""
                viewModel.setBrowserTargetUrl(null)
              }
            ) {
              Icon(
                imageVector = Icons.Outlined.Home,
                contentDescription = "Browser home",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
              )
            }

            IconButton(
              onClick = { webViewRef?.reload() }
            ) {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = "Reload page",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
              )
            }

            IconButton(
              onClick = {
                val url = activeUrl ?: return@IconButton
                viewModel.bookmarkWebPage(currentPageTitle, url, null)
              }
            ) {
              Icon(
                imageVector = Icons.Outlined.BookmarkAdd,
                contentDescription = "Save series to library",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
              )
            }
          }

          Button(
            onClick = {
              val isAsura = AsuraChapterParser.isAsuraUrl(activeUrl)
              val script = if (isAsura) {
                SourceExtractionScripts.ASURA_CHAPTER_PAGES_EXTRACT_JS
              } else {
                AdBlockerEngine.EXTRACT_CHAPTER_IMAGES_JS
              }
              webViewRef?.evaluateJavascript(script) { rawJson ->
                try {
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
                  val finalPages = if (isAsura || AsuraChapterParser.isAsuraUrl(url)) {
                    AsuraChapterParser.filterExtractedPages(pages)
                  } else {
                    pages
                  }
                  viewModel.openExtractedWebChapter(title, url, finalPages)
                } catch (_: Exception) {
                  viewModel.openExtractedWebChapter(currentPageTitle, activeUrl ?: "", emptyList())
                }
              }
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
              .padding(end = 6.dp)
              .testTag("browser_read_clean_button")
          ) {
            Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("Read", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }

  if (showShieldDialog) {
    AlertDialog(
      onDismissRequest = { showShieldDialog = false },
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.Shield, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Ad & popup blocker", style = MaterialTheme.typography.titleMedium)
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
            text = "• Navigate freely to Asura Scans, MangaMelon, MangaDex, or any comic site.\n• When you open a chapter, tap 'Read Clean' in the bottom bar to extract all chapter panels directly into KuroManga's distraction-free Reader with translation & smooth 3D page turns!",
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
    contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Sites",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground
        )
        Text(
          text = if (adsBlocked > 0) "$adsBlocked ads blocked" else "Ad shield on",
          style = MaterialTheme.typography.labelSmall,
          color = EmeraldGreen
        )
      }
    }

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

    item {
      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text = "Quick searches",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(bottom = 6.dp)
      )
      val searches = listOf(
        "Solo Leveling Ragnarok Asura Scans",
        "Nano Machine MangaMelon",
        "Omniscient Reader's Viewpoint",
        "Martial Peak Donghua Manhua"
      )
      Column {
        searches.forEachIndexed { idx, s ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onSearchTerm(s) }
              .padding(vertical = 12.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Outlined.Search,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
              text = s,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.weight(1f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Icon(
              imageVector = Icons.Outlined.NorthEast,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
              modifier = Modifier.size(15.dp)
            )
          }
          if (idx < searches.lastIndex) {
            HorizontalDivider(
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
              thickness = 0.5.dp
            )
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
  val shape = RoundedCornerShape(12.dp)
  Column(
    modifier = modifier
      .clip(shape)
      .background(MaterialTheme.colorScheme.surface)
      .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, shape)
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 13.dp)
      .testTag("site_shortcut_${site.badge.lowercase()}")
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = site.name,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
      )
      Icon(
        imageVector = Icons.Outlined.NorthEast,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.size(14.dp)
      )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = site.subtitle,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}
