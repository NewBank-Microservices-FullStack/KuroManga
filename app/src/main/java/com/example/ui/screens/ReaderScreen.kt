package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ChapterEntity
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.data.model.PageTransitionStyle
import com.example.data.model.ReaderBackground
import com.example.data.model.ReaderMode
import com.example.data.model.ReaderProgressHelper
import com.example.data.model.ReaderSeekRequest
import com.example.data.model.TargetLanguage
import com.example.data.remote.AsuraChapterParser
import com.example.data.remote.ChapterFetchFailure
import com.example.ui.MangaViewModel
import com.example.ui.components.ChapterVerifyDialog
import com.example.ui.components.GenreChip
import com.example.ui.screens.reader.LiveWebComicPageItem
import com.example.ui.screens.reader.MangaPanelItem
import com.example.ui.screens.reader.ReaderBottomBar
import com.example.ui.screens.reader.ReaderSettingsSheetContent
import com.example.ui.screens.reader.ReaderTopBar
import com.example.ui.screens.reader.VoiceCaptionMiniPlayer
import com.example.ui.screens.reader.VoiceReaderSettingsSheetContent
import com.example.ui.screens.reader.smoothPageTransition
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.ReaderAmoledBg
import com.example.ui.theme.ReaderLightBg
import com.example.ui.theme.ReaderSepiaBg
import com.example.ui.theme.ReaderSlateBg
import com.example.voice.AndroidTtsManager
import com.example.voice.DialogueSourceMode
import com.example.voice.FreeVoiceProviders
import com.example.voice.VoiceEngineMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
  viewModel: MangaViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier
) {
  BackHandler { onBack() }

  val manga by viewModel.selectedManga.collectAsStateWithLifecycle()
  val chapter by viewModel.currentReaderChapter.collectAsStateWithLifecycle()
  val currentPage by viewModel.readerCurrentPage.collectAsStateWithLifecycle()
  val readerOpenToken by viewModel.readerOpenToken.collectAsStateWithLifecycle()
  val seekRequest by viewModel.readerSeekRequest.collectAsStateWithLifecycle()
  val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
  val readerBg by viewModel.readerBackground.collectAsStateWithLifecycle()
  val brightness by viewModel.readerBrightness.collectAsStateWithLifecycle()
  val transitionStyle by viewModel.pageTransitionStyle.collectAsStateWithLifecycle()
  val targetLang by viewModel.targetTranslationLang.collectAsStateWithLifecycle()
  val isTranslationActive by viewModel.isTranslationOverlayActive.collectAsStateWithLifecycle()
  val activePageUrls by viewModel.activeChapterPages.collectAsStateWithLifecycle()
  val isLoadingPages by viewModel.isLoadingPages.collectAsStateWithLifecycle()
  val isLoadingChapters by viewModel.isLoadingChapters.collectAsStateWithLifecycle()
  val isResolvingTarget by viewModel.isResolvingReaderTarget.collectAsStateWithLifecycle()
  val readerPageError by viewModel.readerPageError.collectAsStateWithLifecycle()
  val readerPageDebugDetail by viewModel.readerPageDebugDetail.collectAsStateWithLifecycle()
  val readerFailureKind by viewModel.readerFailureKind.collectAsStateWithLifecycle()
  val readerResolvedChapterUrl by viewModel.readerResolvedChapterUrl.collectAsStateWithLifecycle()
  val activeChapterVerifyRequest by viewModel.activeChapterVerifyRequest.collectAsStateWithLifecycle()
  val readerStatusMessage by viewModel.readerStatusMessage.collectAsStateWithLifecycle()
  val isSwitchingServer by viewModel.isSwitchingServer.collectAsStateWithLifecycle()
  val isRefreshingChapterLinks by viewModel.isRefreshingChapterLinks.collectAsStateWithLifecycle()
  val pageRefreshGeneration by viewModel.pageRefreshGeneration.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceReaderState.collectAsStateWithLifecycle()

  var showControls by remember { mutableStateOf(true) }
  var showSettingsSheet by remember { mutableStateOf(false) }
  var showVoiceSheet by remember { mutableStateOf(false) }

  val context = LocalContext.current

  val isContentMissing = manga == null || chapter == null || isResolvingTarget
  val chapterHasExternal = chapter != null && (
    !chapter!!.sourceUrl.isNullOrBlank() ||
      !chapter!!.pageUrlsJson.isNullOrBlank() ||
      chapter!!.isDownloaded
    )
  val isPageErrorState = !isContentMissing && chapterHasExternal && !isLoadingPages && activePageUrls.isEmpty()
  val barsVisible = showControls || showSettingsSheet || showVoiceSheet || isContentMissing || isPageErrorState

  ImmersiveSystemBarsEffect(
    barsVisible = barsVisible,
    isLightBackground = readerBg == ReaderBackground.LIGHT
  )

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, showVoiceSheet) {
    if (!showVoiceSheet) {
      onDispose { }
    } else {
      val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
          viewModel.voiceRefreshEngines()
        }
      }
      lifecycleOwner.lifecycle.addObserver(observer)
      onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      viewModel.onReaderExit()
    }
  }

  if (isContentMissing) {
    val stillLoading = isResolvingTarget || isLoadingChapters || manga == null
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(ReaderAmoledBg)
        .padding(24.dp),
      contentAlignment = Alignment.Center
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (stillLoading) {
          CircularProgressIndicator(color = CookieGold, strokeWidth = 3.dp)
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = "Opening KuroManga reader...",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 13.sp
          )
        } else {
          Text(
            text = "No chapters found for this title yet.",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
          )
          Spacer(modifier = Modifier.height(12.dp))
          Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = CookieGold, contentColor = Color.Black),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("reader_empty_back_button")
          ) {
            Text("Go Back", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
    return
  }

  val currentManga = manga!!
  val currentChapter = chapter!!
  val hasExternalOrLocalPages = !currentChapter.sourceUrl.isNullOrBlank() ||
    !currentChapter.pageUrlsJson.isNullOrBlank() ||
    currentChapter.isDownloaded
  val effectiveTotalPages = if (activePageUrls.isNotEmpty()) {
    activePageUrls.size
  } else {
    currentChapter.pageCount.coerceAtLeast(1)
  }
  val arePagesReady = !isLoadingChapters &&
    !isResolvingTarget &&
    (!hasExternalOrLocalPages || (!isLoadingPages && activePageUrls.isNotEmpty()))

  // Auto-hide controls & system bars shortly after chapter content becomes ready
  var hasAutoHiddenOnce by remember(currentChapter.id, readerOpenToken) { mutableStateOf(false) }
  LaunchedEffect(arePagesReady, currentChapter.id, readerOpenToken) {
    if (arePagesReady && !hasAutoHiddenOnce) {
      delay(2500L)
      hasAutoHiddenOnce = true
      if (!showSettingsSheet && !showVoiceSheet) {
        showControls = false
      }
    }
  }

  val backgroundColor = when (readerBg) {
    ReaderBackground.AMOLED_BLACK -> ReaderAmoledBg
    ReaderBackground.SLATE -> ReaderSlateBg
    ReaderBackground.SEPIA -> ReaderSepiaBg
    ReaderBackground.LIGHT -> ReaderLightBg
  }

  val textColor = when (readerBg) {
    ReaderBackground.LIGHT -> Color(0xFF18181B)
    ReaderBackground.SEPIA -> Color(0xFFE8DCC8)
    else -> Color(0xFFF8FAFC)
  }

  val restoreKey = "${currentChapter.id}:$readerOpenToken:${readerMode.name}"

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(backgroundColor)
      .testTag("reader_screen")
  ) {
    when {
      hasExternalOrLocalPages && isLoadingPages && activePageUrls.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { showControls = !showControls }) },
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = CookieGold, strokeWidth = 3.dp)
            Spacer(modifier = Modifier.height(14.dp))
            val displaySource = OnlineSource.fromCode(currentManga.sourceName)
              .takeIf { it != OnlineSource.ALL }?.displayName ?: currentManga.sourceName
            Text(
              text = "Streaming pages from $displaySource...",
              color = textColor,
              fontSize = 14.sp,
              fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = currentChapter.title,
              color = CookieGold,
              fontSize = 12.sp
            )
          }
        }
      }

      hasExternalOrLocalPages && !isLoadingPages && activePageUrls.isEmpty() -> {
        var copiedDiag by remember(readerPageDebugDetail) { mutableStateOf(false) }
        LaunchedEffect(copiedDiag) {
          if (copiedDiag) {
            delay(2_000L)
            copiedDiag = false
          }
        }
        val (statusIcon, statusAccent) = when (readerFailureKind) {
          ChapterFetchFailure.LOCKED_CHAPTER -> Icons.Default.Lock to CookieGold
          ChapterFetchFailure.CLOUDFLARE_REQUIRED -> Icons.Default.VerifiedUser to ElectricCyan
          ChapterFetchFailure.NOT_FOUND_OR_REDIRECT -> Icons.Default.LinkOff to CoralRose
          ChapterFetchFailure.RENDERER_COOLDOWN -> Icons.Default.Refresh to CookieGold
          ChapterFetchFailure.PARSER_EMPTY -> Icons.Default.BrokenImage to CoralRose
          ChapterFetchFailure.NETWORK_OR_TIMEOUT, null -> Icons.Default.CloudOff to CoralRose
        }
        val rawChapterUrl = readerResolvedChapterUrl?.takeIf { it.isNotBlank() } ?: currentChapter.sourceUrl
        val directChapterUrl = if (!rawChapterUrl.isNullOrBlank() && AsuraChapterParser.isAsuraUrl(rawChapterUrl)) {
          AsuraChapterParser.normalizeAsuraChapterUrl(rawChapterUrl, currentManga.sourceUrl.orEmpty()).ifBlank { rawChapterUrl }
        } else {
          rawChapterUrl
        }
        val hasHttpUrl = !directChapterUrl.isNullOrBlank() &&
          (directChapterUrl.startsWith("http://", ignoreCase = true) || directChapterUrl.startsWith("https://", ignoreCase = true))

        Box(modifier = Modifier.fillMaxSize()) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(rememberScrollState())
              .statusBarsPadding()
              .navigationBarsPadding()
              .padding(horizontal = 24.dp, vertical = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Box(
                modifier = Modifier
                  .size(56.dp)
                  .clip(RoundedCornerShape(16.dp))
                  .background(statusAccent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = statusIcon,
                  contentDescription = null,
                  tint = statusAccent,
                  modifier = Modifier.size(28.dp)
                )
              }
              Spacer(modifier = Modifier.height(16.dp))
              Text(
                text = readerFailureKind?.headline ?: "Could Not Stream Chapter Pages",
                style = MaterialTheme.typography.titleMedium,
                color = textColor,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
              )
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = readerPageError
                  ?: "The source did not return readable pages. Tap Retry Fetch or open Verify & Capture Chapter.",
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
              )

              val detail = readerPageDebugDetail?.takeIf { it.isNotBlank() }
              if (detail != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(textColor.copy(alpha = 0.08f))
                    .clickable {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                      cm?.setPrimaryClip(ClipData.newPlainText("Chapter diagnostic", detail))
                      copiedDiag = true
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("reader_copy_diagnostic_button"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.65f),
                    maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false)
                  )
                  Icon(
                    imageVector = if (copiedDiag) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = "Copy diagnostic details",
                    tint = if (copiedDiag) EmeraldGreen else textColor.copy(alpha = 0.55f),
                    modifier = Modifier.size(14.dp)
                  )
                  AnimatedVisibility(visible = copiedDiag) {
                    Text(
                      text = "Copied",
                      style = MaterialTheme.typography.labelSmall,
                      color = EmeraldGreen,
                      fontWeight = FontWeight.SemiBold
                    )
                  }
                }
              }

              Spacer(modifier = Modifier.height(20.dp))
              Button(
                onClick = { viewModel.retryLoadActiveChapterPages() },
                colors = ButtonDefaults.buttonColors(
                  containerColor = CookieGold,
                  contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("reader_retry_pages_button")
              ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Retry Fetch", fontWeight = FontWeight.Bold)
              }

              if (hasHttpUrl) {
                Spacer(modifier = Modifier.height(10.dp))
                FilledTonalButton(
                  onClick = { viewModel.openChapterVerifyPopup() },
                  colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = textColor.copy(alpha = 0.12f),
                    contentColor = textColor
                  ),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("reader_verify_capture_button")
                ) {
                  Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Verify & Capture Chapter", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                  onClick = { viewModel.openBrowser(directChapterUrl!!) },
                  border = BorderStroke(1.dp, textColor.copy(alpha = 0.28f)),
                  colors = ButtonDefaults.outlinedButtonColors(contentColor = textColor),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("reader_open_web_fallback_button")
                ) {
                  Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Open in Ad-Free Web Reader", fontWeight = FontWeight.SemiBold)
                }
              }

              Spacer(modifier = Modifier.height(22.dp))
              Text(
                text = if (isSwitchingServer) "Switching comic server..." else "Or switch server for this comic:",
                style = MaterialTheme.typography.labelMedium,
                color = textColor.copy(alpha = 0.72f)
              )
              Spacer(modifier = Modifier.height(10.dp))
              val fallbackServers = listOf(
                OnlineSource.ASURA,
                OnlineSource.MANGAMELON,
                OnlineSource.WEEBCENTRAL,
                OnlineSource.MANGAPILL,
                OnlineSource.MANGADEX
              ).filterNot { it.code.equals(currentManga.sourceName, ignoreCase = true) }
              LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
              ) {
                items(fallbackServers) { server ->
                  GenreChip(
                    label = "${server.badge} ${server.displayName}",
                    isSelected = false,
                    onClick = {
                      if (!isSwitchingServer) {
                        viewModel.switchMangaServer(currentManga.id, server)
                      }
                    },
                    modifier = Modifier.testTag("reader_switch_server_${server.code.lowercase()}")
                  )
                }
              }
            }
          }

          IconButton(
            onClick = onBack,
            modifier = Modifier
              .align(Alignment.TopStart)
              .statusBarsPadding()
              .padding(start = 8.dp, top = 8.dp)
              .testTag("reader_error_back_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = textColor
            )
          }
        }
      }

      readerMode == ReaderMode.WEBTOON -> {
        WebtoonContinuousReader(
          chapter = currentChapter,
          manga = currentManga,
          pageUrls = activePageUrls,
          totalPages = effectiveTotalPages,
          restoreKey = restoreKey,
          targetRestorePage = currentPage,
          arePagesReady = arePagesReady,
          seekRequest = seekRequest,
          textColor = textColor,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang,
          isRefreshingChapterLinks = isRefreshingChapterLinks,
          pageRefreshGeneration = pageRefreshGeneration,
          onRequestChapterRefresh = { failedUrl -> viewModel.refreshChapterLinksIfNeeded(triggerUrl = failedUrl, manual = false) },
          onManualRefreshLinks = { viewModel.refreshChapterLinksIfNeeded(manual = true) },
          onLocalPageCorrupt = { localUrl -> viewModel.handleCorruptLocalPage(localUrl) },
          onTapCenter = { showControls = !showControls },
          onRestoreComplete = { restored -> viewModel.onReaderRestoreComplete(restored) },
          onPageVisible = { page -> viewModel.updateReaderPage(page) },
          onNextChapter = { viewModel.nextChapter() }
        )
      }

      readerMode == ReaderMode.MANGA_RTL -> {
        key(currentChapter.id, readerOpenToken, "RTL") {
          HorizontalPagerReader(
            chapter = currentChapter,
            manga = currentManga,
            pageUrls = activePageUrls,
            totalPages = effectiveTotalPages,
            reverseLayout = true,
            restoreKey = restoreKey,
            targetRestorePage = currentPage,
            arePagesReady = arePagesReady,
            seekRequest = seekRequest,
            transitionStyle = transitionStyle,
            isTranslationActive = isTranslationActive,
            targetLang = targetLang,
            textColor = textColor,
            isRefreshingChapterLinks = isRefreshingChapterLinks,
            pageRefreshGeneration = pageRefreshGeneration,
            onRequestChapterRefresh = { failedUrl -> viewModel.refreshChapterLinksIfNeeded(triggerUrl = failedUrl, manual = false) },
            onManualRefreshLinks = { viewModel.refreshChapterLinksIfNeeded(manual = true) },
            onLocalPageCorrupt = { localUrl -> viewModel.handleCorruptLocalPage(localUrl) },
            onTapCenter = { showControls = !showControls },
            onRestoreComplete = { restored -> viewModel.onReaderRestoreComplete(restored) },
            onPageChanged = { page -> viewModel.updateReaderPage(page + 1) },
            onBoundaryPrevChapter = { viewModel.prevChapter() },
            onBoundaryNextChapter = { viewModel.nextChapter() }
          )
        }
      }

      readerMode == ReaderMode.COMIC_LTR -> {
        key(currentChapter.id, readerOpenToken, "LTR") {
          HorizontalPagerReader(
            chapter = currentChapter,
            manga = currentManga,
            pageUrls = activePageUrls,
            totalPages = effectiveTotalPages,
            reverseLayout = false,
            restoreKey = restoreKey,
            targetRestorePage = currentPage,
            arePagesReady = arePagesReady,
            seekRequest = seekRequest,
            transitionStyle = transitionStyle,
            isTranslationActive = isTranslationActive,
            targetLang = targetLang,
            textColor = textColor,
            isRefreshingChapterLinks = isRefreshingChapterLinks,
            pageRefreshGeneration = pageRefreshGeneration,
            onRequestChapterRefresh = { failedUrl -> viewModel.refreshChapterLinksIfNeeded(triggerUrl = failedUrl, manual = false) },
            onManualRefreshLinks = { viewModel.refreshChapterLinksIfNeeded(manual = true) },
            onLocalPageCorrupt = { localUrl -> viewModel.handleCorruptLocalPage(localUrl) },
            onTapCenter = { showControls = !showControls },
            onRestoreComplete = { restored -> viewModel.onReaderRestoreComplete(restored) },
            onPageChanged = { page -> viewModel.updateReaderPage(page + 1) },
            onBoundaryPrevChapter = { viewModel.prevChapter() },
            onBoundaryNextChapter = { viewModel.nextChapter() }
          )
        }
      }
    }

    // Screen brightness dimming overlay
    if (brightness < 1.0f) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 1.0f - brightness))
      )
    }

    // Top Bar (Back, Manga & Chapter title, Voice Toggle, Translate Toggle, Settings)
    AnimatedVisibility(
      visible = showControls && !isPageErrorState,
      enter = fadeIn() + slideInVertically { -it },
      exit = fadeOut() + slideOutVertically { -it },
      modifier = Modifier.align(Alignment.TopCenter)
    ) {
      ReaderTopBar(
        mangaTitle = currentManga.title,
        chapterTitle = currentChapter.title,
        isTranslationActive = isTranslationActive,
        targetLang = targetLang,
        isVoiceReaderActive = voiceState.isActive,
        isVoiceReaderPlaying = voiceState.isPlaying,
        onToggleVoiceReader = {
          if (!voiceState.isActive) {
            showControls = false
            hasAutoHiddenOnce = true
          }
          viewModel.toggleVoiceReaderFromCurrentPage()
        },
        onToggleTranslation = { viewModel.toggleTranslationOverlay() },
        onOpenLanguagePicker = { showSettingsSheet = true },
        onBack = onBack,
        onOpenSettings = { showSettingsSheet = true }
      )
    }

    // Floating Voice Reader Caption & Mini-Player Dock
    val captionBottomOffset by animateDpAsState(
      targetValue = if (showControls) 144.dp else 14.dp,
      label = "voice_caption_offset"
    )
    AnimatedVisibility(
      visible = voiceState.isActive,
      enter = fadeIn() + slideInVertically { it / 2 },
      exit = fadeOut() + slideOutVertically { it / 2 },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = captionBottomOffset)
    ) {
      VoiceCaptionMiniPlayer(
        state = voiceState,
        onPrevLine = { viewModel.voicePrevLine() },
        onTogglePlayPause = { viewModel.voiceTogglePlayPause() },
        onNextLine = { viewModel.voiceNextLine() },
        onStop = { viewModel.voiceStop() },
        onOpenSettings = {
          viewModel.ensureVoiceTtsInitialized()
          showVoiceSheet = true
        },
        onRetry = { viewModel.voiceRetry() },
        onSwitchToAndroidTts = { viewModel.voiceSelectEngineMode(VoiceEngineMode.ANDROID_TTS) },
        onSwitchToOfflineOcr = { viewModel.voiceSelectDialogueSource(DialogueSourceMode.OFFLINE_OCR) }
      )
    }

    // Bottom Bar (Page slider, Chapter nav, Turn buttons, Transition pill)
    AnimatedVisibility(
      visible = showControls && !isPageErrorState,
      enter = fadeIn() + slideInVertically { it },
      exit = fadeOut() + slideOutVertically { it },
      modifier = Modifier.align(Alignment.BottomCenter)
    ) {
      ReaderBottomBar(
        currentPage = currentPage.coerceIn(1, effectiveTotalPages),
        totalPages = effectiveTotalPages,
        readerMode = readerMode,
        transitionStyle = transitionStyle,
        onPageSeek = { page -> viewModel.seekReaderPage(page, saveImmediately = true) },
        onPrevPage = {
          if (currentPage > 1) {
            viewModel.seekReaderPage(currentPage - 1, saveImmediately = false)
          } else {
            viewModel.prevChapter()
          }
        },
        onNextPage = {
          if (currentPage < effectiveTotalPages) {
            viewModel.seekReaderPage(currentPage + 1, saveImmediately = false)
          } else {
            viewModel.nextChapter()
          }
        },
        onPrevChapter = { viewModel.prevChapter() },
        onNextChapter = { viewModel.nextChapter() },
        currentChapterNum = currentChapter.chapterNumber
      )
    }

    if (isLoadingChapters) {
      Box(
        modifier = Modifier
          .align(Alignment.Center)
          .clip(RoundedCornerShape(12.dp))
          .background(Color.Black.copy(alpha = 0.8f))
          .padding(horizontal = 16.dp, vertical = 10.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CookieGold)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Loading chapter list...", color = Color.White, fontSize = 12.sp)
        }
      }
    }

    if (!readerStatusMessage.isNullOrBlank()) {
      Snackbar(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .statusBarsPadding()
          .padding(top = 64.dp, start = 16.dp, end = 16.dp),
        containerColor = CookieSurfaceVariantDark,
        contentColor = Color.White,
        action = {
          TextButton(onClick = { viewModel.clearReaderStatusMessage() }) {
            Text("OK", color = CookieGold)
          }
        }
      ) {
        Text(readerStatusMessage!!, fontSize = 12.sp)
      }
    }
  }

  // Interactive chapter verification & capture popup
  activeChapterVerifyRequest?.let { verifyReq ->
    ChapterVerifyDialog(
      request = verifyReq,
      onCaptured = { req, pages, finalUrl -> viewModel.onChapterVerifyCaptured(req, pages, finalUrl) },
      onRetry = { viewModel.onChapterVerifyRetry() },
      onDismiss = { viewModel.dismissChapterVerifyPopup() }
    )
  }

  // Reader Settings & Translation Sheet
  if (showSettingsSheet) {
    ModalBottomSheet(
      onDismissRequest = { showSettingsSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = CookieSurfaceVariantDark
    ) {
      ReaderSettingsSheetContent(
        readerMode = readerMode,
        transitionStyle = transitionStyle,
        readerBg = readerBg,
        brightness = brightness,
        targetLang = targetLang,
        isTranslationActive = isTranslationActive,
        onModeSelect = { viewModel.setReaderMode(it) },
        onTransitionStyleSelect = { viewModel.setPageTransitionStyle(it) },
        onBgSelect = { viewModel.setReaderBackground(it) },
        onBrightnessChange = { viewModel.setReaderBrightness(it) },
        onTargetLangSelect = { viewModel.setTargetTranslationLang(it) },
        onToggleTranslation = { viewModel.toggleTranslationOverlay() },
        onOpenVoiceSettings = {
          showSettingsSheet = false
          viewModel.ensureVoiceTtsInitialized()
          showVoiceSheet = true
        },
        onClose = { showSettingsSheet = false }
      )
    }
  }

  // Voice Reader & Cast Settings Sheet
  if (showVoiceSheet) {
    ModalBottomSheet(
      onDismissRequest = { showVoiceSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = CookieSurfaceVariantDark
    ) {
      VoiceReaderSettingsSheetContent(
        state = voiceState,
        onSelectDialogueSource = { viewModel.voiceSelectDialogueSource(it) },
        onSelectEngineMode = { viewModel.voiceSelectEngineMode(it) },
        onSelectAndroidEngine = { viewModel.voiceSelectAndroidEngine(it) },
        onRefreshEngines = { viewModel.voiceRefreshEngines() },
        onOpenSystemTtsSettings = { AndroidTtsManager.openSystemTtsSettings(context) },
        onOpenInstallTtsData = { pkg -> AndroidTtsManager.openInstallTtsData(context, pkg) },
        onOpenExternalUrl = { url -> FreeVoiceProviders.openExternalUrl(context, url) },
        onUpdateCustomTts = { viewModel.voiceUpdateCustomTts(it) },
        onApplyCustomTtsPreset = { viewModel.voiceApplyCustomTtsPreset(it) },
        onTestCustomTts = { viewModel.voiceTestCustomTts() },
        onUpdateSettings = { viewModel.voiceUpdateSettings(it) },
        onAssignSpeakerVoice = { key, name, aiVoice, androidVoice, customVoice, pitch, rate ->
          viewModel.voiceAssignSpeaker(key, name, aiVoice, androidVoice, customVoice, pitch, rate)
        },
        onResetSpeakerOverride = { viewModel.voiceResetSpeaker(it) },
        onPreviewAndroidVoice = { voiceName, pitch, rate, speakerName ->
          viewModel.voicePreviewAndroid(voiceName, pitch, rate, speakerName)
        },
        onPreviewCustomVoice = { voiceName, rate, speakerName ->
          viewModel.voicePreviewCustom(voiceName, rate, speakerName)
        },
        onClose = { showVoiceSheet = false }
      )
    }
  }
}

@Composable
private fun ImmersiveSystemBarsEffect(
  barsVisible: Boolean,
  isLightBackground: Boolean
) {
  val view = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val window = remember(view) { view.context.findActivity()?.window } ?: return
  val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }

  DisposableEffect(window, view) {
    val previousStatusColor = window.statusBarColor
    val previousNavColor = window.navigationBarColor
    val previousLightStatus = controller.isAppearanceLightStatusBars
    val previousLightNav = controller.isAppearanceLightNavigationBars
    val previousBehavior = controller.systemBarsBehavior
    val previousCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes.layoutInDisplayCutoutMode
    } else 0

    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.statusBarColor = Color.Transparent.toArgb()
    window.navigationBarColor = Color.Transparent.toArgb()
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val params = window.attributes
      params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      window.attributes = params
    }

    onDispose {
      controller.show(WindowInsetsCompat.Type.systemBars())
      controller.systemBarsBehavior = previousBehavior
      controller.isAppearanceLightStatusBars = previousLightStatus
      controller.isAppearanceLightNavigationBars = previousLightNav
      window.statusBarColor = previousStatusColor
      window.navigationBarColor = previousNavColor
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val params = window.attributes
        params.layoutInDisplayCutoutMode = previousCutoutMode
        window.attributes = params
      }
    }
  }

  LaunchedEffect(window, view, barsVisible, isLightBackground) {
    val useDarkIcons = isLightBackground && !barsVisible
    controller.isAppearanceLightStatusBars = useDarkIcons
    controller.isAppearanceLightNavigationBars = useDarkIcons
    if (barsVisible) {
      controller.show(WindowInsetsCompat.Type.systemBars())
    } else {
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  DisposableEffect(lifecycleOwner, barsVisible) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME && !barsVisible) {
        controller.hide(WindowInsetsCompat.Type.systemBars())
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

@Composable
private fun WebtoonContinuousReader(
  chapter: ChapterEntity,
  manga: MangaEntity,
  pageUrls: List<String>,
  totalPages: Int,
  restoreKey: String,
  targetRestorePage: Int,
  arePagesReady: Boolean,
  seekRequest: ReaderSeekRequest?,
  textColor: Color,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  isRefreshingChapterLinks: Boolean,
  pageRefreshGeneration: Int,
  onRequestChapterRefresh: (String) -> Unit,
  onManualRefreshLinks: () -> Unit,
  onLocalPageCorrupt: (String) -> Unit,
  onTapCenter: () -> Unit,
  onRestoreComplete: (Int) -> Unit,
  onPageVisible: (Int) -> Unit,
  onNextChapter: () -> Unit
) {
  val listState = rememberLazyListState()
  var hasRestored by remember(restoreKey) { mutableStateOf(false) }
  var isProgrammaticSeeking by remember(restoreKey) { mutableStateOf(false) }
  var lastHandledSeekToken by remember(restoreKey) { mutableStateOf(-1L) }

  // Restore saved page exactly once after chapter pages finish loading
  LaunchedEffect(restoreKey, arePagesReady, totalPages) {
    if (!arePagesReady || hasRestored) return@LaunchedEffect
    val safeTotal = totalPages.coerceAtLeast(1)
    val clamped = ReaderProgressHelper.clampPage(targetRestorePage, safeTotal)
    val targetIndex = ReaderProgressHelper.pageToWebtoonIndex(clamped, safeTotal, hasBubbleAnchor = false)
    isProgrammaticSeeking = true
    try {
      listState.scrollToItem(targetIndex)
    } finally {
      isProgrammaticSeeking = false
      hasRestored = true
      onRestoreComplete(clamped)
    }
  }

  // Handle explicit programmatic seeks (slider release, Prev/Next Page, Voice Reader auto-turn/bubble)
  LaunchedEffect(seekRequest?.token, arePagesReady, hasRestored, totalPages) {
    val req = seekRequest ?: return@LaunchedEffect
    if (!arePagesReady || !hasRestored || req.token == lastHandledSeekToken) return@LaunchedEffect
    lastHandledSeekToken = req.token
    val safeTotal = totalPages.coerceAtLeast(1)
    val clamped = ReaderProgressHelper.clampPage(req.page, safeTotal)
    val hasAnchor = req.scrollFractionY != null
    val targetIndex = ReaderProgressHelper.pageToWebtoonIndex(clamped, safeTotal, hasBubbleAnchor = hasAnchor)

    isProgrammaticSeeking = true
    try {
      val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
      val scrollOffset = if (req.scrollFractionY != null && visibleItem != null) {
        (visibleItem.size * req.scrollFractionY.coerceIn(0f, 0.85f)).toInt()
      } else {
        0
      }
      val distance = abs(listState.firstVisibleItemIndex - targetIndex)
      if (distance <= 3) {
        listState.animateScrollToItem(targetIndex, scrollOffset)
      } else {
        listState.scrollToItem(targetIndex, scrollOffset)
      }
    } finally {
      isProgrammaticSeeking = false
    }
  }

  // Report passive user scrolling only after initial restoration completes
  LaunchedEffect(listState, totalPages, restoreKey, arePagesReady) {
    snapshotFlow { listState.firstVisibleItemIndex }
      .distinctUntilChanged()
      .collect { index ->
        if (hasRestored && !isProgrammaticSeeking && arePagesReady) {
          val page = ReaderProgressHelper.webtoonIndexToPage(index, totalPages)
          onPageVisible(page)
        }
      }
  }

  LazyColumn(
    state = listState,
    modifier = Modifier
      .fillMaxSize()
      .pointerInput(Unit) {
        detectTapGestures(onTap = { onTapCenter() })
      },
    contentPadding = PaddingValues(top = 0.dp, bottom = 120.dp)
  ) {
    // Chapter Title Banner (index 0)
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .background(CookieGold.copy(alpha = 0.2f))
              .padding(horizontal = 8.dp, vertical = 3.dp)
          ) {
            Text(
              text = if (pageUrls.isNotEmpty()) "AD-FREE LIVE STREAM • ${manga.sourceName}" else "AD-FREE IMMERSIVE WEBTOON",
              color = CookieGold,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
          }
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = manga.title,
            style = MaterialTheme.typography.titleLarge,
            color = textColor,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
          )
          Text(
            text = chapter.title,
            style = MaterialTheme.typography.bodyMedium,
            color = CookieGold,
            textAlign = TextAlign.Center
          )
        }
      }
    }

    // Streamed Live Web Comic Pages OR Local Offline Panels (page p -> index p)
    if (pageUrls.isNotEmpty()) {
      items(
        count = pageUrls.size,
        key = { idx -> "${pageUrls[idx]}#$idx" }
      ) { pageIndex ->
        val pageNum = pageIndex + 1
        LiveWebComicPageItem(
          imageUrl = pageUrls[pageIndex],
          pageNum = pageNum,
          totalPageCount = pageUrls.size,
          isWebtoonMode = true,
          manga = manga,
          chapter = chapter,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang,
          isRefreshingChapterLinks = isRefreshingChapterLinks,
          refreshGeneration = pageRefreshGeneration,
          onRequestChapterRefresh = onRequestChapterRefresh,
          onManualRefreshLinks = onManualRefreshLinks,
          onLocalPageCorrupt = onLocalPageCorrupt
        )
      }
    } else {
      items(totalPages) { pageIndex ->
        val pageNum = pageIndex + 1
        MangaPanelItem(
          pageNum = pageNum,
          totalPageCount = totalPages,
          manga = manga,
          chapter = chapter,
          textColor = textColor,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang
        )
      }
    }

    // Chapter End Banner
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(24.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CookieSurfaceVariantDark)
            .padding(20.dp)
        ) {
          Text(
            text = "End of ${chapter.title}",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Progress saved automatically to your KuroManga Library",
            style = MaterialTheme.typography.bodySmall,
            color = EmeraldGreen
          )
          Spacer(modifier = Modifier.height(14.dp))
          Button(
            onClick = onNextChapter,
            colors = ButtonDefaults.buttonColors(
              containerColor = CookieGold,
              contentColor = Color.Black
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.testTag("reader_next_chapter_cta")
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Read Next Chapter", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
private fun HorizontalPagerReader(
  chapter: ChapterEntity,
  manga: MangaEntity,
  pageUrls: List<String>,
  totalPages: Int,
  reverseLayout: Boolean,
  restoreKey: String,
  targetRestorePage: Int,
  arePagesReady: Boolean,
  seekRequest: ReaderSeekRequest?,
  transitionStyle: PageTransitionStyle,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  textColor: Color,
  isRefreshingChapterLinks: Boolean,
  pageRefreshGeneration: Int,
  onRequestChapterRefresh: (String) -> Unit,
  onManualRefreshLinks: () -> Unit,
  onLocalPageCorrupt: (String) -> Unit,
  onTapCenter: () -> Unit,
  onRestoreComplete: (Int) -> Unit,
  onPageChanged: (Int) -> Unit,
  onBoundaryPrevChapter: () -> Unit,
  onBoundaryNextChapter: () -> Unit
) {
  val safeCount = totalPages.coerceAtLeast(1)
  val pagerState = rememberPagerState(
    initialPage = (ReaderProgressHelper.clampPage(targetRestorePage, safeCount) - 1),
    pageCount = { safeCount }
  )

  val density = LocalDensity.current.density
  val coroutineScope = rememberCoroutineScope()
  var hasRestored by remember(restoreKey) { mutableStateOf(false) }
  var isProgrammaticSeeking by remember(restoreKey) { mutableStateOf(false) }
  var lastHandledSeekToken by remember(restoreKey) { mutableStateOf(-1L) }
  var erroredPages by remember(restoreKey) { mutableStateOf<Set<Int>>(emptySet()) }

  // Restore saved page once pages are ready
  LaunchedEffect(restoreKey, arePagesReady, safeCount) {
    if (!arePagesReady || hasRestored) return@LaunchedEffect
    val clamped = ReaderProgressHelper.clampPage(targetRestorePage, safeCount)
    isProgrammaticSeeking = true
    try {
      pagerState.scrollToPage(clamped - 1)
    } finally {
      isProgrammaticSeeking = false
      hasRestored = true
      onRestoreComplete(clamped)
    }
  }

  // Handle explicit programmatic seeks without fighting user swipes
  LaunchedEffect(seekRequest?.token, arePagesReady, hasRestored, safeCount) {
    val req = seekRequest ?: return@LaunchedEffect
    if (!arePagesReady || !hasRestored || req.token == lastHandledSeekToken) return@LaunchedEffect
    lastHandledSeekToken = req.token
    val targetIdx = ReaderProgressHelper.clampPage(req.page, safeCount) - 1
    if (pagerState.currentPage == targetIdx) return@LaunchedEffect
    isProgrammaticSeeking = true
    try {
      if (abs(pagerState.currentPage - targetIdx) <= 2) {
        pagerState.animateScrollToPage(targetIdx)
      } else {
        pagerState.scrollToPage(targetIdx)
      }
    } finally {
      isProgrammaticSeeking = false
    }
  }

  // Emit passive page change only when a swipe settles after restoration
  LaunchedEffect(pagerState, restoreKey, arePagesReady) {
    snapshotFlow { pagerState.settledPage }
      .distinctUntilChanged()
      .collect { settled ->
        if (hasRestored && !isProgrammaticSeeking && arePagesReady) {
          onPageChanged(settled)
        }
      }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    HorizontalPager(
      state = pagerState,
      reverseLayout = reverseLayout,
      modifier = Modifier.fillMaxSize()
    ) { pageIndex ->
      val pageOffsetFraction = (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction

      Box(
        modifier = Modifier
          .fillMaxSize()
          .smoothPageTransition(
            pageOffsetFraction = pageOffsetFraction,
            style = transitionStyle,
            density = density
          ),
        contentAlignment = Alignment.Center
      ) {
        if (pageUrls.isNotEmpty() && pageIndex < pageUrls.size) {
          LiveWebComicPageItem(
            imageUrl = pageUrls[pageIndex],
            pageNum = pageIndex + 1,
            totalPageCount = pageUrls.size,
            isWebtoonMode = false,
            manga = manga,
            chapter = chapter,
            isTranslationActive = isTranslationActive,
            targetLang = targetLang,
            isRefreshingChapterLinks = isRefreshingChapterLinks,
            refreshGeneration = pageRefreshGeneration,
            onRequestChapterRefresh = onRequestChapterRefresh,
            onManualRefreshLinks = onManualRefreshLinks,
            onLocalPageCorrupt = onLocalPageCorrupt,
            onErrorStateChanged = { isErrored ->
              erroredPages = if (isErrored) erroredPages + pageIndex else erroredPages - pageIndex
            }
          )
        } else {
          MangaPanelItem(
            pageNum = pageIndex + 1,
            totalPageCount = safeCount,
            manga = manga,
            chapter = chapter,
            textColor = textColor,
            isTranslationActive = isTranslationActive,
            targetLang = targetLang
          )
        }
      }
    }

    // Tap Gesture Zones: pause overlay when current page shows Retry/Refresh buttons so taps reach them
    if (pagerState.currentPage !in erroredPages) {
      Row(modifier = Modifier.fillMaxSize()) {
        Box(
          modifier = Modifier
            .weight(0.25f)
            .fillMaxHeight()
            .pointerInput(reverseLayout, safeCount) {
              detectTapGestures(
                onTap = {
                  coroutineScope.launch {
                    val target = if (!reverseLayout) pagerState.currentPage - 1 else pagerState.currentPage + 1
                    if (target in 0 until safeCount) {
                      pagerState.animateScrollToPage(target)
                    } else if (!reverseLayout && target < 0) {
                      onBoundaryPrevChapter()
                    } else if (reverseLayout && target >= safeCount) {
                      onBoundaryNextChapter()
                    }
                  }
                }
              )
            }
        )

        Box(
          modifier = Modifier
            .weight(0.5f)
            .fillMaxHeight()
            .pointerInput(Unit) {
              detectTapGestures(onTap = { onTapCenter() })
            }
        )

        Box(
          modifier = Modifier
            .weight(0.25f)
            .fillMaxHeight()
            .pointerInput(reverseLayout, safeCount) {
              detectTapGestures(
                onTap = {
                  coroutineScope.launch {
                    val target = if (!reverseLayout) pagerState.currentPage + 1 else pagerState.currentPage - 1
                    if (target in 0 until safeCount) {
                      pagerState.animateScrollToPage(target)
                    } else if (!reverseLayout && target >= safeCount) {
                      onBoundaryNextChapter()
                    } else if (reverseLayout && target < 0) {
                      onBoundaryPrevChapter()
                    }
                  }
                }
              )
            }
        )
      }
    }
  }
}
