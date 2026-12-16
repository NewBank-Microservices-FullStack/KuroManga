package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import com.example.data.remote.SourceDiagnosticsFormatter
import com.example.data.remote.SourceFetchState
import com.example.ui.MangaViewModel
import com.example.ui.components.AdFreeBanner
import com.example.ui.components.GenreChip
import com.example.ui.components.LeaderboardSection
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet

@Composable
fun BrowseScreen(
  viewModel: MangaViewModel,
  onOpenDetails: (String) -> Unit,
  onOpenReader: (String, String?) -> Unit,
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

  val continueReadingManga = allMangas.firstOrNull { it.lastReadChapterNum != null }
  val focusManager = LocalFocusManager.current

  val comicTypes = listOf(
    "ALL" to "🌐 All Formats",
    "MANGA" to "🇯🇵 Manga",
    "MANHWA" to "🇰🇷 Manhwa",
    "MANHUA" to "🇨🇳 Manhua / Donghua"
  )

  val genresList = listOf(
    "All", "Action", "Dungeon", "Cultivation", "Romance", "Fantasy",
    "Isekai", "Murim", "Shonen", "Sci-Fi", "Donghua"
  )

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("browse_screen"),
    contentPadding = PaddingValues(bottom = 90.dp)
  ) {
    // Header & Brand bar
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(CookieGold)
              .padding(2.dp),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Book,
              contentDescription = "KuroManga Icon",
              tint = Color.Black,
              modifier = Modifier.size(20.dp)
            )
          }
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = "KuroManga",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onBackground
            )
            Text(
              text = "Ad-Free • Live Websites & Offline Reader",
              style = MaterialTheme.typography.bodySmall,
              color = CookieGold
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) },
            modifier = Modifier.testTag("header_refresh_catalog_button")
          ) {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Refresh Live Catalog",
              tint = EmeraldGreen
            )
          }
          // Quick Sync button
          IconButton(
            onClick = { viewModel.syncProgress() },
            modifier = Modifier.testTag("quick_sync_button")
          ) {
            Icon(
              imageVector = Icons.Default.Sync,
              contentDescription = "Sync Progress",
              tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }

    // Search bar with live web search trigger
    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { viewModel.setSearchQuery(it) },
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp)
          .testTag("search_manga_input"),
        placeholder = { Text("Search any manga or manhwa (e.g. Nano Machine)...") },
        leadingIcon = {
          Icon(Icons.Default.Search, contentDescription = "Search", tint = CookieGold)
        },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = {
                  viewModel.searchOnlineSources()
                  focusManager.clearFocus()
                },
                modifier = Modifier.testTag("search_online_submit_button")
              ) {
                Icon(Icons.Default.Public, contentDescription = "Search Online", tint = EmeraldGreen)
              }
              IconButton(onClick = { viewModel.setSearchQuery("") }) {
                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
          onSearch = {
            viewModel.searchOnlineSources()
            focusManager.clearFocus()
          }
        ),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
          focusedContainerColor = MaterialTheme.colorScheme.surface,
          unfocusedContainerColor = MaterialTheme.colorScheme.surface,
          focusedBorderColor = CookieGold,
          unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        )
      )
    }

    // Live Free Comic Websites Selector ("Load As You Go")
    item {
      Column(modifier = Modifier.padding(top = 6.dp)) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Free Comic Sources (Live)",
            style = MaterialTheme.typography.labelMedium,
            color = CookieGold,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "Auto-Sync Active",
            style = MaterialTheme.typography.labelSmall,
            color = EmeraldGreen,
            fontWeight = FontWeight.Bold
          )
        }

        LazyRow(
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(OnlineSource.entries) { source ->
            GenreChip(
              label = "${source.badge} ${source.displayName}",
              isSelected = selectedOnlineSource == source,
              onClick = { viewModel.selectOnlineSource(source) }
            )
          }
        }
      }
    }

    // Live Loading / Sync Feedback Banner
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

    if (isLoadingCatalog || !catalogStatusMessage.isNullOrBlank()) {
      item {
        val bannerBorder = if (verifyTargetSource != null && !isLoadingCatalog) {
          CoralRose.copy(alpha = 0.45f)
        } else {
          CookieGold.copy(alpha = 0.25f)
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CookieSurfaceVariantDark)
            .border(1.dp, bannerBorder, RoundedCornerShape(10.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
              ) {
                if (isLoadingCatalog) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = CookieGold
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                  text = catalogStatusMessage?.takeIf { it.isNotBlank() }
                    ?: "Fetching live comics from ${selectedOnlineSource.displayName}...",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White.copy(alpha = 0.92f),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis
                )
              }

              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = "Details",
                  style = MaterialTheme.typography.labelSmall,
                  color = CookieGold,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewModel.openDiagnosticsSheet() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("catalog_diagnostics_button")
                )
                if (!isLoadingCatalog) {
                  IconButton(
                    onClick = { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) }
                  ) {
                    Icon(
                      imageVector = Icons.Default.Refresh,
                      contentDescription = "Refresh Live Catalog",
                      tint = CookieGold,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              }
            }

            if (verifyTargetSource != null) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(top = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(CoralRose.copy(alpha = 0.18f))
                    .border(1.dp, CoralRose.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .clickable { viewModel.openVerifyPopup(verifyTargetSource) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("catalog_verify_button"),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = CoralRose,
                    modifier = Modifier.size(14.dp)
                  )
                  Spacer(modifier = Modifier.width(5.dp))
                  Text(
                    text = "Verify ${verifyTargetSource.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralRose,
                    fontWeight = FontWeight.Bold
                  )
                }
              }
            }
          }
        }
      }
    }

    // Ad-free reassurance banner
    item {
      AdFreeBanner(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
      )
    }

    // "Continue Reading" resume card (if user has ongoing reading progress)
    if (searchQuery.isEmpty() && selectedOnlineSource == OnlineSource.ALL && continueReadingManga != null) {
      item {
        ContinueReadingHeroCard(
          manga = continueReadingManga,
          onResume = {
            onOpenReader(continueReadingManga.id, continueReadingManga.lastReadChapterId)
          }
        )
      }
    }

    // Spotlight Hero Banner (Prioritizes AsuraComic & MangaMelon)
    if (searchQuery.isEmpty() && selectedOnlineSource == OnlineSource.ALL) {
      item {
        val spotlight = mangas.firstOrNull {
          !it.coverUrl.isNullOrBlank() && (it.sourceName == "ASURA" || it.sourceName == "MANGAMELON")
        } ?: mangas.firstOrNull { !it.coverUrl.isNullOrBlank() }
          ?: allMangas.firstOrNull()
        if (spotlight != null) {
          SpotlightHeroCard(
            manga = spotlight,
            onReadClick = { onOpenReader(spotlight.id, null) },
            onDetailsClick = { onOpenDetails(spotlight.id) }
          )
        }
      }
    }

    // AsuraComic & MangaMelon Leaderboards (Weekly / Monthly / All Time)
    if (searchQuery.isEmpty() && (
        selectedOnlineSource == OnlineSource.ALL ||
          selectedOnlineSource == OnlineSource.ASURA ||
          selectedOnlineSource == OnlineSource.MANGAMELON
        )
    ) {
      item {
        LeaderboardSection(
          period = leaderboardPeriod,
          mangas = leaderboardMangas,
          isLoading = isLoadingLeaderboard,
          onSelectPeriod = { viewModel.selectLeaderboardPeriod(it) },
          onRefresh = { viewModel.refreshLeaderboard() },
          onOpenManga = { onOpenDetails(it) }
        )
      }
    }

    // Comic Type (Origin) Filter Tabs: Manga, Manhwa, Donghua/Manhua
    item {
      Column(modifier = Modifier.padding(top = 4.dp)) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Categories & Origins",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold
          )
        }

        LazyRow(
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(comicTypes) { (code, label) ->
            GenreChip(
              label = label,
              isSelected = selectedComicType == code,
              onClick = { viewModel.setSelectedComicType(code) }
            )
          }
        }
      }
    }

    // Genre Filter Pills
    item {
      LazyRow(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        items(genresList) { genre ->
          GenreChip(
            label = genre,
            isSelected = selectedGenre == genre,
            onClick = { viewModel.setSelectedGenre(genre) }
          )
        }
      }
    }

    // Trending Section Title
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = when {
            searchQuery.isNotEmpty() -> "Search Results (${mangas.size})"
            selectedOnlineSource != OnlineSource.ALL -> "${selectedOnlineSource.badge} ${selectedOnlineSource.displayName} (${mangas.size})"
            else -> "Trending Manga & Webtoons"
          },
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onBackground
        )
        if (searchQuery.isEmpty()) {
          Text(
            text = "Refresh",
            style = MaterialTheme.typography.labelMedium,
            color = CookieGold,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clickable { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) }
          )
        }
      }
    }

    // Horizontal Trending list when no search and showing ALL
    if (searchQuery.isEmpty() && selectedOnlineSource == OnlineSource.ALL && mangas.isNotEmpty()) {
      item {
        LazyRow(
          modifier = Modifier.fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          items(mangas.take(6)) { manga ->
            MangaCard(
              manga = manga,
              onClick = { onOpenDetails(manga.id) },
              modifier = Modifier.width(135.dp),
              badgeText = if (manga.rating >= 4.9f) "HOT" else null
            )
          }
        }
      }

      // Popular Updates Header
      item {
        Spacer(modifier = Modifier.height(16.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Popular Updates & Live Comics",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
          )
          Text(
            text = "${mangas.size} Titles",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }

    // Empty or initial loading state for dynamic catalog
    if (mangas.isEmpty()) {
      item {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          colors = CardDefaults.cardColors(containerColor = CookieSurfaceVariantDark),
          shape = RoundedCornerShape(14.dp)
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            if (isLoadingCatalog) {
              CircularProgressIndicator(
                color = CookieGold,
                strokeWidth = 3.dp,
                modifier = Modifier.size(28.dp)
              )
              Spacer(modifier = Modifier.height(10.dp))
              Text(
                text = if (searchQuery.isNotBlank()) "Searching \"$searchQuery\" across ${selectedOnlineSource.displayName}..."
                else "Fetching live comics from ${selectedOnlineSource.displayName}...",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White
              )
            } else if (selectedOnlineSource != OnlineSource.ALL) {
              val diag = sourceDiagnostics[selectedOnlineSource]
              Text(
                text = if (searchQuery.isNotBlank()) "No results for \"$searchQuery\" on ${selectedOnlineSource.displayName}"
                else "Couldn't load ${selectedOnlineSource.displayName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = diag?.summary?.takeIf { it.isNotBlank() }
                  ?: "Tap Retry to fetch again, or open the Verify popup to load directly from the site.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center
              )
              Spacer(modifier = Modifier.height(14.dp))
              Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Button(
                  onClick = { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) },
                  colors = ButtonDefaults.buttonColors(containerColor = CookieGold, contentColor = Color.Black),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("empty_state_retry_button")
                ) {
                  Text("Retry", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                  onClick = { viewModel.openVerifyPopup(selectedOnlineSource) },
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("empty_state_verify_button")
                ) {
                  Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = CookieGold,
                    modifier = Modifier.size(16.dp)
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Verify / Open", color = CookieGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
              }
            } else {
              Text(
                text = if (searchQuery.isNotBlank()) "No results found for \"$searchQuery\""
                else "No live comics loaded yet",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = "Tap below to fetch live titles dynamically from AsuraComic, MangaMelon, MangaPill, WeebCentral, and MangaDex.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
              )
              Spacer(modifier = Modifier.height(12.dp))
              Button(
                onClick = { viewModel.loadLiveCatalog(resetPage = true, forceRetry = true) },
                colors = ButtonDefaults.buttonColors(containerColor = CookieGold, contentColor = Color.Black),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 48.dp)
              ) {
                Text("Search & Fetch Live Comics", fontWeight = FontWeight.Bold, fontSize = 12.sp)
              }
              TextButton(
                onClick = { viewModel.openDiagnosticsSheet() },
                modifier = Modifier.heightIn(min = 48.dp)
              ) {
                Text("Inspect Source Details", color = CookieGold, fontSize = 12.sp)
              }
            }
          }
        }
      }
    } else {
      // Manga Grid / List items
      val displayList = if (searchQuery.isEmpty() && selectedOnlineSource == OnlineSource.ALL && mangas.size > 4) {
        mangas.drop(2)
      } else {
        mangas
      }
      val chunked = displayList.chunked(2)

      items(chunked) { rowItems ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          for (item in rowItems) {
            MangaCard(
              manga = item,
              onClick = { onOpenDetails(item.id) },
              modifier = Modifier.weight(1f)
            )
          }
          if (rowItems.size == 1) {
            Spacer(modifier = Modifier.weight(1f))
          }
        }
      }
    }

    // "Load More As You Go" Footer Button
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Button(
          onClick = { viewModel.loadMoreLiveCatalog() },
          enabled = !isLoadingCatalog,
          colors = ButtonDefaults.buttonColors(
            containerColor = CookieSurfaceVariantDark,
            contentColor = CookieGold
          ),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("load_more_comics_button")
        ) {
          if (isLoadingCatalog) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = CookieGold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Loading More Comics...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
          } else {
            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Load More Comics from ${selectedOnlineSource.displayName}",
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ContinueReadingHeroCard(
  manga: MangaEntity,
  onResume: () -> Unit
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 8.dp)
      .clip(RoundedCornerShape(16.dp))
      .border(
        width = 1.dp,
        color = CookieGold.copy(alpha = 0.5f),
        shape = RoundedCornerShape(16.dp)
      )
      .clickable { onResume() }
      .testTag("continue_reading_hero"),
    colors = CardDefaults.cardColors(
      containerColor = CookieSurfaceVariantDark
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(68.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(CookieSurfaceHighlight)
      ) {
        MangaCoverImage(
          coverUrl = manga.coverUrl,
          coverDrawableName = manga.coverDrawableName,
          contentDescription = manga.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize()
        )
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(CookieGold)
              .padding(horizontal = 5.dp, vertical = 1.dp)
          ) {
            Text(
              text = "CONTINUE READING",
              color = Color.Black,
              fontSize = 9.sp,
              fontWeight = FontWeight.Black
            )
          }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
          text = manga.title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = "Ch. ${manga.lastReadChapterNum?.toInt() ?: 1} • Page ${manga.lastReadPage}",
          style = MaterialTheme.typography.bodySmall,
          color = CookieGold
        )

        Spacer(modifier = Modifier.height(6.dp))
        val currentCh = manga.lastReadChapterNum ?: 1f
        val progress = (currentCh / manga.totalChapters.coerceAtLeast(1)).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp)),
          color = CookieGold,
          trackColor = CookieSurfaceHighlight
        )
      }

      Spacer(modifier = Modifier.width(8.dp))

      Box(
        modifier = Modifier
          .size(42.dp)
          .clip(CircleShape)
          .background(CookieGold)
          .clickable { onResume() },
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.PlayArrow,
          contentDescription = "Resume",
          tint = Color.Black,
          modifier = Modifier.size(24.dp)
        )
      }
    }
  }
}

