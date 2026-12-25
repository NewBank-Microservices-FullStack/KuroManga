package com.example.ui.screens.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.voice.InstalledTtsVoice
import com.example.voice.VoiceReaderLogic

@Composable
fun VoiceLanguageAndAccentSection(
  selectedLocaleTag: String,
  lockVoiceLanguage: Boolean,
  installedVoices: List<InstalledTtsVoice>,
  showInstalledCounts: Boolean,
  onToggleLock: (Boolean) -> Unit,
  onSelectLocale: (String) -> Unit
) {
  var showLocaleDialog by remember { mutableStateOf(false) }

  val normalizedSelected = remember(selectedLocaleTag) {
    VoiceReaderLogic.normalizeLocaleTag(selectedLocaleTag)
  }
  val selectedDisplayLabel = remember(normalizedSelected) {
    VoiceReaderLogic.formatLocaleDisplayLabel(normalizedSelected)
  }
  val exactVoiceCount = remember(installedVoices, normalizedSelected) {
    installedVoices.count {
      VoiceReaderLogic.normalizeLocaleTag(it.localeTag).equals(normalizedSelected, ignoreCase = true)
    }
  }
  val baseLang = remember(normalizedSelected) {
    VoiceReaderLogic.baseLanguageOf(normalizedSelected)
  }
  val baseLangVoiceCount = remember(installedVoices, baseLang) {
    installedVoices.count { VoiceReaderLogic.baseLanguageOf(it.localeTag) == baseLang }
  }
  val quickTags = remember(normalizedSelected) {
    buildList {
      addAll(VoiceReaderLogic.COMMON_VOICE_LOCALE_TAGS)
      if (none { it.equals(normalizedSelected, ignoreCase = true) }) {
        add(0, normalizedSelected)
      }
    }
  }

  Text(
    text = stringResource(R.string.voice_language_section_title),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    fontWeight = FontWeight.Bold
  )
  Spacer(modifier = Modifier.height(8.dp))

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(
      width = 1.dp,
      color = if (lockVoiceLanguage) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
      } else {
        MaterialTheme.colorScheme.outline
      }
    ),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("voice_language_section")
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clickable { onToggleLock(!lockVoiceLanguage) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          modifier = Modifier
            .weight(1f)
            .padding(end = 10.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = if (lockVoiceLanguage) Icons.Default.Lock else Icons.Default.Language,
            contentDescription = null,
            tint = if (lockVoiceLanguage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = stringResource(R.string.voice_language_lock_title),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text = stringResource(
                if (lockVoiceLanguage) {
                  R.string.voice_language_lock_subtitle
                } else {
                  R.string.voice_language_unlocked_subtitle
                }
              ),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
        Switch(
          checked = lockVoiceLanguage,
          onCheckedChange = onToggleLock,
          colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary
          ),
          modifier = Modifier.testTag("voice_lock_language_toggle")
        )
      }

      Spacer(modifier = Modifier.height(6.dp))

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        quickTags.forEach { tag ->
          val canonical = VoiceReaderLogic.normalizeLocaleTag(tag)
          val selected = canonical.equals(normalizedSelected, ignoreCase = true)
          val chipLabel = remember(canonical) {
            shortAccentChipLabel(canonical)
          }
          FilterChip(
            selected = selected,
            onClick = { onSelectLocale(canonical) },
            label = {
              Text(
                text = chipLabel,
                maxLines = 1,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primary,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.testTag(
              "voice_locale_chip_${canonical.lowercase().replace('-', '_')}"
            )
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      OutlinedButton(
        onClick = { showLocaleDialog = true },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("voice_locale_picker_button")
      ) {
        Icon(
          imageVector = Icons.Default.Language,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        val buttonText = if (showInstalledCounts && installedVoices.isNotEmpty() && exactVoiceCount > 0) {
          "$selectedDisplayLabel • $exactVoiceCount voice${if (exactVoiceCount == 1) "" else "s"}"
        } else {
          selectedDisplayLabel
        }
        Text(
          text = buttonText,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Text(
          text = stringResource(R.string.voice_language_choose_button),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary
        )
      }

      if (showInstalledCounts && lockVoiceLanguage && installedVoices.isNotEmpty() && exactVoiceCount == 0) {
        Spacer(modifier = Modifier.height(6.dp))
        val baseDisplay = remember(baseLang) {
          VoiceReaderLogic.formatLocaleDisplayLabel(baseLang)
        }
        Text(
          text = if (baseLangVoiceCount > 0) {
            stringResource(R.string.voice_language_exact_missing, selectedDisplayLabel, baseDisplay)
          } else {
            stringResource(R.string.voice_language_none_installed, selectedDisplayLabel)
          },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary
        )
      }
    }
  }

  if (showLocaleDialog) {
    VoiceLocalePickerDialog(
      selectedLocaleTag = normalizedSelected,
      installedVoices = installedVoices,
      onSelectLocale = { tag ->
        onSelectLocale(tag)
        showLocaleDialog = false
      },
      onDismiss = { showLocaleDialog = false }
    )
  }
}

@Composable
private fun VoiceLocalePickerDialog(
  selectedLocaleTag: String,
  installedVoices: List<InstalledTtsVoice>,
  onSelectLocale: (String) -> Unit,
  onDismiss: () -> Unit
) {
  val localeTags = remember(installedVoices, selectedLocaleTag) {
    VoiceReaderLogic.availableLocaleTags(installedVoices, selectedLocaleTag)
  }
  val countsByTag = remember(installedVoices) {
    installedVoices.groupingBy {
      VoiceReaderLogic.normalizeLocaleTag(it.localeTag).lowercase()
    }.eachCount()
  }
  val offlineCountsByTag = remember(installedVoices) {
    installedVoices
      .filterNot { it.isNetworkRequired }
      .groupingBy { VoiceReaderLogic.normalizeLocaleTag(it.localeTag).lowercase() }
      .eachCount()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Column {
        Text(
          text = stringResource(R.string.voice_language_picker_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = stringResource(R.string.voice_language_picker_subtitle),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary
        )
      }
    },
    text = {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 360.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        items(localeTags, key = { it }) { tag ->
          val isSelected = tag.equals(selectedLocaleTag, ignoreCase = true)
          val label = VoiceReaderLogic.formatLocaleDisplayLabel(tag)
          val countKey = tag.lowercase()
          val totalCount = countsByTag[countKey] ?: 0
          val offlineCount = offlineCountsByTag[countKey] ?: 0
          val meta = when {
            installedVoices.isEmpty() -> tag
            totalCount == 0 -> "$tag • ${stringResource(R.string.voice_language_not_downloaded)}"
            offlineCount > 0 -> "$tag • $totalCount voices ($offlineCount offline)"
            else -> "$tag • $totalCount online"
          }

          Surface(
            onClick = { onSelectLocale(tag) },
            shape = RoundedCornerShape(10.dp),
            color = if (isSelected) {
              MaterialTheme.colorScheme.secondaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            },
            border = BorderStroke(
              width = 1.dp,
              color = if (isSelected) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.outline
              }
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("voice_locale_option_${tag.lowercase().replace('-', '_')}")
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = meta,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              if (isSelected) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                  imageVector = Icons.Default.Check,
                  contentDescription = "Selected",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp)
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("voice_locale_picker_done_button")
      ) {
        Text(
          text = stringResource(R.string.voice_language_done),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold
        )
      }
    }
  )
}

private fun shortAccentChipLabel(localeTag: String): String {
  return when (localeTag.lowercase()) {
    "en-us" -> "English (US)"
    "en-gb" -> "English (UK)"
    "en-in" -> "English (India)"
    "en-au" -> "English (AU)"
    "en-ca" -> "English (CA)"
    else -> VoiceReaderLogic.formatLocaleDisplayLabel(localeTag)
  }
}
