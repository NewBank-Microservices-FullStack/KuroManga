package com.example.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.PageTransitionStyle
import com.example.data.model.ReaderBackground
import com.example.data.model.ReaderMode
import com.example.data.model.ReaderProgressHelper
import com.example.data.model.TargetLanguage
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ReaderSepiaBg
import com.example.ui.theme.ReaderSlateBg
import com.example.ui.theme.ReaderLightBg

@Composable
fun ReaderTopBar(
  mangaTitle: String,
  chapterTitle: String,
  isTranslationActive: Boolean,
  targetLang: TargetLanguage,
  isVoiceReaderActive: Boolean = false,
  isVoiceReaderPlaying: Boolean = false,
  onToggleVoiceReader: () -> Unit = {},
  onToggleTranslation: () -> Unit,
  onOpenLanguagePicker: () -> Unit,
  onBack: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier
) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .background(
        Brush.verticalGradient(
          listOf(Color.Black.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.0f))
        )
      )
      .statusBarsPadding()
      .padding(horizontal = 8.dp, vertical = 6.dp)
      .testTag("reader_top_bar")
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier
          .clip(CircleShape)
          .background(Color.Black.copy(alpha = 0.65f))
          .testTag("reader_back_button")
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Back",
          tint = Color.White
        )
      }

      Column(
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Text(
          text = mangaTitle,
          style = MaterialTheme.typography.titleSmall,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center
        )
        Text(
          text = chapterTitle,
          style = MaterialTheme.typography.labelSmall,
          color = CookieGold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        // Voice Reader Toggle Button
        IconButton(
          onClick = onToggleVoiceReader,
          modifier = Modifier
            .clip(CircleShape)
            .background(
              if (isVoiceReaderActive) CookieGold else Color.Black.copy(alpha = 0.65f)
            )
            .testTag("reader_voice_toggle_button")
        ) {
          Icon(
            imageVector = if (isVoiceReaderPlaying) Icons.Default.GraphicEq else Icons.Default.RecordVoiceOver,
            contentDescription = stringResource(R.string.voice_reader_toggle_cd),
            tint = if (isVoiceReaderActive) Color.Black else CookieGold,
            modifier = Modifier.size(20.dp)
          )
        }

        Spacer(modifier = Modifier.width(4.dp))

        // Translation Button with Live Language Pill (minimum 48dp touch target)
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(20.dp))
            .background(
              if (isTranslationActive) NeonViolet
              else Color.Black.copy(alpha = 0.65f)
            )
            .border(
              width = 1.dp,
              color = if (isTranslationActive) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.2f),
              shape = RoundedCornerShape(20.dp)
            )
            .clickable { onToggleTranslation() }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("reader_translate_toggle_button"),
          contentAlignment = Alignment.Center
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Translate,
              contentDescription = "Translate Comic",
              tint = if (isTranslationActive) Color.White else CookieGold,
              modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = targetLang.code,
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.65f))
            .testTag("reader_settings_button")
        ) {
          Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = "Reader Settings",
            tint = Color.White
          )
        }
      }
    }
  }
}

