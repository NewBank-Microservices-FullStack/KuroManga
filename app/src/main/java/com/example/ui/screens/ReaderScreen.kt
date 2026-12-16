package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ChapterEntity
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.data.model.PageTransitionStyle
import com.example.data.model.ReaderBackground
import com.example.data.model.ReaderMode
import com.example.data.model.TargetLanguage
import com.example.ui.MangaViewModel
import com.example.ui.components.GenreChip
import com.example.ui.screens.reader.LiveWebComicPageItem
import com.example.ui.screens.reader.MangaPanelItem
import com.example.ui.screens.reader.ReaderBottomBar
import com.example.ui.screens.reader.ReaderSettingsSheetContent
import com.example.ui.screens.reader.ReaderTopBar
import com.example.ui.screens.reader.smoothPageTransition
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.ReaderAmoledBg
import com.example.ui.theme.ReaderLightBg
import com.example.ui.theme.ReaderSepiaBg
import com.example.ui.theme.ReaderSlateBg
import kotlinx.coroutines.launch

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
  val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
  val readerBg by viewModel.readerBackground.collectAsStateWithLifecycle()
  val brightness by viewModel.readerBrightness.collectAsStateWithLifecycle()
  val transitionStyle by viewModel.pageTransitionStyle.collectAsStateWithLifecycle()
  val targetLang by viewModel.targetTranslationLang.collectAsStateWithLifecycle()
  val isTranslationActive by viewModel.isTranslationOverlayActive.collectAsStateWithLifecycle()
  val activePageUrls by viewModel.activeChapterPages.collectAsStateWithLifecycle()
  val isLoadingPages by viewModel.isLoadingPages.collectAsStateWithLifecycle()
  val isLoadingChapters by viewModel.isLoadingChapters.collectAsStateWithLifecycle()
  val readerPageError by viewModel.readerPageError.collectAsStateWithLifecycle()
  val readerStatusMessage by viewModel.readerStatusMessage.collectAsStateWithLifecycle()
  val isSwitchingServer by viewModel.isSwitchingServer.collectAsStateWithLifecycle()

  var showControls by remember { mutableStateOf(true) }
  var showSettingsSheet by remember { mutableStateOf(false) }

  if (manga == null || chapter == null) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(ReaderAmoledBg),
      contentAlignment = Alignment.Center
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = CookieGold, strokeWidth = 3.dp)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "Opening KuroManga reader...",
          color = Color.White.copy(alpha = 0.8f),
          fontSize = 13.sp
        )
      }
    }
    return
  }

  val currentManga = manga!!
  val currentChapter = chapter!!
  val isOnlineChapter = !currentChapter.sourceUrl.isNullOrBlank() || !currentChapter.pageUrlsJson.isNullOrBlank()
  val effectiveTotalPages = if (activePageUrls.isNotEmpty()) activePageUrls.size else currentChapter.pageCount.coerceAtLeast(1)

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

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(backgroundColor)
      .testTag("reader_screen")
  ) {
    when {
      isOnlineChapter && isLoadingPages && activePageUrls.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { showControls = !showControls }) },
          contentAlignment = Alignment.Center
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = CookieGold, strokeWidth = 3.dp)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
              text = "Streaming pages from ${currentManga.sourceName}...",
              color = Color.White,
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

      isOnlineChapter && !isLoadingPages && activePageUrls.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
          contentAlignment = Alignment.Center
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
          ) {
            Text(
              text = "Could Not Stream Chapter Pages",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = readerPageError
                ?: "The source took too long or temporarily timed out. Tap below to re-fetch from primary and backup sources.",
              style = MaterialTheme.typography.bodySmall,
              color = Color.White.copy(alpha = 0.78f),
              textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Button(
              onClick = { viewModel.retryLoadActiveChapterPages() },
              colors = ButtonDefaults.buttonColors(
                containerColor = CookieGold,
                contentColor = Color.Black
              ),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.testTag("reader_retry_pages_button")
            ) {
              Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Retry Fetch Pages", fontWeight = FontWeight.Bold)
            }
            val directChapterUrl = currentChapter.sourceUrl
            if (!directChapterUrl.isNullOrBlank() && directChapterUrl.startsWith("http")) {
              Spacer(modifier = Modifier.height(10.dp))
              OutlinedButton(
                onClick = { viewModel.openBrowser(directChapterUrl) },
                border = BorderStroke(1.dp, CookieGold.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CookieGold),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("reader_open_web_fallback_button")
              ) {
                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open in Ad-Free Web Reader", fontWeight = FontWeight.SemiBold)
              }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
              text = if (isSwitchingServer) "Switching comic server..." else "Or switch server for this comic:",
              style = MaterialTheme.typography.labelMedium,
              color = Color.White.copy(alpha = 0.75f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            val fallbackServers = listOf(
              OnlineSource.ASURA,
              OnlineSource.MANGAMELON,
              OnlineSource.WEEBCENTRAL,
              OnlineSource.MANGAPILL,
              OnlineSource.MANGADEX
            ).filterNot { it.code.equals(currentManga.sourceName, ignoreCase = true) }
            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              contentPadding = PaddingValues(horizontal = 8.dp)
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
      }

      readerMode == ReaderMode.WEBTOON -> {
        WebtoonContinuousReader(
          chapter = currentChapter,
          manga = currentManga,
          pageUrls = activePageUrls,
          totalPages = effectiveTotalPages,
          textColor = textColor,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang,
          onTapCenter = { showControls = !showControls },
          onPageVisible = { page -> viewModel.updateReaderPage(page) },
          onNextChapter = { viewModel.nextChapter() }
        )
      }

      readerMode == ReaderMode.MANGA_RTL -> {
        HorizontalPagerReader(
          chapter = currentChapter,
          manga = currentManga,
          pageUrls = activePageUrls,
          totalPages = effectiveTotalPages,
          reverseLayout = true,
          initialPage = currentPage - 1,
          transitionStyle = transitionStyle,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang,
          textColor = textColor,
          onTapCenter = { showControls = !showControls },
          onPageChanged = { page -> viewModel.updateReaderPage(page + 1) },
          onBoundaryPrevChapter = { viewModel.prevChapter() },
          onBoundaryNextChapter = { viewModel.nextChapter() }
        )
      }

      readerMode == ReaderMode.COMIC_LTR -> {
        HorizontalPagerReader(
          chapter = currentChapter,
          manga = currentManga,
          pageUrls = activePageUrls,
          totalPages = effectiveTotalPages,
          reverseLayout = false,
          initialPage = currentPage - 1,
          transitionStyle = transitionStyle,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang,
          textColor = textColor,
          onTapCenter = { showControls = !showControls },
          onPageChanged = { page -> viewModel.updateReaderPage(page + 1) },
          onBoundaryPrevChapter = { viewModel.prevChapter() },
          onBoundaryNextChapter = { viewModel.nextChapter() }
        )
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

    // Top Bar (Back, Manga & Chapter title, In-comic Translate Toggle, Settings)
    AnimatedVisibility(
      visible = showControls,
      enter = fadeIn() + slideInVertically { -it },
      exit = fadeOut() + slideOutVertically { -it },
      modifier = Modifier.align(Alignment.TopCenter)
    ) {
      ReaderTopBar(
        mangaTitle = currentManga.title,
        chapterTitle = currentChapter.title,
        isTranslationActive = isTranslationActive,
        targetLang = targetLang,
        onToggleTranslation = { viewModel.toggleTranslationOverlay() },
        onOpenLanguagePicker = { showSettingsSheet = true },
        onBack = onBack,
        onOpenSettings = { showSettingsSheet = true }
      )
    }

    // Bottom Bar (Page slider, Chapter nav, Turn buttons, Transition pill)
    AnimatedVisibility(
      visible = showControls,
      enter = fadeIn() + slideInVertically { it },
      exit = fadeOut() + slideOutVertically { it },
      modifier = Modifier.align(Alignment.BottomCenter)
    ) {
      ReaderBottomBar(
        currentPage = currentPage.coerceIn(1, effectiveTotalPages),
        totalPages = effectiveTotalPages,
        readerMode = readerMode,
        transitionStyle = transitionStyle,
        onPageSeek = { page -> viewModel.updateReaderPage(page) },
        onPrevPage = {
          if (currentPage > 1) {
            viewModel.updateReaderPage(currentPage - 1)
          } else {
            viewModel.prevChapter()
          }
        },
        onNextPage = {
          if (currentPage < effectiveTotalPages) {
            viewModel.updateReaderPage(currentPage + 1)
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
          .padding(top = 80.dp, start = 16.dp, end = 16.dp),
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
        onClose = { showSettingsSheet = false }
      )
    }
  }
}

@Composable
private fun WebtoonContinuousReader(
  chapter: ChapterEntity,
  manga: MangaEntity,
  pageUrls: List<String>,
  totalPages: Int,
  textColor: Color,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  onTapCenter: () -> Unit,
  onPageVisible: (Int) -> Unit,
  onNextChapter: () -> Unit
) {
  val listState = rememberLazyListState()

  LaunchedEffect(chapter.id) {
    listState.scrollToItem(0)
  }

  LaunchedEffect(listState, totalPages) {
    snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
      val page = index.coerceIn(1, totalPages)
      onPageVisible(page)
    }
  }

  LazyColumn(
    state = listState,
    modifier = Modifier
      .fillMaxSize()
      .pointerInput(Unit) {
        detectTapGestures(onTap = { onTapCenter() })
      },
    contentPadding = PaddingValues(top = 40.dp, bottom = 130.dp)
  ) {
    // Chapter Title Banner
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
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

    // Streamed Live Web Comic Pages OR Local Offline Panels
    if (pageUrls.isNotEmpty()) {
      items(pageUrls.size) { pageIndex ->
        val pageNum = pageIndex + 1
        LiveWebComicPageItem(
          imageUrl = pageUrls[pageIndex],
          pageNum = pageNum,
          totalPageCount = pageUrls.size,
          isWebtoonMode = true,
          manga = manga,
          chapter = chapter,
          isTranslationActive = isTranslationActive,
          targetLang = targetLang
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
  initialPage: Int,
  transitionStyle: PageTransitionStyle,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  textColor: Color,
  onTapCenter: () -> Unit,
  onPageChanged: (Int) -> Unit,
  onBoundaryPrevChapter: () -> Unit,
  onBoundaryNextChapter: () -> Unit
) {
  val safeCount = totalPages.coerceAtLeast(1)
  val pagerState = rememberPagerState(
    initialPage = initialPage.coerceIn(0, safeCount - 1),
    pageCount = { safeCount }
  )

  val density = LocalDensity.current.density
  val coroutineScope = rememberCoroutineScope()

  LaunchedEffect(chapter.id, initialPage, safeCount) {
    val target = initialPage.coerceIn(0, safeCount - 1)
    if (pagerState.currentPage != target) {
      pagerState.animateScrollToPage(target)
    }
  }

  LaunchedEffect(pagerState) {
    snapshotFlow { pagerState.currentPage }.collect { page ->
      onPageChanged(page)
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
          )
          .padding(horizontal = 6.dp, vertical = 56.dp),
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
            targetLang = targetLang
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

    // Tap Gesture Zones: Left 25% (flip prev / prev ch), Center 50% (HUD), Right 25% (flip next / next ch)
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
