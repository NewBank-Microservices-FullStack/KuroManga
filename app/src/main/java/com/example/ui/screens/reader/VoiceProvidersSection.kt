package com.example.ui.screens.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SettingsVoice
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.voice.CustomTtsConfig
import com.example.voice.CustomTtsPreset
import com.example.voice.CustomTtsTestState
import com.example.voice.DialogueSourceMode
import com.example.voice.FreeVoiceProviders
import com.example.voice.InstalledTtsEngine
import com.example.voice.InstalledTtsVoice
import com.example.voice.VoiceReaderLogic

@Composable
fun DialogueSourceSelector(
  selected: DialogueSourceMode,
  isAiBackendAvailable: Boolean,
  onSelect: (DialogueSourceMode) -> Unit
) {
  Text(
    text = stringResource(R.string.voice_reader_dialogue_source_title),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    fontWeight = FontWeight.Bold
  )
  Spacer(modifier = Modifier.height(8.dp))
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    for (source in DialogueSourceMode.entries) {
      val isSelected = selected == source
      val subtitle = when (source) {
        DialogueSourceMode.OFFLINE_OCR -> "On-device • Free"
        DialogueSourceMode.AI_VISION -> if (isAiBackendAvailable) "Named cast • Gemini" else "Needs Firebase"
      }
      Surface(
        onClick = { onSelect(source) },
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
          1.dp,
          if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
          .weight(1f)
          .testTag("voice_dialogue_source_${source.name.lowercase()}")
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
          Text(
            text = source.displayName,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) {
              MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }
  Spacer(modifier = Modifier.height(4.dp))
  Text(
    text = if (selected == DialogueSourceMode.OFFLINE_OCR) {
      "Scans real speech bubbles offline on your phone and alternates voices across speakers."
    } else if (isAiBackendAvailable) {
      "Uses Gemini vision to name speakers accurately and capture nuanced emotion."
    } else {
      "AI Vision requires Firebase (returns sample dialogue until enabled). Use Offline OCR for real pages right now."
    },
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
  )
}

@Composable
fun OfflineVoicesOverviewCard(
  activeEngineLabel: String,
  offlineVoiceCount: Int,
  onlineVoiceCount: Int,
  installedVoices: List<InstalledTtsVoice>,
  selectedLocaleTag: String = VoiceReaderLogic.DEFAULT_VOICE_LOCALE_TAG,
  lockVoiceLanguage: Boolean = true,
  onDownloadOfflineVoices: () -> Unit,
  onOpenSystemTtsSettings: () -> Unit,
  onPreviewVoice: (InstalledTtsVoice) -> Unit
) {
  var showBrowserDialog by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(
          imageVector = Icons.Default.CloudOff,
          contentDescription = null,
          tint = if (offlineVoiceCount > 0) EmeraldGreen else MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (offlineVoiceCount > 0) {
              "$offlineVoiceCount offline voices ready"
            } else {
              "No extra offline voices reported"
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = buildString {
              append(activeEngineLabel)
              if (onlineVoiceCount > 0) append(" • $onlineVoiceCount online-only")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      Button(
        onClick = onDownloadOfflineVoices,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("voice_install_tts_data_button")
      ) {
        Icon(
          imageVector = Icons.Default.Download,
          contentDescription = null,
          modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.voice_reader_install_voices),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold
        )
      }

      Spacer(modifier = Modifier.height(6.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        OutlinedButton(
          onClick = { showBrowserDialog = true },
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier
            .weight(1f)
            .testTag("voice_browse_installed_button")
        ) {
          Icon(
            imageVector = Icons.Default.VolumeUp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = "Browse (${installedVoices.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        OutlinedButton(
          onClick = onOpenSystemTtsSettings,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier
            .weight(1f)
            .testTag("voice_open_tts_settings_button")
        ) {
          Icon(
            imageVector = Icons.Default.SettingsVoice,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = stringResource(R.string.voice_reader_tts_settings),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }

  if (showBrowserDialog) {
    InstalledVoicesBrowserDialog(
      engineLabel = activeEngineLabel,
      voices = installedVoices,
      selectedLocaleTag = selectedLocaleTag,
      lockVoiceLanguage = lockVoiceLanguage,
      onPreview = onPreviewVoice,
      onDownloadMore = {
        showBrowserDialog = false
        onDownloadOfflineVoices()
      },
      onDismiss = { showBrowserDialog = false }
    )
  }
}

@Composable
private fun InstalledVoicesBrowserDialog(
  engineLabel: String,
  voices: List<InstalledTtsVoice>,
  selectedLocaleTag: String,
  lockVoiceLanguage: Boolean,
  onPreview: (InstalledTtsVoice) -> Unit,
  onDownloadMore: () -> Unit,
  onDismiss: () -> Unit
) {
  var offlineOnly by remember { mutableStateOf(true) }
  var localeOnly by remember(lockVoiceLanguage) { mutableStateOf(lockVoiceLanguage) }
  val filtered = remember(voices, offlineOnly, localeOnly, selectedLocaleTag) {
    val localePool = VoiceReaderLogic.filterVoicesForLocale(
      availableVoices = voices,
      targetLocaleTag = selectedLocaleTag,
      lockLanguage = localeOnly
    )
    if (offlineOnly) localePool.filterNot { it.isNetworkRequired } else localePool
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Column {
        Text(
          text = stringResource(R.string.voice_reader_browse_voices),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = engineLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary
        )
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilterChip(
            selected = offlineOnly,
            onClick = { offlineOnly = !offlineOnly },
            label = { Text("Offline Only") },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primary,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimary
            )
          )
          FilterChip(
            selected = localeOnly,
            onClick = { localeOnly = !localeOnly },
            label = {
              Text(
                if (localeOnly) {
                  VoiceReaderLogic.normalizeLocaleTag(selectedLocaleTag)
                } else {
                  stringResource(R.string.voice_language_all_languages)
                }
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.primary,
              selectedLabelColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.testTag("voice_browser_locale_chip")
          )
          Text(
            text = "${filtered.size} shown",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (filtered.isEmpty()) {
          Text(
            text = if (offlineOnly && voices.isNotEmpty()) {
              "No offline voices found for this filter. Tap Download More below or toggle Offline Only off."
            } else {
              "This engine did not expose an individual voice list. Tap Download More or install a free neural engine like SherpaTTS."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(filtered, key = { it.name }) { voice ->
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = voice.displayLabel,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                  IconButton(onClick = { onPreview(voice) }) {
                    Icon(
                      imageVector = Icons.Default.VolumeUp,
                      contentDescription = "Preview ${voice.displayLabel}",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Done", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDownloadMore) {
        Text("Download More", color = ElectricCyan, fontWeight = FontWeight.SemiBold)
      }
    }
  )
}

@Composable
fun FreeVoiceEnginesCatalog(
  installedEngines: List<InstalledTtsEngine>,
  selectedEnginePackage: String?,
  onSelectEngine: (String) -> Unit,
  onDownloadVoicesForEngine: (String) -> Unit,
  onOpenExternalUrl: (String) -> Unit
) {
  Text(
    text = stringResource(R.string.voice_reader_free_engines_title),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    fontWeight = FontWeight.Bold
  )
  Spacer(modifier = Modifier.height(4.dp))
  Text(
    text = "Install any free offline engine below, download Piper/Kokoro voices inside it, then return here — it appears automatically.",
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
  )
  Spacer(modifier = Modifier.height(8.dp))

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FreeVoiceProviders.OFFLINE_ANDROID_ENGINES.forEach { provider ->
      val installedPkg = FreeVoiceProviders.findInstalledPackage(provider, installedEngines)
      val isInstalled = installedPkg != null
      val isActive = isInstalled && (
        selectedEnginePackage == installedPkg ||
          (selectedEnginePackage.isNullOrBlank() && installedEngines.any { it.packageName == installedPkg && it.isSystemDefault })
        )

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
          1.dp,
          if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("free_voice_provider_${provider.id}")
      ) {
        Column(modifier = Modifier.padding(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = provider.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = provider.tag,
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
              )
            }
            if (isInstalled) {
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(8.dp))
                  .background(EmeraldGreen.copy(alpha = 0.18f))
                  .padding(horizontal = 8.dp, vertical = 3.dp)
              ) {
                Text(
                  text = if (isActive) "Active" else "Installed",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = EmeraldGreen
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = provider.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )

          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            if (installedPkg != null) {
              if (!isActive) {
                Button(
                  onClick = { onSelectEngine(installedPkg) },
                  colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                  ),
                  shape = RoundedCornerShape(10.dp),
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                  Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Use Engine", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
              }
              OutlinedButton(
                onClick = { onDownloadVoicesForEngine(installedPkg) },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
              ) {
                Icon(
                  Icons.Default.Download,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  "Download Voices",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurface
                )
              }
            }
            provider.links.forEach { link ->
              OutlinedButton(
                onClick = { onOpenExternalUrl(link.url) },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = link.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurface
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun CustomTtsServerConfigSection(
  config: CustomTtsConfig,
  testState: CustomTtsTestState,
  onApplyPreset: (CustomTtsPreset) -> Unit,
  onUpdateConfig: ((CustomTtsConfig) -> CustomTtsConfig) -> Unit,
  onTestConnection: () -> Unit
) {
  var showApiKey by remember { mutableStateOf(false) }

  Text(
    text = stringResource(R.string.voice_reader_custom_server_title),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    fontWeight = FontWeight.Bold
  )
  Spacer(modifier = Modifier.height(4.dp))
  Text(
    text = "Connect any free OpenAI-compatible /v1/audio/speech server (e.g. Kokoro-FastAPI, Piper, or AllTalk running in Termux or over HTTPS). Separate voices with commas for automatic multi-speaker casting.",
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
  )
  Spacer(modifier = Modifier.height(8.dp))

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    FreeVoiceProviders.CUSTOM_SERVER_PRESETS.forEach { preset ->
      val selected = config.presetId == preset.id
      FilterChip(
        selected = selected,
        onClick = { onApplyPreset(preset) },
        label = { Text(preset.label, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
          selectedContainerColor = MaterialTheme.colorScheme.primary,
          selectedLabelColor = MaterialTheme.colorScheme.onPrimary
        ),
        modifier = Modifier.testTag("custom_tts_preset_${preset.id}")
      )
    }
  }

  Spacer(modifier = Modifier.height(8.dp))
  val fieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
  )

  OutlinedTextField(
    value = config.endpointUrl,
    onValueChange = { url -> onUpdateConfig { it.copy(endpointUrl = url) } },
    label = { Text("Speech Endpoint URL") },
    placeholder = { Text("http://127.0.0.1:8880/v1/audio/speech") },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    colors = fieldColors,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("custom_tts_url_input")
  )
  Spacer(modifier = Modifier.height(8.dp))

  OutlinedTextField(
    value = config.model,
    onValueChange = { model -> onUpdateConfig { it.copy(model = model) } },
    label = { Text("Model") },
    placeholder = { Text("kokoro") },
    singleLine = true,
    colors = fieldColors,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("custom_tts_model_input")
  )
  Spacer(modifier = Modifier.height(8.dp))

  OutlinedTextField(
    value = config.voicesCsv,
    onValueChange = { voices -> onUpdateConfig { it.copy(voicesCsv = voices) } },
    label = { Text("Voices (comma-separated)") },
    placeholder = { Text("af_heart, am_adam, af_bella") },
    maxLines = 3,
    colors = fieldColors,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("custom_tts_voices_input")
  )
  Spacer(modifier = Modifier.height(8.dp))

  OutlinedTextField(
    value = config.apiKey,
    onValueChange = { key -> onUpdateConfig { it.copy(apiKey = key) } },
    label = { Text("API Key (optional)") },
    placeholder = { Text("Leave blank for local/free servers") },
    singleLine = true,
    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
    trailingIcon = {
      IconButton(onClick = { showApiKey = !showApiKey }) {
        Icon(
          imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
          contentDescription = if (showApiKey) "Hide API key" else "Show API key",
          tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    },
    colors = fieldColors,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("custom_tts_key_input")
  )

  Spacer(modifier = Modifier.height(10.dp))
  Button(
    onClick = onTestConnection,
    enabled = testState !is CustomTtsTestState.Testing,
    colors = ButtonDefaults.buttonColors(
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary
    ),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("custom_tts_test_button")
  ) {
    if (testState is CustomTtsTestState.Testing) {
      CircularProgressIndicator(
        color = MaterialTheme.colorScheme.onPrimary,
        strokeWidth = 2.dp,
        modifier = Modifier.size(16.dp)
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text("Testing…", fontWeight = FontWeight.Bold)
    } else {
      Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(stringResource(R.string.voice_reader_custom_server_test), fontWeight = FontWeight.Bold)
    }
  }

  when (testState) {
    is CustomTtsTestState.Success -> {
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = testState.message,
        style = MaterialTheme.typography.bodySmall,
        color = EmeraldGreen
      )
    }
    is CustomTtsTestState.Error -> {
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = testState.message,
        style = MaterialTheme.typography.bodySmall,
        color = CoralRose
      )
    }
    else -> Unit
  }
}
