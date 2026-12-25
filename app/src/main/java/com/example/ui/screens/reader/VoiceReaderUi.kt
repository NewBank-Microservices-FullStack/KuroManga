package com.example.ui.screens.reader

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet
import com.example.voice.BubbleType
import com.example.voice.CastMemberUi
import com.example.voice.CustomTtsConfig
import com.example.voice.CustomTtsPreset
import com.example.voice.DialogueEmotion
import com.example.voice.DialogueSourceMode
import com.example.voice.VoiceEngineMode
import com.example.voice.VoicePlaybackState
import com.example.voice.VoiceReaderLogic
import com.example.voice.VoiceReaderSettings
import com.example.voice.VoiceReaderUiState
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun VoiceCaptionMiniPlayer(
  state: VoiceReaderUiState,
  onPrevLine: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onNextLine: () -> Unit,
  onStop: () -> Unit,
  onOpenSettings: () -> Unit,
  onRetry: () -> Unit,
  onSwitchToAndroidTts: () -> Unit,
  onSwitchToOfflineOcr: () -> Unit,
  modifier: Modifier = Modifier
) {
  val playback = state.playback
  if (playback is VoicePlaybackState.Idle) return

  val showSampleNotice = when (playback) {
    is VoicePlaybackState.Playing -> playback.isSampleScript
    is VoicePlaybackState.Paused -> playback.isSampleScript
    is VoicePlaybackState.Synthesizing -> playback.isSampleScript
    is VoicePlaybackState.EmptyPage -> playback.isSampleScript
    else -> !state.isAiBackendAvailable && state.settings.dialogueSource == DialogueSourceMode.AI_VISION
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .widthIn(max = 600.dp)
      .padding(horizontal = 12.dp)
      .testTag("voice_caption_mini_player"),
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    shadowElevation = 8.dp
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
      if (showSampleNotice) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 8.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.voice_reader_sample_notice),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
          )
          TextButton(
            onClick = onSwitchToOfflineOcr,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.testTag("voice_banner_switch_ocr_button")
          ) {
            Text(
              text = stringResource(R.string.voice_reader_ocr_badge),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary
            )
          }
        }
      }

      when (playback) {
        is VoicePlaybackState.LoadingScript -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
          ) {
            CircularProgressIndicator(
              color = MaterialTheme.colorScheme.primary,
              strokeWidth = 2.dp,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = if (playback.sourceMode == DialogueSourceMode.OFFLINE_OCR) {
                "Scanning page ${playback.pageNumber} offline…"
              } else {
                "Reading page ${playback.pageNumber} dialogue…"
              },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f)
            )
            IconButton(
              onClick = onOpenSettings,
              modifier = Modifier.testTag("voice_settings_button")
            ) {
              Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = stringResource(R.string.voice_reader_settings_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            IconButton(
              onClick = onStop,
              modifier = Modifier.testTag("voice_stop_button")
            ) {
              Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = stringResource(R.string.voice_reader_stop_cd),
                tint = CoralRose
              )
            }
          }
        }

        is VoicePlaybackState.EmptyPage -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.GraphicEq,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "No dialogue on page ${playback.pageNumber}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f)
            )
            IconButton(
              onClick = onStop,
              modifier = Modifier.testTag("voice_stop_button")
            ) {
              Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = stringResource(R.string.voice_reader_stop_cd),
                tint = CoralRose
              )
            }
          }
        }

        is VoicePlaybackState.Error -> {
          Text(
            text = playback.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (playback.canSwitchToOfflineOcr) {
              Button(
                onClick = onSwitchToOfflineOcr,
                colors = ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("voice_switch_ocr_button")
              ) {
                Text(
                  text = stringResource(R.string.voice_reader_switch_ocr),
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold
                )
              }
            }
            if (playback.canSwitchToAndroidTts) {
              Button(
                onClick = onSwitchToAndroidTts,
                colors = ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("voice_switch_tts_button")
              ) {
                Text(
                  text = stringResource(R.string.voice_reader_switch_tts),
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold
                )
              }
            }
            if (playback.canRetry) {
              OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("voice_retry_button")
              ) {
                Text(
                  text = stringResource(R.string.voice_reader_retry),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurface
                )
              }
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(
              onClick = onOpenSettings,
              modifier = Modifier.testTag("voice_settings_button")
            ) {
              Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = stringResource(R.string.voice_reader_settings_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            IconButton(
              onClick = onStop,
              modifier = Modifier.testTag("voice_stop_button")
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.voice_reader_stop_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }

        is VoicePlaybackState.Playing,
        is VoicePlaybackState.Paused,
        is VoicePlaybackState.Synthesizing -> {
          val line = when (playback) {
            is VoicePlaybackState.Playing -> playback.line
            is VoicePlaybackState.Paused -> playback.line
            is VoicePlaybackState.Synthesizing -> playback.line
            else -> return@Column
          }
          val lineIndex = when (playback) {
            is VoicePlaybackState.Playing -> playback.lineIndex
            is VoicePlaybackState.Paused -> playback.lineIndex
            is VoicePlaybackState.Synthesizing -> playback.lineIndex
            else -> 0
          }
          val totalLines = when (playback) {
            is VoicePlaybackState.Playing -> playback.totalLines
            is VoicePlaybackState.Paused -> playback.totalLines
            is VoicePlaybackState.Synthesizing -> playback.totalLines
            else -> 1
          }
          val isPlaying = playback is VoicePlaybackState.Playing
          val isSynth = playback is VoicePlaybackState.Synthesizing

          val speakerColor = speakerAccentColor(VoiceReaderLogic.normalizeSpeakerKey(line.speaker))
          val emotionColor = emotionAccentColor(line.emotion, line.bubbleType)

          // Header row: status dot + speaker badge + emotion pill + counter
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (isSynth) {
              CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(12.dp)
              )
            } else {
              SpeakingStatusDot(isPlaying = isPlaying, color = speakerColor)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(speakerColor.copy(alpha = 0.20f))
                .border(1.dp, speakerColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
              Text(
                text = line.speaker,
                color = speakerColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(emotionColor.copy(alpha = 0.18f))
                .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
              Text(
                text = if (line.bubbleType == BubbleType.SPEECH) {
                  line.emotion.displayLabel
                } else {
                  "${line.bubbleType.displayLabel} • ${line.emotion.displayLabel}"
                },
                color = emotionColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
              text = "${lineIndex + 1}/$totalLines",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }

          Spacer(modifier = Modifier.height(6.dp))

          Text(
            text = if (isSynth) "Generating voice… ${line.text}" else line.text,
            style = MaterialTheme.typography.bodyMedium.copy(
              fontStyle = if (line.bubbleType == BubbleType.THOUGHT || line.bubbleType == BubbleType.NARRATION) {
                FontStyle.Italic
              } else {
                FontStyle.Normal
              },
              fontWeight = if (line.bubbleType == BubbleType.SHOUT) FontWeight.Bold else FontWeight.Medium,
              lineHeight = 19.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("voice_caption_text")
          )

          Spacer(modifier = Modifier.height(4.dp))

          // Transport & Settings Row (all IconButtons preserve full 48dp touch targets)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            IconButton(
              onClick = onOpenSettings,
              modifier = Modifier.testTag("voice_settings_button")
            ) {
              Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = stringResource(R.string.voice_reader_settings_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
              )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = onPrevLine,
                modifier = Modifier.testTag("voice_prev_line_button")
              ) {
                Icon(
                  imageVector = Icons.Default.SkipPrevious,
                  contentDescription = stringResource(R.string.voice_reader_prev_line_cd),
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(24.dp)
                )
              }

              IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.testTag("voice_play_pause_button")
              ) {
                Box(
                  modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(
                      if (isPlaying) R.string.voice_reader_pause_cd else R.string.voice_reader_play_cd
                    ),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp)
                  )
                }
              }

              IconButton(
                onClick = onNextLine,
                modifier = Modifier.testTag("voice_next_line_button")
              ) {
                Icon(
                  imageVector = Icons.Default.SkipNext,
                  contentDescription = stringResource(R.string.voice_reader_next_line_cd),
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(24.dp)
                )
              }
            }

            IconButton(
              onClick = onStop,
              modifier = Modifier.testTag("voice_stop_button")
            ) {
              Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = stringResource(R.string.voice_reader_stop_cd),
                tint = CoralRose,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }

        VoicePlaybackState.Idle -> Unit
      }
    }
  }
}