@Composable
fun ReaderBottomBar(
  currentPage: Int,
  totalPages: Int,
  readerMode: ReaderMode,
  transitionStyle: PageTransitionStyle,
  onPageSeek: (Int) -> Unit,
  onPrevPage: () -> Unit,
  onNextPage: () -> Unit,
  onPrevChapter: () -> Unit,
  onNextChapter: () -> Unit,
  currentChapterNum: Float,
  isAutoScrollEnabled: Boolean = false,
  isAutoScrollPlaying: Boolean = false,
  autoScrollSpeed: Float = AutoScrollConfig.DEFAULT_SPEED,
  onToggleAutoScroll: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val safeTotal = totalPages.coerceAtLeast(1)
  val clampedCurrent = currentPage.coerceIn(1, safeTotal)
  var isDragging by remember(safeTotal) { mutableStateOf(false) }
  var dragValue by remember(safeTotal) { mutableFloatStateOf(clampedCurrent.toFloat()) }

  val effectiveSliderValue = if (isDragging) {
    dragValue.coerceIn(1f, safeTotal.toFloat())
  } else {
    clampedCurrent.toFloat()
  }
  val displayPage = ReaderProgressHelper.sliderValueToPage(effectiveSliderValue, safeTotal)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .background(
        Brush.verticalGradient(
          listOf(Color.Black.copy(alpha = 0.0f), Color.Black.copy(alpha = 0.96f))
        )
      )
      .navigationBarsPadding()
      .padding(horizontal = 16.dp, vertical = 10.dp)
      .testTag("reader_bottom_bar"),
    contentAlignment = Alignment.Center
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 600.dp)
    ) {
      // Status header: current page & transition pill
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Page $displayPage / $safeTotal",
          color = CookieGold,
          style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum"
          ),
          modifier = Modifier.testTag("reader_page_counter")
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (readerMode != ReaderMode.WEBTOON) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(NeonViolet.copy(alpha = 0.25f))
                .border(1.dp, NeonViolet.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
              Text(
                text = transitionStyle.displayName,
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
          }

          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(16.dp))
              .background(
                if (isAutoScrollEnabled) CookieGold else Color.White.copy(alpha = 0.14f)
              )
              .border(
                width = 1.dp,
                color = if (isAutoScrollEnabled) CookieGold else Color.White.copy(alpha = 0.25f),
                shape = RoundedCornerShape(16.dp)
              )
              .clickable { onToggleAutoScroll() }
              .padding(horizontal = 10.dp, vertical = 5.dp)
              .testTag("reader_auto_scroll_toggle_button"),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = when {
                isAutoScrollEnabled && isAutoScrollPlaying -> Icons.Rounded.Pause
                isAutoScrollEnabled -> Icons.Rounded.PlayArrow
                else -> Icons.Rounded.SlowMotionVideo
              },
              contentDescription = stringResource(R.string.auto_scroll_toggle_cd),
              tint = if (isAutoScrollEnabled) Color.Black else CookieGold,
              modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (isAutoScrollEnabled) {
                AutoScrollConfig.formatSpeedLabel(autoScrollSpeed)
              } else {
                stringResource(R.string.auto_scroll_label)
              },
              color = if (isAutoScrollEnabled) Color.Black else Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }

      Slider(
        value = effectiveSliderValue,
        enabled = safeTotal > 1,
        onValueChange = { raw ->
          isDragging = true
          dragValue = raw
        },
        onValueChangeFinished = {
          val targetPage = ReaderProgressHelper.sliderValueToPage(dragValue, safeTotal)
          isDragging = false
          onPageSeek(targetPage)
        },
        valueRange = 1f..safeTotal.toFloat(),
        colors = SliderDefaults.colors(
          thumbColor = CookieGold,
          activeTrackColor = CookieGold,
          inactiveTrackColor = Color.White.copy(alpha = 0.2f),
          disabledThumbColor = CookieGold.copy(alpha = 0.45f),
          disabledActiveTrackColor = CookieGold.copy(alpha = 0.45f)
        ),
        modifier = Modifier.testTag("reader_page_slider")
      )

      // Navigation Buttons (Prev/Next Page chips + Prev/Next Chapter)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Button(
          onClick = onPrevChapter,
          colors = ButtonDefaults.buttonColors(
            containerColor = Color.White.copy(alpha = 0.15f),
            contentColor = Color.White
          ),
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.testTag("prev_chapter_button")
        ) {
          Icon(Icons.Default.ChevronLeft, contentDescription = null, modifier = Modifier.size(16.dp))
          Text("Prev Ch.", fontSize = 11.sp)
        }

        // Quick page turn buttons for horizontal reading
        if (readerMode != ReaderMode.WEBTOON) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = onPrevPage,
              colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF232135),
                contentColor = Color.White
              ),
              shape = RoundedCornerShape(10.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              modifier = Modifier.testTag("reader_prev_page_button")
            ) {
              Text("◀ Turn", fontSize = 11.sp)
            }

            Button(
              onClick = onNextPage,
              colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF232135),
                contentColor = Color.White
              ),
              shape = RoundedCornerShape(10.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              modifier = Modifier.testTag("reader_next_page_button")
            ) {
              Text("Turn ▶", fontSize = 11.sp)
            }
          }
        } else {
          Text(
            text = "Ch. ${currentChapterNum.toInt()}",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
          )
        }

        Button(
          onClick = onNextChapter,
          colors = ButtonDefaults.buttonColors(
            containerColor = CookieGold,
            contentColor = Color.Black
          ),
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.testTag("next_chapter_button")
        ) {
          Text("Next Ch.", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
        }
      }
    }
  }
}

