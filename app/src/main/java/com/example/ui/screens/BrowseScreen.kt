package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.data.remote.SourceDiagnosticsFormatter
import com.example.data.remote.SourceFetchState
import com.example.ui.MangaViewModel
import com.example.ui.components.CoverFitMode
import com.example.ui.components.GenreChip
import com.example.ui.components.KuroFilterCatalog
import com.example.ui.components.LeaderboardSection
import com.example.ui.components.MANGA_POSTER_ASPECT_RATIO
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.CoralRose
import com.example.ui.theme.TextMutedDark

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowseScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onOpenReader: (String, String?) -> Unit,
  onOpenDrawer: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val mangas by viewModel.filteredMangas.collectAsStateWithLifecycle()
  val allMangas by viewModel.allMangas.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
  val selectedComicType by viewModel.selectedComicType.collectAsStateWithLifecycle()
  val selectedOnlineSource by viewModel.selectedOnlineSource.collectAsStateWithLifecycle()
  val isLoadingCatalog by viewModel.isLoadingCatalog.collectAsStateWithLifecycle()
  val catalogStatusMessage by viewModel.catalogStatusMessage.collectAsStateWithLifecycle()
  val sourceDiagnostics by viewModel.sourceDiagnostics.collectAsStateWithLifecycle()
  val leaderboardPeriod by viewModel.leaderboardPeriod.collectAsStateWithLifecycle()
  val leaderboardMangas by viewModel.leaderboardMangas.collectAsStateWithLifecycle()
  val isLoadingLeaderboard by viewModel.isLoadingLeaderboard.collectAsStateWithLifecycle()

  var filtersExpanded by remember { mutableStateOf(false) }
  val hasActiveInlineFilter = selectedComicType != "ALL" || selectedGenre != "All"
  val continueReadingManga = remember(allMangas) {
    allMangas
      .filter { it.lastReadChapterNum != null }
      .maxByOrNull { it.lastReadTimestamp }
  }
  val focusManager = LocalFocusManager.current

  val selectedSourceDiag = if (selectedOnlineSource != OnlineSource.ALL) {
    sourceDiagnostics[selectedOnlineSource]
  } else null
  val verifyTargetSource = if (selectedOnlineSource != OnlineSource.ALL) {
    selectedOnlineSource.takeIf { selectedSourceDiag?.state == SourceFetchState.NEEDS_VERIFICATION }
  } else {
    SourceDiagnosticsFormatter.concreteSources.firstOrNull {
      sourceDiagnostics[it]?.state == SourceFetchState.NEEDS_VERIFICATION
    }
  }
  val hasSingleSourceError = !isLoadingCatalog &&
    selectedSourceDiag != null &&
    (selectedSourceDiag.state == SourceFetchState.ERROR || selectedSourceDiag.state == SourceFetchState.NEEDS_VERIFICATION)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("browse_screen"),
    contentAlignment = Alignment.TopCenter
  ) {
    val columns = when {
      maxWidth >= 840.dp -> 5
      maxWidth >= 600.dp -> 4
      maxWidth >= 320.dp -> 3
      else -> 2
    }

    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 1040.dp),
      contentPadding = PaddingValues(bottom = 28.dp)
    ) {
      // Single calm top search bar (drawer button + search input + filter dropdown toggle)
      item(key = "top_search_bar") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 2.dp),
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

          BasicTextField(
            value = searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
              color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
              onSearch = {
                viewModel.searchOnlineSources()
                focusManager.clearFocus()
              }
            ),
            modifier = Modifier
              .weight(1f)
              .padding(vertical = 12.dp)
              .testTag("search_manga_input"),
            decorationBox = { innerTextField ->
              if (searchQuery.isEmpty()) {
                Text(
                  text = if (selectedOnlineSource == OnlineSource.ALL) {
                    "Search manga, manhwa…"
                  } else {
                    "Search ${selectedOnlineSource.displayName}…"
                  },
                  style = MaterialTheme.typography.bodyMedium,
                  color = TextMutedDark,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              innerTextField()
            }
          )

          if (searchQuery.isNotEmpty()) {
            IconButton(
              onClick = {
                viewModel.setSearchQuery("")
                focusManager.clearFocus()
              },
              modifier = Modifier.testTag("search_clear_button")
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Clear search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
              )
            }
          }

          IconButton(
            onClick = { filtersExpanded = !filtersExpanded },
            modifier = Modifier.testTag("browse_filter_toggle_button")
          ) {
            Box {
              Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = "Toggle filters",
                tint = if (filtersExpanded || hasActiveInlineFilter) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
              )
              if (hasActiveInlineFilter && !filtersExpanded) {
                Box(
                  modifier = Modifier
                    .size(6.dp)
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                )
              }
            }
          }
        }
      }

      // Single lightweight horizontal source switcher
      item(key = "source_row") {
        LazyRow(
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          items(OnlineSource.entries, key = { it.code }) { source ->
            GenreChip(
              label = KuroFilterCatalog.sourceShortLabel(source),
              isSelected = selectedOnlineSource == source,
              onClick = { viewModel.selectOnlineSource(source) }
            )
          }
        }
      }

      // Collapsible Format & Genre dropdown panel (tucked away until tapped)
      item(key = "inline_filter_dropdown") {
        AnimatedVisibility(
          visible = filtersExpanded,
          enter = expandVertically(tween(220)) + fadeIn(tween(180)),
          exit = shrinkVertically(tween(200)) + fadeOut(tween(140))
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 10.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(MaterialTheme.colorScheme.surface)
              .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
              .padding(horizontal = 14.dp, vertical = 12.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Format",
                style = MaterialTheme.typography.labelSmall,
                color = TextMutedDark
              )
              if (hasActiveInlineFilter) {
                Text(
                  text = "Reset",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                      viewModel.setSelectedComicType("ALL")
                      viewModel.setSelectedGenre("All")
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
            }
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              KuroFilterCatalog.comicFormats.forEach { (code, label) ->
                GenreChip(
                  label = label,
                  isSelected = selectedComicType == code,
                  onClick = { viewModel.setSelectedComicType(code) }
                )
              }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "Genre",
              style = MaterialTheme.typography.labelSmall,
              color = TextMutedDark,
              modifier = Modifier.padding(bottom = 2.dp)
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
              KuroFilterCatalog.genres.forEach { genre ->
                GenreChip(
                  label = genre,
                  isSelected = selectedGenre == genre,
                  onClick = { viewModel.setSelectedGenre(genre) }
                )
              }
            }
          }
        }
      }

      // Active filter pills when the panel is collapsed
      if (hasActiveInlineFilter && !filtersExpanded) {
        item(key = "active_filter_pills") {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (selectedComicType != "ALL") {
              RemovableFilterTag(
                label = KuroFilterCatalog.formatLabel(selectedComicType),
                onRemove = { viewModel.setSelectedComicType("ALL") }
              )
            }
            if (selectedGenre != "All") {
              RemovableFilterTag(
                label = selectedGenre,
                onRemove = { viewModel.setSelectedGenre("All") }
              )
            }
          }
        }
      }

      // Whisper-thin loading bar (replaces bulky permanent status banner)
      if (isLoadingCatalog) {
        item(key = "loading_hairline") {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 4.dp)
              .height(1.5.dp)
              .clip(RoundedCornerShape(1.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant
          )
        }
      } else if (verifyTargetSource != null || hasSingleSourceError) {
        item(key = "inline_issue_row") {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(MaterialTheme.colorScheme.surface)
              .border(
                0.75.dp,
                if (verifyTargetSource != null) CoralRose.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(10.dp)
              )
              .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = catalogStatusMessage?.takeIf { it.isNotBlank() }
                ?: selectedSourceDiag?.summary?.takeIf { it.isNotBlank() }
                ?: "Check source connection",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )
            if (verifyTargetSource != null) {
              TextButton(
                onClick = { viewModel.openVerifyPopup(verifyTargetSource) },
                modifier = Modifier.testTag("catalog_verify_button")
              ) {
                Text(
                  text = "Verify",
                  style = MaterialTheme.typography.labelMedium,
                  color = CoralRose
                )
              }
            }
            TextButton(
              onClick = { viewModel.openDiagnosticsSheet() },
              modifier = Modifier.testTag("catalog_diagnostics_button")
            ) {
              Text(
                text = "Details",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
              )
            }
          }
        }
      }

      // Slim Continue Reading strip
      if (searchQuery.isEmpty() && selectedOnlineSource == OnlineSource.ALL && continueReadingManga != null) {
        item(key = "continue_reading") {
          ContinueReadingStrip(
            manga = continueReadingManga,
            onResume = {
              onOpenReader(continueReadingManga.id, continueReadingManga.lastReadChapterId)
            }
          )
        }
      }

      // Collapsible Top Ranked dropdown (blank/hidden on MangaMelon to prevent conflicting lists)
      if (searchQuery.isEmpty() && (
          selectedOnlineSource == OnlineSource.ALL ||
            selectedOnlineSource == OnlineSource.ASURA
          )
      ) {
        val scopedLeaderboard = if (selectedOnlineSource == OnlineSource.ASURA) {
          leaderboardMangas.filter { it.sourceName.equals("ASURA", ignoreCase = true) }
        } else {
          leaderboardMangas
        }
        if (scopedLeaderboard.isNotEmpty() || isLoadingLeaderboard) {
          item(key = "leaderboard_dropdown") {
            LeaderboardSection(
              period = leaderboardPeriod,
              mangas = scopedLeaderboard,
              isLoading = isLoadingLeaderboard,
              onSelectPeriod = { viewModel.selectLeaderboardPeriod(it) },
              onRefresh = { viewModel.refreshLeaderboard() },
              onOpenManga = { onOpenDetails(it) },
              initiallyExpanded = false,
              modifier = Modifier.padding(top = 4.dp)
            )
          }
        }
      }

      // Quiet section header
      item(key = "catalog_section_header") {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = when {
                searchQuery.isNotEmpty() -> "Results"
                selectedOnlineSource != OnlineSource.ALL -> selectedOnlineSource.displayName
                else -> "Discover"
              },
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground
            )
            if (mangas.isNotEmpty()) {
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "${mangas.size}",
                style = MaterialTheme.typography.labelMedium,
                color = TextMutedDark
              )
            }
          }

          if (searchQuery.isEmpty() && !isLoadingCatalog) {
            IconButton(
              onClick = { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) },
              modifier = Modifier.testTag("header_refresh_catalog_button")
            ) {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = "Refresh catalog",
                tint = TextMutedDark,
                modifier = Modifier.size(18.dp)
              )
            }
          }
        }
      }

      // Empty / loading state or calm borderless poster grid
      if (mangas.isEmpty()) {
        item(key = "empty_state") {
          CatalogEmptyState(
            isLoading = isLoadingCatalog,
            searchQuery = searchQuery,
            selectedSource = selectedOnlineSource,
            summary = selectedSourceDiag?.summary,
            onRetry = { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) },
            onVerify = { viewModel.openVerifyPopup(selectedOnlineSource) },
            onInspect = { viewModel.openDiagnosticsSheet() }
          )
        }
      } else {
        val showSourceBadge = selectedOnlineSource == OnlineSource.ALL
        val rows = mangas.chunked(columns)
        items(
          items = rows,
          key = { row -> row.joinToString("|") { it.id } }
        ) { rowItems ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            for (item in rowItems) {
              MangaCard(
                manga = item,
                onClick = { onOpenDetails(item.id) },
                showSourceBadge = showSourceBadge,
                modifier = Modifier.weight(1f)
              )
            }
            repeat(columns - rowItems.size) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }

        // Quiet Load More action
        item(key = "load_more_footer") {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
          ) {
            OutlinedButton(
              onClick = { viewModel.loadMoreLiveCatalog() },
              enabled = !isLoadingCatalog,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
              colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
              ),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("load_more_comics_button")
            ) {
              if (isLoadingCatalog) {
                CircularProgressIndicator(
                  modifier = Modifier.size(14.dp),
                  strokeWidth = 1.75.dp,
                  color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Loading…", style = MaterialTheme.typography.labelLarge)
              } else {
                Text("Load more", style = MaterialTheme.typography.labelLarge)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RemovableFilterTag(
  label: String,
  onRemove: () -> Unit
) {
  Row(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
      .clickable(onClick = onRemove)
      .padding(horizontal = 10.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onPrimaryContainer
    )
    Spacer(modifier = Modifier.width(4.dp))
    Icon(
      imageVector = Icons.Rounded.Close,
      contentDescription = "Remove $label filter",
      tint = MaterialTheme.colorScheme.onPrimaryContainer,
      modifier = Modifier.size(13.dp)
    )
  }
}

@Composable
private fun ContinueReadingStrip(
  manga: MangaEntity,
  onResume: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 8.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
      .clickable(onClick = onResume)
      .padding(horizontal = 10.dp, vertical = 10.dp)
      .testTag("continue_reading_hero"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box(
      modifier = Modifier
        .width(44.dp)
        .aspectRatio(MANGA_POSTER_ASPECT_RATIO)
        .clip(RoundedCornerShape(7.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
      MangaCoverImage(
        coverUrl = manga.coverUrl,
        coverDrawableName = manga.coverDrawableName,
        contentDescription = manga.title,
        fitMode = CoverFitMode.ADAPTIVE,
        maxCropMismatch = 1.32f,
        modifier = Modifier.fillMaxSize()
      )
    }

    Spacer(modifier = Modifier.width(12.dp))

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = "Continue reading",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary
      )
      Spacer(modifier = Modifier.height(1.dp))
      Text(
        text = manga.title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Text(
        text = "Ch. ${manga.lastReadChapterNum?.toInt() ?: 1} · p.${manga.lastReadPage}",
        style = MaterialTheme.typography.labelSmall,
        color = TextMutedDark
      )
      Spacer(modifier = Modifier.height(6.dp))
      val currentCh = manga.lastReadChapterNum ?: 1f
      val progress = (currentCh / manga.totalChapters.coerceAtLeast(1)).coerceIn(0.03f, 1f)
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
          .fillMaxWidth()
          .height(2.5.dp)
          .clip(RoundedCornerShape(2.dp)),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.outlineVariant
      )
    }

    Spacer(modifier = Modifier.width(8.dp))

    Box(
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .size(36.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primaryContainer)
        .clickable(onClick = onResume),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = "Resume reading",
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(20.dp)
      )
    }
  }
}

@Composable
private fun CatalogEmptyState(
  isLoading: Boolean,
  searchQuery: String,
  selectedSource: OnlineSource,
  summary: String?,
  onRetry: () -> Unit,
  onVerify: () -> Unit,
  onInspect: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 32.dp, vertical = 56.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    if (isLoading) {
      CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        strokeWidth = 2.dp,
        modifier = Modifier.size(26.dp)
      )
      Spacer(modifier = Modifier.height(14.dp))
      Text(
        text = if (searchQuery.isNotBlank()) "Searching \"$searchQuery\"…"
        else "Loading ${selectedSource.displayName}…",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
      )
    } else {
      Icon(
        imageVector = Icons.Outlined.Explore,
        contentDescription = null,
        tint = TextMutedDark,
        modifier = Modifier.size(34.dp)
      )
      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text = when {
          searchQuery.isNotBlank() && selectedSource != OnlineSource.ALL ->
            "No matches for \"$searchQuery\" on ${selectedSource.displayName}"
          searchQuery.isNotBlank() ->
            "No matches for \"$searchQuery\""
          selectedSource != OnlineSource.ALL ->
            "Couldn't load ${selectedSource.displayName}"
          else ->
            "No titles loaded yet"
        },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = summary?.takeIf { it.isNotBlank() }
          ?: if (selectedSource != OnlineSource.ALL) {
            "Try refreshing or open the quick verify check."
          } else {
            "Pull down or tap retry to load from available sources."
          },
        style = MaterialTheme.typography.bodySmall,
        color = TextMutedDark,
        textAlign = TextAlign.Center
      )
      Spacer(modifier = Modifier.height(18.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Button(
          onClick = onRetry,
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
          ),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("empty_state_retry_button")
        ) {
          Text("Retry", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
        }
        if (selectedSource != OnlineSource.ALL) {
          OutlinedButton(
            onClick = onVerify,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("empty_state_verify_button")
          ) {
            Icon(
              imageVector = Icons.Outlined.VerifiedUser,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Verify",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
      if (selectedSource == OnlineSource.ALL) {
        TextButton(
          onClick = onInspect,
          modifier = Modifier.padding(top = 4.dp)
        ) {
          Text(
            text = "Source status",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
          )
        }
      }
    }
  }
}
