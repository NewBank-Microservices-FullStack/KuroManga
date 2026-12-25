package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import com.example.data.local.ChapterEntity
import com.example.data.local.MangaEntity
import com.example.data.model.ReaderMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

private const val TAG = "VoiceReaderController"

/**
 * Coordinates dialogue extraction, multi-speaker casting, dual-engine playback
 * (Android TTS and pluggable [VoiceAiService]), captions, and automatic page/chapter turns.
 */
class VoiceReaderController(
  context: Context,
  private val scope: CoroutineScope,
  private val aiService: VoiceAiService = PlaceholderVoiceAiService(),
  private val onSeekToPage: (page: Int, scrollFractionY: Float?) -> Unit,
  private val onRequestNextChapter: () -> Unit
) {

  private val appContext = context.applicationContext
  private val preferences = VoiceReaderPreferences(appContext)
  private val offlineOcrExtractor = OfflineOcrDialogueExtractor(appContext)
  private val customTtsClient = CustomTtsHttpClient()
  private val audioCacheDir = File(appContext.cacheDir, "voice_reader").apply { mkdirs() }

  private val ttsManager = AndroidTtsManager(appContext) { snapshot ->
    _uiState.update { state ->
      state.copy(
        installedEngines = snapshot.engines,
        installedVoices = snapshot.voices,
        activeEngineLabel = snapshot.activeEngineLabel,
        isTtsReady = snapshot.isReady,
        ttsStatusMessage = snapshot.statusMessage
      )
    }
    rebuildCastUi()
  }

  private val initialSettings = preferences.loadSettings(aiService.isFirebaseConnected)
  private val _uiState = MutableStateFlow(
    VoiceReaderUiState(
      playback = VoicePlaybackState.Idle,
      settings = initialSettings,
      isAiBackendAvailable = aiService.isFirebaseConnected,
      aiNoticeBanner = if (aiService.isFirebaseConnected) null else aiService.unavailableNotice
    )
  )
  val uiState: StateFlow<VoiceReaderUiState> = _uiState.asStateFlow()

  private val scriptCache = object : LinkedHashMap<String, PageScript>(24, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PageScript>?): Boolean {
      return size > 24
    }
  }

  private val speakerDisplayNames = linkedMapOf<String, String>()
  private val speakerArchetypes = linkedMapOf<String, VoiceArchetype>()
  private val autoAiVoices = linkedMapOf<String, String>()
  private val autoAndroidVoices = linkedMapOf<String, String?>()
  private val autoCustomVoices = linkedMapOf<String, String>()
  private val castOverrides = linkedMapOf<String, SpeakerVoiceOverride>()

  private var activeManga: MangaEntity? = null
  private var activeChapter: ChapterEntity? = null
  private var activePageUrls: List<String> = emptyList()
  private var activeTotalPages: Int = 1
  private var activeReaderMode: ReaderMode = ReaderMode.WEBTOON

  private var currentScript: PageScript? = null
  private var currentPageNumber: Int = 1
  private var currentLineIndex: Int = 0
  private var isPaused: Boolean = false
  private var pendingAutoPlayNextChapter: Boolean = false

  private var playbackJob: Job? = null
  private var prefetchJob: Job? = null
  private var customTestJob: Job? = null
  private var mediaPlayer: MediaPlayer? = null

  private var ttsInitializedOnce = false

  init {
    ttsManager.setPreferredLocale(initialSettings.voiceLocaleTag, initialSettings.lockVoiceLanguage)
  }

  fun ensureTtsInitialized() {
    if (!ttsInitializedOnce) {
      ttsInitializedOnce = true
      val settings = _uiState.value.settings
      ttsManager.setPreferredLocale(settings.voiceLocaleTag, settings.lockVoiceLanguage)
      ttsManager.initialize(settings.androidEnginePackage)
    }
  }

  fun updateChapterContext(
    manga: MangaEntity?,
    chapter: ChapterEntity?,
    pageUrls: List<String>,
    totalPages: Int,
    readerMode: ReaderMode
  ) {
    val mangaChanged = manga?.id != activeManga?.id
    val chapterChanged = chapter?.id != activeChapter?.id

    activeManga = manga
    activeChapter = chapter
    activePageUrls = pageUrls
    activeTotalPages = totalPages.coerceAtLeast(1)
    activeReaderMode = readerMode

    if (mangaChanged) {
      castOverrides.clear()
      speakerDisplayNames.clear()
      speakerArchetypes.clear()
      autoAiVoices.clear()
      autoAndroidVoices.clear()
      autoCustomVoices.clear()
      if (manga != null) {
        castOverrides.putAll(preferences.loadCastOverrides(manga.id))
        castOverrides.values.forEach { override ->
          speakerDisplayNames[override.speakerKey] = override.speakerDisplayName
          speakerArchetypes.putIfAbsent(override.speakerKey, VoiceArchetype.HERO_MALE)
        }
      }
      rebuildCastUi()
    }

    if (chapterChanged) {
      currentScript = null
      currentLineIndex = 0
      prefetchJob?.cancel()
      if (pendingAutoPlayNextChapter && manga != null && chapter != null && totalPages >= 1) {
        val isOnline = !chapter.sourceUrl.isNullOrBlank() || !chapter.pageUrlsJson.isNullOrBlank() || chapter.isDownloaded
        if (!isOnline || pageUrls.isNotEmpty()) {
          pendingAutoPlayNextChapter = false
          startFromPage(1)
        }
      } else if (_uiState.value.isActive) {
        stop()
      }
    } else if (pendingAutoPlayNextChapter && manga != null && chapter != null && pageUrls.isNotEmpty()) {
      pendingAutoPlayNextChapter = false
      startFromPage(1)
    }
  }

  fun startOrToggleFromPage(pageNumber: Int) {
    if (_uiState.value.isActive) {
      togglePlayPause()
    } else {
      startFromPage(pageNumber)
    }
  }

  fun startFromPage(pageNumber: Int, startLineIndex: Int = 0) {
    if (activeManga == null || activeChapter == null) return
    ensureTtsInitialized()
    pendingAutoPlayNextChapter = false
    isPaused = false
    playbackJob?.cancel()
    prefetchJob?.cancel()
    stopAudioOutput()

    val safePage = pageNumber.coerceIn(1, activeTotalPages)
    currentPageNumber = safePage
    currentLineIndex = startLineIndex.coerceAtLeast(0)

    playbackJob = scope.launch {
      runPlaybackLoop(safePage, currentLineIndex)
    }
  }

  fun togglePlayPause() {
    val state = _uiState.value.playback
    when (state) {
      is VoicePlaybackState.Playing -> {
        isPaused = true
        val mp = mediaPlayer
        if (mp != null) {
          try {
            if (mp.isPlaying) mp.pause()
          } catch (_: Exception) {
          }
        } else {
          playbackJob?.cancel()
          ttsManager.stop()
        }
        _uiState.update {
          it.copy(
            playback = VoicePlaybackState.Paused(
              pageNumber = state.pageNumber,
              line = state.line,
              lineIndex = state.lineIndex,
              totalLines = state.totalLines,
              isSampleScript = state.isSampleScript,
              isOfflineOcr = state.isOfflineOcr
            )
          )
        }
      }
      is VoicePlaybackState.Paused -> {
        isPaused = false
        val mp = mediaPlayer
        if (mp != null) {
          try {
            mp.start()
            _uiState.update {
              it.copy(
                playback = VoicePlaybackState.Playing(
                  pageNumber = state.pageNumber,
                  line = state.line,
                  lineIndex = state.lineIndex,
                  totalLines = state.totalLines,
                  isSampleScript = state.isSampleScript,
                  isOfflineOcr = state.isOfflineOcr
                )
              )
            }
            return
          } catch (_: Exception) {
            releaseMediaPlayer()
          }
        }
        startFromPage(state.pageNumber, state.lineIndex)
      }
      is VoicePlaybackState.Error -> startFromPage(state.pageNumber, currentLineIndex)
      is VoicePlaybackState.Idle -> startFromPage(currentPageNumber, 0)
      else -> {
        // Loading or synthesizing: cancel to pause
        isPaused = true
        playbackJob?.cancel()
        stopAudioOutput()
        val line = currentScript?.lines?.getOrNull(currentLineIndex)
        if (line != null) {
          _uiState.update {
            it.copy(
              playback = VoicePlaybackState.Paused(
                pageNumber = currentPageNumber,
                line = line,
                lineIndex = currentLineIndex,
                totalLines = currentScript?.lines?.size ?: 1,
                isSampleScript = currentScript?.isSamplePlaceholder == true,
                isOfflineOcr = currentScript?.sourceMode == DialogueSourceMode.OFFLINE_OCR
              )
            )
          }
        } else {
          _uiState.update { it.copy(playback = VoicePlaybackState.Idle) }
        }
      }
    }
  }

  fun nextLine() {
    val script = currentScript
    if (script != null && currentLineIndex + 1 < script.lines.size) {
      startFromPage(script.pageNumber, currentLineIndex + 1)
    } else if (currentPageNumber < activeTotalPages) {
      val nextPage = currentPageNumber + 1
      onSeekToPage(nextPage, null)
      startFromPage(nextPage, 0)
    } else if (_uiState.value.settings.autoNextChapter) {
      pendingAutoPlayNextChapter = true
      onRequestNextChapter()
    } else {
      stop()
    }
  }

  fun prevLine() {
    val script = currentScript
    if (script != null && currentLineIndex > 0) {
      startFromPage(script.pageNumber, currentLineIndex - 1)
    } else if (currentPageNumber > 1) {
      val prevPage = currentPageNumber - 1
      onSeekToPage(prevPage, null)
      startFromPage(prevPage, 0)
    } else {
      startFromPage(1, 0)
    }
  }

  fun retryCurrentPage() {
    val key = buildPageKey(activeChapter?.id.orEmpty(), currentPageNumber)
    synchronized(scriptCache) { scriptCache.remove(key) }
    startFromPage(currentPageNumber, currentLineIndex)
  }

  fun stop() {
    pendingAutoPlayNextChapter = false
    isPaused = false
    playbackJob?.cancel()
    prefetchJob?.cancel()
    stopAudioOutput()
    _uiState.update { it.copy(playback = VoicePlaybackState.Idle) }
  }

  fun selectDialogueSource(source: DialogueSourceMode) {
    if (_uiState.value.settings.dialogueSource == source) return
    updateSettings { it.copy(dialogueSource = source) }
    currentScript = null
    prefetchJob?.cancel()
    if (_uiState.value.isActive) {
      startFromPage(currentPageNumber, 0)
    }
  }

  fun selectEngineMode(mode: VoiceEngineMode) {
    if (mode == VoiceEngineMode.AI_EXPRESSIVE && !aiService.isFirebaseConnected) {
      _uiState.update {
        it.copy(
          settings = it.settings.copy(engineMode = mode),
          aiNoticeBanner = aiService.unavailableNotice,
          playback = if (it.isActive) {
            VoicePlaybackState.Error(
              message = aiService.unavailableNotice,
              pageNumber = currentPageNumber,
              canRetry = false,
              canSwitchToAndroidTts = true
            )
          } else it.playback
        )
      }
      playbackJob?.cancel()
      stopAudioOutput()
      return
    }
    updateSettings { it.copy(engineMode = mode) }
    val state = _uiState.value.playback
    if (mode == VoiceEngineMode.ANDROID_TTS) {
      ensureTtsInitialized()
      if (state is VoicePlaybackState.Error && state.canSwitchToAndroidTts) {
        startFromPage(state.pageNumber, currentLineIndex)
      } else if (state is VoicePlaybackState.Playing || state is VoicePlaybackState.Synthesizing) {
        startFromPage(currentPageNumber, currentLineIndex)
      }
    } else if (mode == VoiceEngineMode.CUSTOM_SERVER) {
      if (state is VoicePlaybackState.Playing || state is VoicePlaybackState.Synthesizing) {
        startFromPage(currentPageNumber, currentLineIndex)
      }
    }
  }

  fun updateCustomTts(transform: (CustomTtsConfig) -> CustomTtsConfig) {
    val updatedCustom = transform(_uiState.value.settings.customTts)
    val updated = _uiState.value.settings.copy(customTts = updatedCustom)
    preferences.saveSettings(updated)
    autoCustomVoices.clear()
    _uiState.update {
      it.copy(settings = updated, customTtsTestState = CustomTtsTestState.Idle)
    }
    rebuildCastUi()
  }

  fun applyCustomTtsPreset(preset: CustomTtsPreset) {
    updateCustomTts {
      it.copy(
        presetId = preset.id,
        endpointUrl = preset.defaultEndpoint,
        model = preset.defaultModel,
        voicesCsv = preset.defaultVoicesCsv
      )
    }
  }

  fun testCustomTts() {
    val config = _uiState.value.settings.customTts
    if (!config.isConfigured) {
      _uiState.update {
        it.copy(customTtsTestState = CustomTtsTestState.Error("Enter a valid http:// or https:// endpoint URL first."))
      }
      return
    }
    customTestJob?.cancel()
    _uiState.update { it.copy(customTtsTestState = CustomTtsTestState.Testing) }
    val voice = config.voiceList.first()
    val speed = _uiState.value.settings.globalSpeed
    customTestJob = scope.launch {
      val result = customTtsClient.synthesize(
        config = config,
        text = "Hello! KuroManga is connected to your custom voice server.",
        voice = voice,
        speed = speed
      )
      when (result) {
        is CustomTtsResult.Audio -> {
          val file = File(audioCacheDir, "custom_test_${System.currentTimeMillis()}.${result.extension}")
          withContext(Dispatchers.IO) { file.writeBytes(result.bytes) }
          _uiState.update {
            it.copy(customTtsTestState = CustomTtsTestState.Success("Connected! Playing sample with '$voice'."))
          }
          playAudioFile(file)
        }
        is CustomTtsResult.Failure -> {
          _uiState.update {
            it.copy(customTtsTestState = CustomTtsTestState.Error(result.message))
          }
        }
      }
    }
  }

  fun selectAndroidEngine(packageName: String?) {
    val normalized = packageName?.takeIf { it.isNotBlank() }
    updateSettings { it.copy(androidEnginePackage = normalized) }
    autoAndroidVoices.clear()
    ttsInitializedOnce = true
    ttsManager.initialize(normalized)
    if (_uiState.value.isPlaying) {
      startFromPage(currentPageNumber, currentLineIndex)
    }
  }

  fun refreshTtsEngines() {
    ttsInitializedOnce = true
    ttsManager.refreshCatalog()
  }

  fun updateSettings(transform: (VoiceReaderSettings) -> VoiceReaderSettings) {
    val previous = _uiState.value.settings
    val rawUpdated = transform(previous)
    val updated = rawUpdated.copy(
      voiceLocaleTag = VoiceReaderLogic.normalizeLocaleTag(rawUpdated.voiceLocaleTag)
    )
    preferences.saveSettings(updated)
    _uiState.update { it.copy(settings = updated) }

    val localeChanged = previous.voiceLocaleTag != updated.voiceLocaleTag ||
      previous.lockVoiceLanguage != updated.lockVoiceLanguage
    if (localeChanged) {
      autoAndroidVoices.clear()
      autoCustomVoices.clear()
      ttsManager.setPreferredLocale(updated.voiceLocaleTag, updated.lockVoiceLanguage)
      rebuildCastUi()
    }
  }

  fun assignSpeakerVoice(
    speakerKey: String,
    speakerDisplayName: String,
    aiVoiceName: String?,
    androidVoiceName: String?,
    customVoiceName: String?,
    pitchOffset: Float,
    rateMultiplier: Float
  ) {
    val normalized = VoiceReaderLogic.normalizeSpeakerKey(speakerKey)
    val override = SpeakerVoiceOverride(
      speakerKey = normalized,
      speakerDisplayName = speakerDisplayName,
      aiVoiceName = aiVoiceName?.takeIf { it.isNotBlank() },
      androidVoiceName = androidVoiceName?.takeIf { it.isNotBlank() },
      customVoiceName = customVoiceName?.takeIf { it.isNotBlank() },
      pitchOffset = pitchOffset.coerceIn(-0.25f, 0.25f),
      rateMultiplier = rateMultiplier.coerceIn(0.8f, 1.25f)
    )
    castOverrides[normalized] = override
    speakerDisplayNames[normalized] = speakerDisplayName
    speakerArchetypes.putIfAbsent(normalized, VoiceArchetype.HERO_MALE)
    activeManga?.let { preferences.saveCastOverrides(it.id, castOverrides) }
    rebuildCastUi()
  }

  fun resetSpeakerOverride(speakerKey: String) {
    val normalized = VoiceReaderLogic.normalizeSpeakerKey(speakerKey)
    castOverrides.remove(normalized)
    activeManga?.let { preferences.saveCastOverrides(it.id, castOverrides) }
    rebuildCastUi()
  }

  fun previewAndroidVoice(
    voiceName: String?,
    pitchOffset: Float,
    rateMultiplier: Float,
    speakerName: String
  ) {
    ensureTtsInitialized()
    val settings = _uiState.value.settings
    val prosody = VoiceReaderLogic.computeProsody(
      emotion = DialogueEmotion.NEUTRAL,
      bubbleType = BubbleType.SPEECH,
      globalSpeed = settings.globalSpeed,
      emotionIntensity = settings.emotionIntensity,
      speakerPitchOffset = pitchOffset,
      speakerRateMultiplier = rateMultiplier
    )
    ttsManager.preview(
      voiceName = voiceName,
      prosody = prosody,
      sampleText = "Hello! I am reading as $speakerName in KuroManga.",
      localeTag = settings.voiceLocaleTag,
      lockLanguage = settings.lockVoiceLanguage
    )
  }

  fun previewCustomVoice(voiceName: String, rateMultiplier: Float, speakerName: String) {
    val config = _uiState.value.settings.customTts
    if (!config.isConfigured) {
      _uiState.update {
        it.copy(customTtsTestState = CustomTtsTestState.Error("Set a Custom TTS endpoint URL before previewing."))
      }
      return
    }
    customTestJob?.cancel()
    val speed = (_uiState.value.settings.globalSpeed * rateMultiplier).coerceIn(0.55f, 1.85f)
    customTestJob = scope.launch {
      val result = customTtsClient.synthesize(
        config = config,
        text = "Hello! I am reading as $speakerName.",
        voice = voiceName,
        speed = speed
      )
      if (result is CustomTtsResult.Audio) {
        val file = File(audioCacheDir, "custom_preview_${System.currentTimeMillis()}.${result.extension}")
        withContext(Dispatchers.IO) { file.writeBytes(result.bytes) }
        playAudioFile(file)
      } else if (result is CustomTtsResult.Failure) {
        _uiState.update { it.copy(customTtsTestState = CustomTtsTestState.Error(result.message)) }
      }
    }
  }

  fun release() {
    customTestJob?.cancel()
    stop()
    ttsManager.shutdown()
    offlineOcrExtractor.close()
  }

  private suspend fun runPlaybackLoop(startPage: Int, initialLineIndex: Int) {
    var page = startPage
    var lineIdx = initialLineIndex

    while (scope.isActive) {
      val manga = activeManga ?: break
      val chapter = activeChapter ?: break
      if (page > activeTotalPages) {
        if (_uiState.value.settings.autoNextChapter) {
          pendingAutoPlayNextChapter = true
          withContext(Dispatchers.Main) { onRequestNextChapter() }
          return
        } else {
          _uiState.update { it.copy(playback = VoicePlaybackState.Idle) }
          return
        }
      }

      currentPageNumber = page
      val activeSource = _uiState.value.settings.dialogueSource
      _uiState.update { it.copy(playback = VoicePlaybackState.LoadingScript(page, activeSource)) }

      val script = try {
        fetchOrCacheScript(manga, chapter, page, activeSource)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Failed extracting page $page script", e)
        _uiState.update {
          it.copy(
            playback = VoicePlaybackState.Error(
              message = e.localizedMessage ?: "Failed to read dialogue on page $page.",
              pageNumber = page,
              canRetry = true,
              canSwitchToAndroidTts = false,
              canSwitchToOfflineOcr = activeSource == DialogueSourceMode.AI_VISION
            )
          )
        }
        return
      }

      currentScript = script
      registerSpeakers(script)
      val isOfflineOcr = script.sourceMode == DialogueSourceMode.OFFLINE_OCR

      if (script.lines.isEmpty()) {
        _uiState.update {
          it.copy(playback = VoicePlaybackState.EmptyPage(page, script.isSamplePlaceholder, isOfflineOcr))
        }
        delay(1200L)
        if (_uiState.value.settings.autoTurnPage && page < activeTotalPages) {
          page += 1
          lineIdx = 0
          withContext(Dispatchers.Main) { onSeekToPage(page, null) }
          delay(350L)
          continue
        } else {
          _uiState.update { it.copy(playback = VoicePlaybackState.Idle) }
          return
        }
      }

      val safeStart = lineIdx.coerceIn(0, script.lines.lastIndex)
      for (i in safeStart until script.lines.size) {
        if (!scope.isActive) return
        currentLineIndex = i
        val line = script.lines[i]
        val settings = _uiState.value.settings

        if (i >= script.lines.size - 2 && page < activeTotalPages) {
          prefetchPage(manga, chapter, page + 1, activeSource)
        }

        if (settings.scrollToBubble && activeReaderMode == ReaderMode.WEBTOON) {
          val fraction = (line.boxY / 1000f).coerceIn(0f, 0.92f)
          withContext(Dispatchers.Main) { onSeekToPage(page, fraction) }
        }

        val speakerKey = VoiceReaderLogic.normalizeSpeakerKey(line.speaker)
        val override = castOverrides[speakerKey]
        val pitchOffset = override?.pitchOffset ?: VoiceReaderLogic.defaultPitchOffsetFor(speakerKey, line.voiceArchetype)
        val rateMult = override?.rateMultiplier ?: 1f

        val prosody = VoiceReaderLogic.computeProsody(
          emotion = line.emotion,
          bubbleType = line.bubbleType,
          globalSpeed = settings.globalSpeed,
          emotionIntensity = settings.emotionIntensity,
          speakerPitchOffset = pitchOffset,
          speakerRateMultiplier = rateMult
        )

        if (prosody.pauseBeforeMs > 0L) delay(prosody.pauseBeforeMs)

        when (settings.engineMode) {
          VoiceEngineMode.AI_EXPRESSIVE -> {
            _uiState.update {
              it.copy(
                playback = VoicePlaybackState.Synthesizing(
                  pageNumber = page,
                  line = line,
                  lineIndex = i,
                  totalLines = script.lines.size,
                  isSampleScript = script.isSamplePlaceholder,
                  isOfflineOcr = isOfflineOcr
                )
              )
            }
            val aiVoice = resolveAiVoice(speakerKey, line.voiceArchetype)
            val style = VoiceReaderLogic.buildStyleDirection(
              line = line,
              targetLocaleTag = settings.voiceLocaleTag,
              lockLanguage = settings.lockVoiceLanguage
            )
            val result = withContext(Dispatchers.IO) {
              aiService.synthesizeSpeech(
                SpeechSynthesisRequest(
                  line = line,
                  voiceName = aiVoice,
                  styleDirection = style,
                  preferFastLite = settings.preferFastAiVoice
                )
              )
            }
            when (result) {
              is SpeechSynthesisResult.AudioWav -> {
                val wavFile = File(audioCacheDir, "${line.id}_${aiVoice}.wav")
                withContext(Dispatchers.IO) { wavFile.writeBytes(result.bytes) }
                _uiState.update {
                  it.copy(
                    playback = VoicePlaybackState.Playing(
                      pageNumber = page,
                      line = line,
                      lineIndex = i,
                      totalLines = script.lines.size,
                      isSampleScript = script.isSamplePlaceholder,
                      isOfflineOcr = isOfflineOcr
                    )
                  )
                }
                playAudioFile(wavFile)
              }
              is SpeechSynthesisResult.Unavailable -> {
                _uiState.update {
                  it.copy(
                    playback = VoicePlaybackState.Error(
                      message = result.reason,
                      pageNumber = page,
                      canRetry = false,
                      canSwitchToAndroidTts = true
                    )
                  )
                }
                return
              }
              is SpeechSynthesisResult.Failure -> {
                _uiState.update {
                  it.copy(
                    playback = VoicePlaybackState.Error(
                      message = result.message,
                      pageNumber = page,
                      canRetry = true,
                      canSwitchToAndroidTts = true
                    )
                  )
                }
                return
              }
            }
          }

          VoiceEngineMode.CUSTOM_SERVER -> {
            val config = settings.customTts
            if (!config.isConfigured) {
              _uiState.update {
                it.copy(
                  playback = VoicePlaybackState.Error(
                    message = "Set your Custom TTS server URL in Voice Settings (e.g., Kokoro-FastAPI or Piper), or switch to Android TTS.",
                    pageNumber = page,
                    canRetry = false,
                    canSwitchToAndroidTts = true
                  )
                )
              }
              return
            }
            val customVoice = resolveCustomVoice(speakerKey)
            val cacheKey = "${line.id}_${customVoice}_${(prosody.speechRate * 100).toInt()}_${config.endpointUrl.hashCode()}_${config.model.hashCode()}"
              .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val existingCached = listOf("wav", "mp3", "ogg", "flac", "m4a")
              .map { File(audioCacheDir, "cu_${cacheKey}.$it") }
              .firstOrNull { it.exists() && it.length() > 0L }

            val audioFile: File = if (existingCached != null) {
              existingCached
            } else {
              _uiState.update {
                it.copy(
                  playback = VoicePlaybackState.Synthesizing(
                    pageNumber = page,
                    line = line,
                    lineIndex = i,
                    totalLines = script.lines.size,
                    isSampleScript = script.isSamplePlaceholder,
                    isOfflineOcr = isOfflineOcr
                  )
                )
              }
              val result = customTtsClient.synthesize(
                config = config,
                text = line.text,
                voice = customVoice,
                speed = prosody.speechRate
              )
              when (result) {
                is CustomTtsResult.Audio -> {
                  val outFile = File(audioCacheDir, "cu_${cacheKey}.${result.extension}")
                  withContext(Dispatchers.IO) { outFile.writeBytes(result.bytes) }
                  outFile
                }
                is CustomTtsResult.Failure -> {
                  _uiState.update {
                    it.copy(
                      playback = VoicePlaybackState.Error(
                        message = result.message,
                        pageNumber = page,
                        canRetry = result.isTransient,
                        canSwitchToAndroidTts = true
                      )
                    )
                  }
                  return
                }
              }
            }

            _uiState.update {
              it.copy(
                playback = VoicePlaybackState.Playing(
                  pageNumber = page,
                  line = line,
                  lineIndex = i,
                  totalLines = script.lines.size,
                  isSampleScript = script.isSamplePlaceholder,
                  isOfflineOcr = isOfflineOcr
                )
              )
            }
            playAudioFile(audioFile)
          }

          VoiceEngineMode.ANDROID_TTS -> {
            val ready = ttsManager.ensureReady()
            if (!ready) {
              _uiState.update {
                it.copy(
                  playback = VoicePlaybackState.Error(
                    message = _uiState.value.ttsStatusMessage
                      ?: "Android TTS engine is unavailable. Open Voice Settings to choose another engine.",
                    pageNumber = page,
                    canRetry = true,
                    canSwitchToAndroidTts = false
                  )
                )
              }
              return
            }
            val androidVoice = resolveAndroidVoice(speakerKey)
            _uiState.update {
              it.copy(
                playback = VoicePlaybackState.Playing(
                  pageNumber = page,
                  line = line,
                  lineIndex = i,
                  totalLines = script.lines.size,
                  isSampleScript = script.isSamplePlaceholder,
                  isOfflineOcr = isOfflineOcr
                )
              )
            }
            val speakResult = ttsManager.speak(
              text = line.text,
              voiceName = androidVoice,
              prosody = prosody,
              localeTag = settings.voiceLocaleTag,
              lockLanguage = settings.lockVoiceLanguage
            )
            if (isPaused) return
            if (speakResult.isFailure) {
              _uiState.update {
                it.copy(
                  playback = VoicePlaybackState.Error(
                    message = speakResult.exceptionOrNull()?.localizedMessage ?: "Android TTS playback failed.",
                    pageNumber = page,
                    canRetry = true,
                    canSwitchToAndroidTts = false
                  )
                )
              }
              return
            }
          }
        }

        if (isPaused) return
        if (prosody.pauseAfterMs > 0L) delay(prosody.pauseAfterMs)
      }

      val afterSettings = _uiState.value.settings
      if (afterSettings.autoTurnPage && page < activeTotalPages) {
        page += 1
        lineIdx = 0
        withContext(Dispatchers.Main) { onSeekToPage(page, null) }
        delay(380L)
      } else if (afterSettings.autoNextChapter && page >= activeTotalPages) {
        pendingAutoPlayNextChapter = true
        withContext(Dispatchers.Main) { onRequestNextChapter() }
        return
      } else {
        _uiState.update { it.copy(playback = VoicePlaybackState.Idle) }
        return
      }
    }
  }

  private fun prefetchPage(
    manga: MangaEntity,
    chapter: ChapterEntity,
    nextPage: Int,
    source: DialogueSourceMode
  ) {
    val key = buildPageKey(chapter.id, nextPage, source)
    val alreadyCached = synchronized(scriptCache) { scriptCache.containsKey(key) }
    if (alreadyCached) return
    prefetchJob?.cancel()
    prefetchJob = scope.launch(Dispatchers.IO) {
      try {
        fetchOrCacheScript(manga, chapter, nextPage, source)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
  }

  private suspend fun fetchOrCacheScript(
    manga: MangaEntity,
    chapter: ChapterEntity,
    pageNumber: Int,
    source: DialogueSourceMode
  ): PageScript {
    val key = buildPageKey(chapter.id, pageNumber, source)
    synchronized(scriptCache) { scriptCache[key] }?.let { return it }

    val direction = when (activeReaderMode) {
      ReaderMode.WEBTOON -> ReadingDirectionHint.VERTICAL_WEBTOON
      ReaderMode.MANGA_RTL -> ReadingDirectionHint.RTL_MANGA
      ReaderMode.COMIC_LTR -> ReadingDirectionHint.LTR_COMIC
    }
    val url = activePageUrls.getOrNull(pageNumber - 1)
    val request = PageExtractionRequest(
      mangaTitle = manga.title,
      chapterId = chapter.id,
      chapterNumber = chapter.chapterNumber,
      pageNumber = pageNumber,
      pageKey = key,
      pageUrl = url,
      sourceName = manga.sourceName,
      chapterSourceUrl = chapter.sourceUrl,
      mangaSourceUrl = manga.sourceUrl,
      readingDirection = direction,
      knownSpeakers = speakerDisplayNames.values.toList()
    )
    val extracted = withContext(Dispatchers.IO) {
      when (source) {
        DialogueSourceMode.OFFLINE_OCR -> offlineOcrExtractor.extractPageScript(request)
        DialogueSourceMode.AI_VISION -> aiService.extractPageScript(request)
      }
    }
    synchronized(scriptCache) { scriptCache[key] = extracted }
    return extracted
  }

  private fun buildPageKey(
    chapterId: String,
    pageNumber: Int,
    source: DialogueSourceMode = _uiState.value.settings.dialogueSource
  ): String = "${chapterId}_p${pageNumber}_${source.name}"

  private fun registerSpeakers(script: PageScript) {
    var changed = false
    for (line in script.lines) {
      val key = VoiceReaderLogic.normalizeSpeakerKey(line.speaker)
      if (!speakerDisplayNames.containsKey(key)) {
        speakerDisplayNames[key] = line.speaker
        speakerArchetypes[key] = line.voiceArchetype
        changed = true
      }
      resolveAiVoice(key, line.voiceArchetype)
      resolveAndroidVoice(key)
      resolveCustomVoice(key)
    }
    if (changed) rebuildCastUi()
  }

  private fun resolveAiVoice(speakerKey: String, archetype: VoiceArchetype): String {
    val assigned = VoiceReaderLogic.assignAiVoice(
      speakerKey = speakerKey,
      archetype = archetype,
      existingAssignments = autoAiVoices,
      overrideVoice = castOverrides[speakerKey]?.aiVoiceName
    )
    if (castOverrides[speakerKey]?.aiVoiceName == null) {
      autoAiVoices[speakerKey] = assigned
    }
    return assigned
  }

  private fun resolveAndroidVoice(speakerKey: String): String? {
    val state = _uiState.value
    val settings = state.settings
    val available = state.installedVoices
    val overrideVoice = castOverrides[speakerKey]?.androidVoiceName
    val assigned = VoiceReaderLogic.assignAndroidVoice(
      speakerKey = speakerKey,
      availableVoices = available,
      existingAssignments = autoAndroidVoices,
      overrideVoice = overrideVoice,
      targetLocaleTag = settings.voiceLocaleTag,
      lockLanguage = settings.lockVoiceLanguage
    )
    val eligibleOverride = !overrideVoice.isNullOrBlank() && assigned == overrideVoice
    if (!eligibleOverride) {
      autoAndroidVoices[speakerKey] = assigned
    }
    return assigned
  }

  private fun resolveCustomVoice(speakerKey: String): String {
    val settings = _uiState.value.settings
    val pool = settings.customTts.voiceList
    val overrideVoice = castOverrides[speakerKey]?.customVoiceName
    val assigned = VoiceReaderLogic.assignCustomVoice(
      speakerKey = speakerKey,
      voicePool = pool,
      existingAssignments = autoCustomVoices,
      overrideVoice = overrideVoice,
      targetLocaleTag = settings.voiceLocaleTag,
      lockLanguage = settings.lockVoiceLanguage
    )
    val eligibleOverride = !overrideVoice.isNullOrBlank() && assigned == overrideVoice
    if (!eligibleOverride) {
      autoCustomVoices[speakerKey] = assigned
    }
    return assigned
  }

  private fun rebuildCastUi() {
    val state = _uiState.value
    val settings = state.settings
    val voicesByName = state.installedVoices.associateBy { it.name }
    val lockedLabel = if (settings.lockVoiceLanguage) {
      "${VoiceReaderLogic.formatLocaleDisplayLabel(settings.voiceLocaleTag)} default"
    } else {
      "Engine Default"
    }
    val members = speakerDisplayNames.entries.map { (key, display) ->
      val archetype = speakerArchetypes[key] ?: VoiceArchetype.HERO_MALE
      val override = castOverrides[key]
      val aiVoice = resolveAiVoice(key, archetype)
      val androidVoice = resolveAndroidVoice(key)
      val customVoice = resolveCustomVoice(key)
      val androidLabel = androidVoice?.let { voicesByName[it]?.displayLabel } ?: lockedLabel
      CastMemberUi(
        speakerKey = key,
        speakerName = display,
        archetype = archetype,
        assignedAiVoice = aiVoice,
        assignedAndroidVoice = androidVoice,
        assignedAndroidVoiceLabel = androidLabel,
        assignedCustomVoice = customVoice,
        pitchOffset = override?.pitchOffset ?: VoiceReaderLogic.defaultPitchOffsetFor(key, archetype),
        rateMultiplier = override?.rateMultiplier ?: 1f,
        hasCustomOverride = override != null
      )
    }
    _uiState.update { it.copy(cast = members) }
  }

  private suspend fun playAudioFile(file: File) {
    suspendCancellableCoroutine { cont ->
      releaseMediaPlayer()
      val mp = MediaPlayer()
      mediaPlayer = mp
      cont.invokeOnCancellation { releaseMediaPlayer() }
      try {
        mp.setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        mp.setDataSource(file.absolutePath)
        mp.setOnCompletionListener {
          releaseMediaPlayer()
          if (cont.isActive) cont.resume(Unit)
        }
        mp.setOnErrorListener { _, _, _ ->
          releaseMediaPlayer()
          if (cont.isActive) cont.resume(Unit)
          true
        }
        mp.prepare()
        mp.start()
      } catch (e: Exception) {
        Log.e(TAG, "MediaPlayer failed", e)
        releaseMediaPlayer()
        if (cont.isActive) cont.resume(Unit)
      }
    }
  }

  private fun stopAudioOutput() {
    ttsManager.stop()
    releaseMediaPlayer()
  }

  private fun releaseMediaPlayer() {
    val mp = mediaPlayer
    mediaPlayer = null
    try {
      mp?.stop()
    } catch (_: Exception) {
    }
    try {
      mp?.release()
    } catch (_: Exception) {
    }
  }
}