@Composable
private fun SpeakingStatusDot(isPlaying: Boolean, color: Color) {
  val alpha = if (isPlaying) {
    val transition = rememberInfiniteTransition(label = "voice_pulse")
    transition.animateFloat(
      initialValue = 0.35f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
      label = "voice_pulse_alpha"
    ).value
  } else {
    0.45f
  }
  Box(
    modifier = Modifier
      .size(8.dp)
      .alpha(alpha)
      .clip(CircleShape)
      .background(color)
  )
}

@Composable
fun VoiceReaderSettingsSheetContent(
  state: VoiceReaderUiState,
  onSelectDialogueSource: (DialogueSourceMode) -> Unit,
  onSelectEngineMode: (VoiceEngineMode) -> Unit,
  onSelectAndroidEngine: (String?) -> Unit,
  onRefreshEngines: () -> Unit,
  onOpenSystemTtsSettings: () -> Unit,
  onOpenInstallTtsData: (String?) -> Unit,
  onOpenExternalUrl: (String) -> Unit,
  onUpdateCustomTts: ((CustomTtsConfig) -> CustomTtsConfig) -> Unit,
  onApplyCustomTtsPreset: (CustomTtsPreset) -> Unit,
  onTestCustomTts: () -> Unit,
  onUpdateSettings: ((VoiceReaderSettings) -> VoiceReaderSettings) -> Unit,
  onAssignSpeakerVoice: (
    speakerKey: String,
    speakerName: String,
    aiVoice: String?,
    androidVoice: String?,
    customVoice: String?,
    pitchOffset: Float,
    rateMultiplier: Float
  ) -> Unit,
  onResetSpeakerOverride: (String) -> Unit,
  onPreviewAndroidVoice: (String?, Float, Float, String) -> Unit,
  onPreviewCustomVoice: (String, Float, String) -> Unit,
  onClose: () -> Unit
) {
  var editingMember by remember { mutableStateOf<CastMemberUi?>(null) }
  val settings = state.settings

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding(),
    contentAlignment = Alignment.TopCenter
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 600.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp)
        .testTag("voice_settings_sheet")
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.RecordVoiceOver,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.voice_reader_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
          )
        }
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("voice_settings_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close",
            tint = MaterialTheme.colorScheme.onSurface
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      DialogueSourceSelector(
        selected = settings.dialogueSource,
        isAiBackendAvailable = state.isAiBackendAvailable,
        onSelect = onSelectDialogueSource
      )

      Spacer(modifier = Modifier.height(14.dp))
      VoiceLanguageAndAccentSection(
        selectedLocaleTag = settings.voiceLocaleTag,
        lockVoiceLanguage = settings.lockVoiceLanguage,
        installedVoices = state.installedVoices,
        showInstalledCounts = settings.engineMode == VoiceEngineMode.ANDROID_TTS,
        onToggleLock = { locked -> onUpdateSettings { it.copy(lockVoiceLanguage = locked) } },
        onSelectLocale = { tag ->
          onUpdateSettings { it.copy(voiceLocaleTag = tag, lockVoiceLanguage = true) }
        }
      )

      Spacer(modifier = Modifier.height(16.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(14.dp))

      Text(
        text = "Voice Engine",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
      )
      Spacer(modifier = Modifier.height(8.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        for (mode in VoiceEngineMode.entries) {
          val selected = settings.engineMode == mode
          val label = when (mode) {
            VoiceEngineMode.ANDROID_TTS -> "Android TTS"
            VoiceEngineMode.CUSTOM_SERVER -> "Custom TTS"
            VoiceEngineMode.AI_EXPRESSIVE -> "AI Voice"
          }
          val subtitle = when (mode) {
            VoiceEngineMode.ANDROID_TTS -> if (state.offlineVoiceCount > 0) "${state.offlineVoiceCount} offline" else "Device"
            VoiceEngineMode.CUSTOM_SERVER -> if (settings.customTts.isConfigured) "Ready" else "Free server"
            VoiceEngineMode.AI_EXPRESSIVE -> if (state.isAiBackendAvailable) "Gemini TTS" else "Firebase"
          }
          Surface(
            onClick = { onSelectEngineMode(mode) },
            shape = RoundedCornerShape(14.dp),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
              width = 1.dp,
              color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier
              .weight(1f)
              .testTag("voice_engine_mode_${mode.name.lowercase()}")
          ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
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

      if (settings.engineMode == VoiceEngineMode.AI_EXPRESSIVE) {
        if (state.isAiBackendAvailable) {
          Spacer(modifier = Modifier.height(10.dp))
          VoiceToggleRow(
            title = "Fast-Lite AI Voice",
            subtitle = "Lower latency using Gemini Flash-Lite TTS",
            checked = settings.preferFastAiVoice,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(preferFastAiVoice = checked) } },
            testTag = "voice_fast_lite_switch"
          )
        } else {
          Spacer(modifier = Modifier.height(10.dp))
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.Top
            ) {
              Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                  .padding(top = 2.dp)
                  .size(18.dp)
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = state.aiNoticeBanner ?: stringResource(R.string.voice_reader_sample_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }

      if (settings.engineMode == VoiceEngineMode.CUSTOM_SERVER) {
        Spacer(modifier = Modifier.height(14.dp))
        CustomTtsServerConfigSection(
          config = settings.customTts,
          testState = state.customTtsTestState,
          onApplyPreset = onApplyCustomTtsPreset,
          onUpdateConfig = onUpdateCustomTts,
          onTestConnection = onTestCustomTts
        )
      }

      if (settings.engineMode == VoiceEngineMode.ANDROID_TTS) {
        Spacer(modifier = Modifier.height(14.dp))
        OfflineVoicesOverviewCard(
          activeEngineLabel = state.activeEngineLabel,
          offlineVoiceCount = state.offlineVoiceCount,
          onlineVoiceCount = state.onlineVoiceCount,
          installedVoices = state.installedVoices,
          selectedLocaleTag = settings.voiceLocaleTag,
          lockVoiceLanguage = settings.lockVoiceLanguage,
          onDownloadOfflineVoices = { onOpenInstallTtsData(settings.androidEnginePackage) },
          onOpenSystemTtsSettings = onOpenSystemTtsSettings,
          onPreviewVoice = { voice -> onPreviewAndroidVoice(voice.name, 0f, 1f, "Preview") }
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Installed Android TTS Engine",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
          )
          IconButton(
            onClick = onRefreshEngines,
            modifier = Modifier.testTag("voice_refresh_engines_button")
          ) {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Refresh installed TTS engines",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp)
            )
          }
        }

        Text(
          text = "Any TTS engine installed on your phone (Google, Samsung, SherpaTTS for Piper/Kokoro, RHVoice) appears here automatically.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (state.installedEngines.isEmpty()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = state.ttsStatusMessage ?: "Checking installed Android TTS engines…",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp)
            )
          }
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.installedEngines.forEach { engine ->
              val isSelected = if (settings.androidEnginePackage.isNullOrBlank()) {
                engine.isSystemDefault
              } else {
                settings.androidEnginePackage == engine.packageName
              }
              Surface(
                onClick = { onSelectAndroidEngine(engine.packageName) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                  1.dp,
                  if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("voice_tts_engine_${engine.packageName.replace('.', '_')}")
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = if (engine.isSystemDefault) "${engine.label} (Default)" else engine.label,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                      text = engine.packageName,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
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

        Spacer(modifier = Modifier.height(14.dp))
        FreeVoiceEnginesCatalog(
          installedEngines = state.installedEngines,
          selectedEnginePackage = settings.androidEnginePackage,
          onSelectEngine = { pkg -> onSelectAndroidEngine(pkg) },
          onDownloadVoicesForEngine = { pkg -> onOpenInstallTtsData(pkg) },
          onOpenExternalUrl = onOpenExternalUrl
        )
      }

      Spacer(modifier = Modifier.height(18.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(14.dp))

      Text(
        text = "Playback & Expression",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
      )
      Spacer(modifier = Modifier.height(8.dp))

      LabeledVoiceSlider(
        label = "Speech Speed",
        valueLabel = "${((settings.globalSpeed * 100).roundToInt() / 100f)}x",
        value = settings.globalSpeed,
        range = 0.6f..1.6f,
        onValueChange = { v -> onUpdateSettings { it.copy(globalSpeed = v) } },
        testTag = "voice_speed_slider"
      )

      LabeledVoiceSlider(
        label = "Emotion Intensity",
        valueLabel = "${(settings.emotionIntensity * 100).roundToInt()}%",
        value = settings.emotionIntensity,
        range = 0f..1.2f,
        onValueChange = { v -> onUpdateSettings { it.copy(emotionIntensity = v) } },
        testTag = "voice_emotion_slider"
      )

      VoiceToggleRow(
        title = "Auto-Turn Pages",
        subtitle = "Advance automatically after reading the last bubble",
        checked = settings.autoTurnPage,
        onCheckedChange = { c -> onUpdateSettings { it.copy(autoTurnPage = c) } },
        testTag = "voice_auto_turn_switch"
      )
      VoiceToggleRow(
        title = "Auto-Next Chapter",
        subtitle = "Continue into the next chapter at chapter end",
        checked = settings.autoNextChapter,
        onCheckedChange = { c -> onUpdateSettings { it.copy(autoNextChapter = c) } },
        testTag = "voice_auto_next_chapter_switch"
      )
      VoiceToggleRow(
        title = "Scroll to Bubble",
        subtitle = "Follow active dialogue position in Webtoon mode",
        checked = settings.scrollToBubble,
        onCheckedChange = { c -> onUpdateSettings { it.copy(scrollToBubble = c) } },
        testTag = "voice_scroll_bubble_switch"
      )

      Spacer(modifier = Modifier.height(16.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(14.dp))

      Text(
        text = "Chapter Cast (${state.cast.size})",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
      )
      Spacer(modifier = Modifier.height(8.dp))

      if (state.cast.isEmpty()) {
        Text(
          text = "Tap the voice button on any page to detect characters and customize their voices.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 12.dp)
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          state.cast.forEach { member ->
            CastMemberRow(
              member = member,
              engineMode = settings.engineMode,
              onPreview = {
                when (settings.engineMode) {
                  VoiceEngineMode.ANDROID_TTS -> onPreviewAndroidVoice(
                    member.assignedAndroidVoice,
                    member.pitchOffset,
                    member.rateMultiplier,
                    member.speakerName
                  )
                  VoiceEngineMode.CUSTOM_SERVER -> onPreviewCustomVoice(
                    member.assignedCustomVoice,
                    member.rateMultiplier,
                    member.speakerName
                  )
                  VoiceEngineMode.AI_EXPRESSIVE -> Unit
                }
              },
              onEdit = { editingMember = member }
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(20.dp))
    }
  }

  val target = editingMember
  if (target != null) {
    SpeakerVoicePickerDialog(
      member = target,
      engineMode = settings.engineMode,
      installedVoices = state.installedVoices,
      customVoices = settings.customTts.voiceList,
      targetLocaleTag = settings.voiceLocaleTag,
      lockVoiceLanguage = settings.lockVoiceLanguage,
      onPreviewAndroidVoice = { voiceName, pitch, rate ->
        onPreviewAndroidVoice(voiceName, pitch, rate, target.speakerName)
      },
      onPreviewCustomVoice = { voiceName, rate ->
        onPreviewCustomVoice(voiceName, rate, target.speakerName)
      },
      onSave = { aiVoice, androidVoice, customVoice, pitch, rate ->
        onAssignSpeakerVoice(target.speakerKey, target.speakerName, aiVoice, androidVoice, customVoice, pitch, rate)
        editingMember = null
      },
      onReset = {
        onResetSpeakerOverride(target.speakerKey)
        editingMember = null
      },
      onDismiss = { editingMember = null }
    )
  }
}

@Composable
private fun CastMemberRow(
  member: CastMemberUi,
  engineMode: VoiceEngineMode,
  onPreview: () -> Unit,
  onEdit: () -> Unit
) {
  val accent = speakerAccentColor(member.speakerKey)
  val assignedLabel = when (engineMode) {
    VoiceEngineMode.AI_EXPRESSIVE -> "AI • ${member.assignedAiVoice}"
    VoiceEngineMode.CUSTOM_SERVER -> "Custom • ${member.assignedCustomVoice}"
    VoiceEngineMode.ANDROID_TTS -> member.assignedAndroidVoiceLabel
  }
  Surface(
    onClick = onEdit,
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("voice_cast_member_${member.speakerKey}")
  ) {
    Row(
      modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(CircleShape)
          .background(accent.copy(alpha = 0.22f))
          .border(1.dp, accent, CircleShape),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = member.speakerName.firstOrNull()?.uppercase() ?: "?",
          color = accent,
          fontWeight = FontWeight.Bold,
          style = MaterialTheme.typography.labelLarge
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = member.speakerName,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = "${member.archetype.displayLabel} • $assignedLabel",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      if (engineMode == VoiceEngineMode.ANDROID_TTS || engineMode == VoiceEngineMode.CUSTOM_SERVER) {
        IconButton(
          onClick = onPreview,
          modifier = Modifier.testTag("voice_preview_cast_${member.speakerKey}")
        ) {
          Icon(
            imageVector = Icons.Default.VolumeUp,
            contentDescription = "Preview ${member.speakerName} voice",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun LabeledVoiceSlider(
  label: String,
  valueLabel: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  testTag: String
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.SemiBold
    )
    Text(
      text = valueLabel,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.Bold
    )
  }
  Slider(
    value = value.coerceIn(range.start, range.endInclusive),
    onValueChange = onValueChange,
    valueRange = range,
    colors = SliderDefaults.colors(
      thumbColor = MaterialTheme.colorScheme.primary,
      activeTrackColor = MaterialTheme.colorScheme.primary
    ),
    modifier = Modifier.testTag(testTag)
  )
}

@Composable
private fun VoiceToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) }
      .padding(vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(
      modifier = Modifier
        .weight(1f)
        .padding(end = 12.dp)
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Medium
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary
      ),
      modifier = Modifier.testTag(testTag)
    )
  }
}

private fun speakerAccentColor(speakerKey: String): Color {
  val palette = listOf(CookieGold, NeonViolet, ElectricCyan, EmeraldGreen, CoralRose)
  return palette[abs(speakerKey.hashCode()) % palette.size]
}

private fun emotionAccentColor(emotion: DialogueEmotion, bubbleType: BubbleType): Color {
  if (bubbleType == BubbleType.THOUGHT || bubbleType == BubbleType.NARRATION) return NeonViolet
  return when (emotion) {
    DialogueEmotion.ANGRY, DialogueEmotion.SHOUTING, DialogueEmotion.FEARFUL -> CoralRose
    DialogueEmotion.EXCITED -> EmeraldGreen
    DialogueEmotion.WHISPER, DialogueEmotion.SAD, DialogueEmotion.CALM -> ElectricCyan
    DialogueEmotion.SARCASTIC -> CookieGold
    DialogueEmotion.NEUTRAL -> ElectricCyan
  }
}