@Composable
fun ReaderSettingsSheetContent(
  readerMode: ReaderMode,
  transitionStyle: PageTransitionStyle,
  readerBg: ReaderBackground,
  brightness: Float,
  targetLang: TargetLanguage,
  isTranslationActive: Boolean,
  onModeSelect: (ReaderMode) -> Unit,
  onTransitionStyleSelect: (PageTransitionStyle) -> Unit,
  onBgSelect: (ReaderBackground) -> Unit,
  onBrightnessChange: (Float) -> Unit,
  onTargetLangSelect: (TargetLanguage) -> Unit,
  onToggleTranslation: () -> Unit,
  isAutoScrollEnabled: Boolean = false,
  autoScrollSpeed: Float = AutoScrollConfig.DEFAULT_SPEED,
  autoAdvanceChapter: Boolean = true,
  onToggleAutoScroll: () -> Unit = {},
  onAutoScrollSpeedChange: (Float) -> Unit = {},
  onToggleAutoAdvanceChapter: () -> Unit = {},
  onOpenVoiceSettings: (() -> Unit)? = null,
  onClose: () -> Unit
) {
  val scrollState = rememberScrollState()

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 20.dp, vertical = 16.dp)
      .verticalScroll(scrollState)
      .testTag("reader_settings_sheet")
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.MenuBook, contentDescription = null, tint = CookieGold)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "KuroManga Reader Settings",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = Color.White
        )
      }
      IconButton(onClick = onClose) {
        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
      }
    }

    if (onOpenVoiceSettings != null) {
      Spacer(modifier = Modifier.height(12.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(CookieSurfaceHighlight)
          .border(1.dp, CookieGold.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
          .clickable { onOpenVoiceSettings() }
          .padding(horizontal = 14.dp, vertical = 12.dp)
          .testTag("reader_settings_open_voice_button"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.RecordVoiceOver,
            contentDescription = null,
            tint = CookieGold
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = stringResource(R.string.voice_reader_title),
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
            Text(
              text = "Choose TTS engine, expressive voices & character cast",
              color = Color.White.copy(alpha = 0.7f),
              fontSize = 11.sp
            )
          }
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = CookieGold)
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // 1. In-Comic Translation Controls
    Text(
      text = "In-Comic Translation (AI OCR)",
      style = MaterialTheme.typography.bodySmall,
      color = NeonViolet,
      fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(8.dp))

    // Toggle button for in-comic translation
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(if (isTranslationActive) NeonViolet else CookieSurfaceHighlight)
        .clickable { onToggleTranslation() }
        .padding(horizontal = 14.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.Translate,
          contentDescription = null,
          tint = if (isTranslationActive) Color.White else CookieGold
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = if (isTranslationActive) "Translation Overlay: ACTIVE" else "Translate Speech Bubbles",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )
          Text(
            text = "Overlays speech bubbles and SFX right on comic pages",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp
          )
        }
      }
      if (isTranslationActive) {
        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Target Languages row
    Text(
      text = "Target Language:",
      color = Color.White.copy(alpha = 0.8f),
      fontSize = 12.sp,
      fontWeight = FontWeight.SemiBold
    )
    Spacer(modifier = Modifier.height(6.dp))
    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth()
    ) {
      items(TargetLanguage.entries) { lang ->
        val isSelected = lang == targetLang
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) NeonViolet else CookieSurfaceHighlight)
            .border(
              width = if (isSelected) 1.5.dp else 1.dp,
              color = if (isSelected) Color.White else Color.White.copy(alpha = 0.15f),
              shape = RoundedCornerShape(8.dp)
            )
            .clickable { onTargetLangSelect(lang) }
            .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
          Text(
            text = "${lang.flag} ${lang.label}",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(18.dp))

    // 2. Reading Mode / Orientation
    Text(
      text = "Reading Mode / Orientation",
      style = MaterialTheme.typography.bodySmall,
      color = CookieGold,
      fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      for (mode in ReaderMode.entries) {
        val isSelected = mode == readerMode
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) CookieGold else CookieSurfaceHighlight)
            .clickable { onModeSelect(mode) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = mode.displayName,
            color = if (isSelected) Color.Black else Color.White,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp
          )
          if (isSelected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black)
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(18.dp))

    // 3. Side-to-Side Smooth Page Turn Animation Style
    Text(
      text = "Side-to-Side Page Turn Transition",
      style = MaterialTheme.typography.bodySmall,
      color = CookieGold,
      fontWeight = FontWeight.Bold
    )
    Text(
      text = "Applies when turning pages in Manga (RTL) or Comic (LTR) mode",
      color = Color.White.copy(alpha = 0.6f),
      fontSize = 11.sp
    )
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      for (style in PageTransitionStyle.entries) {
        val isSelected = style == transitionStyle
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) NeonViolet else CookieSurfaceHighlight)
            .clickable { onTransitionStyleSelect(style) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column {
            Text(
              text = style.displayName,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
            Text(
              text = style.description,
              color = Color.White.copy(alpha = 0.7f),
              fontSize = 10.sp
            )
          }
          if (isSelected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(18.dp))

    // 4. Background Palette
    Text(
      text = "Reader Background Palette",
      style = MaterialTheme.typography.bodySmall,
      color = CookieGold,
      fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      for (bg in ReaderBackground.entries) {
        val isSelected = bg == readerBg
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(
              when (bg) {
                ReaderBackground.AMOLED_BLACK -> Color.Black
                ReaderBackground.SLATE -> ReaderSlateBg
                ReaderBackground.SEPIA -> ReaderSepiaBg
                ReaderBackground.LIGHT -> ReaderLightBg
              }
            )
            .border(
              width = if (isSelected) 2.dp else 1.dp,
              color = if (isSelected) CookieGold else Color.White.copy(alpha = 0.2f),
              shape = RoundedCornerShape(8.dp)
            )
            .clickable { onBgSelect(bg) }
            .padding(vertical = 10.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = when (bg) {
              ReaderBackground.AMOLED_BLACK -> "AMOLED"
              ReaderBackground.SLATE -> "Slate"
              ReaderBackground.SEPIA -> "Sepia"
              ReaderBackground.LIGHT -> "Day"
            },
            color = if (bg == ReaderBackground.LIGHT) Color.Black else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(18.dp))

    // 5. Brightness Slider
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.BrightnessMedium, contentDescription = null, tint = CookieGold, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "Reader Brightness",
          style = MaterialTheme.typography.bodySmall,
          color = Color.White,
          fontWeight = FontWeight.SemiBold
        )
      }
      Text(
        text = "${(brightness * 100).toInt()}%",
        color = CookieGold,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
      )
    }

    Slider(
      value = brightness,
      onValueChange = onBrightnessChange,
      valueRange = 0.2f..1.0f,
      colors = SliderDefaults.colors(
        thumbColor = CookieGold,
        activeTrackColor = CookieGold
      )
    )

    Spacer(modifier = Modifier.height(18.dp))

    // 6. Auto Page Scroller
    Text(
      text = stringResource(R.string.auto_scroll_title),
      style = MaterialTheme.typography.bodySmall,
      color = CookieGold,
      fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(10.dp))
        .background(if (isAutoScrollEnabled) CookieGold else CookieSurfaceHighlight)
        .clickable { onToggleAutoScroll() }
        .padding(horizontal = 14.dp, vertical = 10.dp)
        .testTag("reader_settings_auto_scroll_toggle"),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(
          imageVector = Icons.Rounded.SlowMotionVideo,
          contentDescription = null,
          tint = if (isAutoScrollEnabled) Color.Black else CookieGold
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = if (isAutoScrollEnabled) "Auto-Scroll: ON" else "Enable Auto-Scroll",
            color = if (isAutoScrollEnabled) Color.Black else Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )
          Text(
            text = stringResource(R.string.auto_scroll_settings_desc),
            color = if (isAutoScrollEnabled) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp
          )
        }
      }
      if (isAutoScrollEnabled) {
        Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black)
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = "Scroll Speed",
        style = MaterialTheme.typography.bodySmall,
        color = Color.White,
        fontWeight = FontWeight.SemiBold
      )
      Text(
        text = AutoScrollConfig.formatSpeedLabel(autoScrollSpeed),
        color = CookieGold,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
      )
    }

    Slider(
      value = AutoScrollConfig.clampSpeed(autoScrollSpeed),
      onValueChange = { onAutoScrollSpeedChange(AutoScrollConfig.clampSpeed(it)) },
      valueRange = AutoScrollConfig.MIN_SPEED..AutoScrollConfig.MAX_SPEED,
      colors = SliderDefaults.colors(
        thumbColor = CookieGold,
        activeTrackColor = CookieGold,
        inactiveTrackColor = Color.White.copy(alpha = 0.2f)
      ),
      modifier = Modifier.testTag("reader_settings_auto_scroll_slider")
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text(
        text = stringResource(R.string.auto_scroll_speed_slow),
        color = Color.White.copy(alpha = 0.55f),
        fontSize = 10.sp
      )
      Text(
        text = stringResource(R.string.auto_scroll_speed_fast),
        color = Color.White.copy(alpha = 0.55f),
        fontSize = 10.sp
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(10.dp))
        .background(if (autoAdvanceChapter) CookieGold.copy(alpha = 0.2f) else CookieSurfaceHighlight)
        .border(
          width = 1.dp,
          color = if (autoAdvanceChapter) CookieGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
          shape = RoundedCornerShape(10.dp)
        )
        .clickable { onToggleAutoAdvanceChapter() }
        .padding(horizontal = 14.dp, vertical = 10.dp)
        .testTag("reader_settings_auto_advance_toggle"),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
        Text(
          text = stringResource(R.string.auto_advance_title),
          color = if (autoAdvanceChapter) CookieGold else Color.White,
          fontWeight = FontWeight.SemiBold,
          fontSize = 13.sp
        )
        Text(
          text = stringResource(R.string.auto_advance_desc),
          color = Color.White.copy(alpha = 0.7f),
          fontSize = 11.sp
        )
      }
      if (autoAdvanceChapter) {
        Icon(Icons.Default.Check, contentDescription = null, tint = CookieGold)
      }
    }

    Spacer(modifier = Modifier.height(14.dp))
  }
}