@Composable
private fun SpotlightHeroCard(
  manga: MangaEntity,
  onReadClick: () -> Unit,
  onDetailsClick: () -> Unit
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(RoundedCornerShape(16.dp))
      .clickable { onDetailsClick() }
      .testTag("spotlight_hero_card"),
    shape = RoundedCornerShape(16.dp),
    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(180.dp)
        .background(CookieSurfaceVariantDark)
    ) {
      MangaCoverImage(
        coverUrl = manga.coverUrl,
        coverDrawableName = manga.coverDrawableName,
        contentDescription = manga.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
      )

      // Dark gradient overlay
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              listOf(
                Color.Transparent,
                Color.Black.copy(alpha = 0.5f),
                Color.Black.copy(alpha = 0.95f)
              )
            )
          )
      )

      // Content inside overlay
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(14.dp),
        verticalArrangement = Arrangement.Bottom
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(NeonViolet)
              .padding(horizontal = 6.dp, vertical = 2.dp)
          ) {
            Text(
              text = if (manga.sourceName != "LOCAL") "LIVE • ${manga.sourceName}" else "FEATURED SAGA",
              color = Color.White,
              fontSize = 9.sp,
              fontWeight = FontWeight.Bold
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Star, contentDescription = null, tint = CookieGold, modifier = Modifier.size(13.dp))
            Spacer(modifier = Modifier.width(2.dp))
            Text(
              text = "${manga.rating} (${manga.views})",
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
          text = manga.title,
          style = MaterialTheme.typography.titleMedium,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        Text(
          text = manga.genres,
          style = MaterialTheme.typography.bodySmall,
          color = CookieGold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = if (manga.totalChapters > 0) "Ad-free • ${manga.totalChapters} Chapters" else "Ad-free • Live Web Series",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 11.sp
          )

          Button(
            onClick = onReadClick,
            colors = ButtonDefaults.buttonColors(
              containerColor = CookieGold,
              contentColor = Color.Black
            ),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier.testTag("spotlight_read_button")
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Read Now", fontWeight = FontWeight.Bold, fontSize = 12.sp)
          }
        }
      }
    }
  }
}
