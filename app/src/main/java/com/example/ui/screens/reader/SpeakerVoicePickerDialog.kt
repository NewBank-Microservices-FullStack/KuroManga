package com.example.ui.screens.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.voice.CastMemberUi
import com.example.voice.InstalledTtsVoice
import com.example.voice.VoiceEngineMode
import com.example.voice.VoiceReaderLogic
import kotlin.math.roundToInt

@Composable
fun SpeakerVoicePickerDialog(
  member: CastMemberUi,
  engineMode: VoiceEngineMode,
  installedVoices: List<InstalledTtsVoice>,
  customVoices: List<String>,
  targetLocaleTag: String = VoiceReaderLogic.DEFAULT_VOICE_LOCALE_TAG,
  lockVoiceLanguage: Boolean = true,
  onPreviewAndroidVoice: (voiceName: String?, pitchOffset: Float, rateMultiplier: Float) -> Unit,
  onPreviewCustomVoice: (voiceName: String, rateMultiplier: Float) -> Unit,
  onSave: (aiVoice: String?, androidVoice: String?, customVoice: String?, pitchOffset: Float, rateMultiplier: Float) -> Unit,
  onReset: () -> Unit,
  onDismiss: () -> Unit
) {
  var selectedAiVoice by remember(member) { mutableStateOf(member.assignedAiVoice) }
  var selectedAndroidVoice by remember(member) { mutableStateOf(member.assignedAndroidVoice) }
  var selectedCustomVoice by remember(member) { mutableStateOf(member.assignedCustomVoice) }
  var pitchOffset by remember(member) { mutableFloatStateOf(member.pitchOffset) }
  var rateMultiplier by remember(member) { mutableFloatStateOf(member.rateMultiplier) }
  var localOnly by remember { mutableStateOf(true) }
  var matchSelectedLanguage by remember(lockVoiceLanguage) { mutableStateOf(lockVoiceLanguage) }

  val filteredAndroidVoices = remember(installedVoices, localOnly, matchSelectedLanguage, targetLocaleTag) {
    val localePool = VoiceReaderLogic.filterVoicesForLocale(
      availableVoices = installedVoices,
      targetLocaleTag = targetLocaleTag,
      lockLanguage = matchSelectedLanguage
    )
    val offlineSubset = if (localOnly) localePool.filterNot { it.isNetworkRequired } else localePool
    offlineSubset.ifEmpty { localePool }
  }
  val selectedLocaleLabel = remember(targetLocaleTag) {
    VoiceReaderLogic.formatLocaleDisplayLabel(targetLocaleTag)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Column {
        Text(
          text = "Voice for ${member.speakerName}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = member.archetype.displayLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary
        )
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        if (engineMode == VoiceEngineMode.ANDROID_TTS) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            FilterChip(
              selected = localOnly,
              onClick = { localOnly = !localOnly },
              label = { Text("Local Offline") },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
              ),
              modifier = Modifier.testTag("voice_picker_local_only_chip")
            )
            FilterChip(
              selected = matchSelectedLanguage,
              onClick = { matchSelectedLanguage = !matchSelectedLanguage },
              label = {
                Text(
                  text = if (matchSelectedLanguage) targetLocaleLabelShort(targetLocaleTag) else "All Languages",
                  maxLines = 1
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
              ),
              modifier = Modifier.testTag("voice_picker_language_filter_chip")
            )
          }
          Text(
            text = if (matchSelectedLanguage) {
              "${filteredAndroidVoices.size} $selectedLocaleLabel voice${if (filteredAndroidVoices.size == 1) "" else "s"}"
            } else {
              "${filteredAndroidVoices.size} voices (all languages)"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(modifier = Modifier.height(6.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "Pitch Offset",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val pitchPct = (pitchOffset * 100).roundToInt()
            Text(
              text = if (pitchPct >= 0) "+$pitchPct%" else "$pitchPct%",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold
            )
          }
          Slider(
            value = pitchOffset,
            onValueChange = { pitchOffset = it },
            valueRange = -0.25f..0.25f,
            colors = SliderDefaults.colors(
              thumbColor = MaterialTheme.colorScheme.primary,
              activeTrackColor = MaterialTheme.colorScheme.primary
            )
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "Speaker Speed",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
              text = "${((rateMultiplier * 100).roundToInt() / 100f)}x",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold
            )
          }
          Slider(
            value = rateMultiplier,
            onValueChange = { rateMultiplier = it },
            valueRange = 0.8f..1.25f,
            colors = SliderDefaults.colors(
              thumbColor = MaterialTheme.colorScheme.primary,
              activeTrackColor = MaterialTheme.colorScheme.primary
            )
          )

          Spacer(modifier = Modifier.height(6.dp))
          if (filteredAndroidVoices.isEmpty()) {
            Text(
              text = "No individual voices reported by this TTS engine. You can still customize pitch and speed above.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          } else {
            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              items(filteredAndroidVoices, key = { it.name }) { voice ->
                val isSelected = selectedAndroidVoice == voice.name
                Surface(
                  onClick = { selectedAndroidVoice = voice.name },
                  shape = RoundedCornerShape(10.dp),
                  color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                  border = BorderStroke(
                    1.dp,
                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                  ),
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Row(
                    modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Text(
                      text = voice.displayLabel,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurface,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f)
                    )
                    if (isSelected) {
                      Spacer(modifier = Modifier.width(4.dp))
                      Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                      )
                    }
                    IconButton(
                      onClick = { onPreviewAndroidVoice(voice.name, pitchOffset, rateMultiplier) }
                    ) {
                      Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = "Preview voice",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                      )
                    }
                  }
                }
              }
            }
          }
        } else if (engineMode == VoiceEngineMode.CUSTOM_SERVER) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "Speaker Speed",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
              text = "${((rateMultiplier * 100).roundToInt() / 100f)}x",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold
            )
          }
          Slider(
            value = rateMultiplier,
            onValueChange = { rateMultiplier = it },
            valueRange = 0.8f..1.25f,
            colors = SliderDefaults.colors(
              thumbColor = MaterialTheme.colorScheme.primary,
              activeTrackColor = MaterialTheme.colorScheme.primary
            )
          )
          Spacer(modifier = Modifier.height(6.dp))
          val pool = remember(customVoices, targetLocaleTag, matchSelectedLanguage) {
            VoiceReaderLogic.filterCustomVoicesForLocale(
              voicePool = customVoices,
              targetLocaleTag = targetLocaleTag,
              lockLanguage = matchSelectedLanguage
            )
          }
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(pool, key = { it }) { voiceName ->
              val isSelected = selectedCustomVoice == voiceName
              Surface(
                onClick = { selectedCustomVoice = voiceName },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                  1.dp,
                  if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = voiceName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(1f)
                  )
                  if (isSelected) {
                    Icon(
                      imageVector = Icons.Default.Check,
                      contentDescription = "Selected",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(16.dp)
                    )
                  }
                  IconButton(onClick = { onPreviewCustomVoice(voiceName, rateMultiplier) }) {
                    Icon(
                      imageVector = Icons.Default.VolumeUp,
                      contentDescription = "Preview custom voice",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
              }
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(VoiceReaderLogic.PREBUILT_AI_VOICES, key = { it.name }) { preset ->
              val isSelected = selectedAiVoice == preset.name
              Surface(
                onClick = { selectedAiVoice = preset.name },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                  1.dp,
                  if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = preset.name,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                      text = "${preset.tone} • ${preset.archetypeHint.displayLabel}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                  if (isSelected) {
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
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(selectedAiVoice, selectedAndroidVoice, selectedCustomVoice, pitchOffset, rateMultiplier) },
        modifier = Modifier.testTag("voice_picker_save_button")
      ) {
        Text("Save", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      Row {
        if (member.hasCustomOverride) {
          TextButton(
            onClick = onReset,
            modifier = Modifier.testTag("voice_picker_reset_button")
          ) {
            Text("Auto", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("voice_picker_cancel_button")
        ) {
          Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  )
}

private fun targetLocaleLabelShort(localeTag: String): String {
  return when (VoiceReaderLogic.normalizeLocaleTag(localeTag).lowercase()) {
    "en-us" -> "en-US Only"
    "en-gb" -> "en-GB Only"
    "en-in" -> "en-IN Only"
    "en-au" -> "en-AU Only"
    "en-ca" -> "en-CA Only"
    else -> "${VoiceReaderLogic.normalizeLocaleTag(localeTag)} Only"
  }
}
