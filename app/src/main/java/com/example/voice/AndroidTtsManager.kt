package com.example.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

private const val TAG = "AndroidTtsManager"

data class TtsCatalogSnapshot(
  val isReady: Boolean,
  val activeEngineLabel: String,
  val engines: List<InstalledTtsEngine>,
  val voices: List<InstalledTtsVoice>,
  val statusMessage: String? = null
)

/**
 * Wraps Android's [TextToSpeech] to support selecting any installed TTS engine
 * (Google Speech Services, Samsung TTS, SherpaTTS for Piper/Kokoro, RHVoice, etc.),
 * listing installed voices, applying per-line prosody, and managing audio focus.
 */
class AndroidTtsManager(
  context: Context,
  private val onCatalogUpdated: (TtsCatalogSnapshot) -> Unit
) {

  private val appContext = context.applicationContext
  private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  @Volatile
  private var tts: TextToSpeech? = null

  @Volatile
  private var isReady: Boolean = false

  @Volatile
  private var selectedEnginePackage: String? = null

  @Volatile
  private var preferredLocaleTag: String = VoiceReaderLogic.DEFAULT_VOICE_LOCALE_TAG

  @Volatile
  private var lockVoiceLanguage: Boolean = true

  @Volatile
  private var activeVoicesByName: Map<String, Voice> = emptyMap()

  private val pendingUtteranceId = AtomicReference<String?>(null)
  private val pendingContinuation = AtomicReference<CancellableContinuation<Result<Unit>>?>(null)
  private var focusRequest: AudioFocusRequest? = null

  fun setPreferredLocale(localeTag: String, lockLanguage: Boolean) {
    val normalized = VoiceReaderLogic.normalizeLocaleTag(localeTag)
    val changed = preferredLocaleTag != normalized || lockVoiceLanguage != lockLanguage
    preferredLocaleTag = normalized
    lockVoiceLanguage = lockLanguage
    val instance = tts
    if (changed && instance != null && isReady) {
      applyPreferredLanguage(instance, normalized)
      publishSnapshot(instance)
    }
  }

  fun initialize(enginePackage: String? = selectedEnginePackage) {
    selectedEnginePackage = enginePackage?.takeIf { it.isNotBlank() }
    val previous = tts
    tts = null
    isReady = false
    cancelPending(Result.success(Unit))
    try {
      previous?.stop()
      previous?.shutdown()
    } catch (e: Exception) {
      Log.w(TAG, "Error shutting down previous TTS engine", e)
    }

    val listener = TextToSpeech.OnInitListener { status ->
      val instance = tts
      if (status != TextToSpeech.SUCCESS || instance == null) {
        isReady = false
        val pkgLabel = selectedEnginePackage ?: "System Default"
        onCatalogUpdated(
          TtsCatalogSnapshot(
            isReady = false,
            activeEngineLabel = pkgLabel,
            engines = emptyList(),
            voices = emptyList(),
            statusMessage = "Could not start Android TTS engine ($pkgLabel). Open TTS Settings or pick another engine."
          )
        )
        return@OnInitListener
      }

      try {
        instance.setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        applyPreferredLanguage(instance, preferredLocaleTag)
        instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
          override fun onStart(utteranceId: String?) = Unit

          override fun onDone(utteranceId: String?) {
            completeUtterance(utteranceId, Result.success(Unit))
          }

          @Deprecated("Deprecated in Java")
          override fun onError(utteranceId: String?) {
            completeUtterance(utteranceId, Result.failure(IllegalStateException("TTS engine failed to speak line.")))
          }

          override fun onError(utteranceId: String?, errorCode: Int) {
            completeUtterance(
              utteranceId,
              Result.failure(IllegalStateException("TTS engine error (code $errorCode)."))
            )
          }

          override fun onStop(utteranceId: String?, interrupted: Boolean) {
            completeUtterance(utteranceId, Result.success(Unit))
          }
        })
        isReady = true
        publishSnapshot(instance)
      } catch (e: Exception) {
        Log.e(TAG, "Failed configuring TTS instance", e)
        isReady = false
        onCatalogUpdated(
          TtsCatalogSnapshot(
            isReady = false,
            activeEngineLabel = selectedEnginePackage ?: "System Default",
            engines = emptyList(),
            voices = emptyList(),
            statusMessage = e.localizedMessage ?: "TTS initialization failed."
          )
        )
      }
    }

    try {
      tts = if (!selectedEnginePackage.isNullOrBlank()) {
        TextToSpeech(appContext, listener, selectedEnginePackage)
      } else {
        TextToSpeech(appContext, listener)
      }
    } catch (e: Exception) {
      Log.e(TAG, "Failed creating TextToSpeech instance", e)
      isReady = false
      onCatalogUpdated(
        TtsCatalogSnapshot(
          isReady = false,
          activeEngineLabel = selectedEnginePackage ?: "System Default",
          engines = emptyList(),
          voices = emptyList(),
          statusMessage = "Unable to launch TTS engine: ${e.localizedMessage ?: "unknown error"}."
        )
      )
    }
  }

  fun refreshCatalog() {
    val instance = tts
    if (instance != null && isReady) {
      publishSnapshot(instance)
    } else {
      initialize(selectedEnginePackage)
    }
  }

  suspend fun ensureReady(timeoutMs: Long = 3500L): Boolean {
    if (isReady && tts != null) return true
    if (tts == null) {
      withContext(Dispatchers.Main) { initialize(selectedEnginePackage) }
    }
    return withTimeoutOrNull(timeoutMs) {
      while (!isReady) {
        kotlinx.coroutines.delay(80L)
      }
      true
    } ?: false
  }

  suspend fun speak(
    text: String,
    voiceName: String?,
    prosody: ProsodyParams,
    localeTag: String = preferredLocaleTag,
    lockLanguage: Boolean = lockVoiceLanguage
  ): Result<Unit> {
    val instance = tts
    if (!isReady || instance == null) {
      return Result.failure(IllegalStateException("Android TTS is not ready yet."))
    }

    requestAudioFocus()
    val utteranceId = "km_${UUID.randomUUID()}"

    return suspendCancellableCoroutine { cont ->
      pendingUtteranceId.set(utteranceId)
      pendingContinuation.set(cont)

      cont.invokeOnCancellation {
        pendingUtteranceId.compareAndSet(utteranceId, null)
        pendingContinuation.compareAndSet(cont, null)
        try {
          instance.stop()
        } catch (_: Exception) {
        }
        abandonAudioFocus()
      }

      try {
        applyVoiceAndProsody(instance, voiceName, prosody, localeTag, lockLanguage)
        val params = Bundle().apply {
          putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        val queued = instance.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (queued != TextToSpeech.SUCCESS) {
          completeUtterance(
            utteranceId,
            Result.failure(IllegalStateException("TTS engine rejected speech request."))
          )
        }
      } catch (e: Exception) {
        completeUtterance(utteranceId, Result.failure(e))
      }
    }
  }

  fun preview(
    voiceName: String?,
    prosody: ProsodyParams,
    sampleText: String,
    localeTag: String = preferredLocaleTag,
    lockLanguage: Boolean = lockVoiceLanguage
  ) {
    val instance = tts
    if (!isReady || instance == null) {
      initialize(selectedEnginePackage)
      return
    }
    try {
      applyVoiceAndProsody(instance, voiceName, prosody, localeTag, lockLanguage)
      val id = "preview_${UUID.randomUUID()}"
      instance.speak(sampleText, TextToSpeech.QUEUE_FLUSH, null, id)
    } catch (e: Exception) {
      Log.w(TAG, "Preview failed", e)
    }
  }

  fun stop() {
    cancelPending(Result.success(Unit))
    try {
      tts?.stop()
    } catch (_: Exception) {
    }
    abandonAudioFocus()
  }

  fun shutdown() {
    stop()
    isReady = false
    val instance = tts
    tts = null
    try {
      instance?.shutdown()
    } catch (_: Exception) {
    }
  }

  private fun applyPreferredLanguage(instance: TextToSpeech, localeTag: String) {
    val canonical = VoiceReaderLogic.normalizeLocaleTag(localeTag)
    val targetLocale = Locale.forLanguageTag(canonical)
    val exactStatus = try {
      instance.isLanguageAvailable(targetLocale)
    } catch (_: Exception) {
      TextToSpeech.LANG_MISSING_DATA
    }
    if (exactStatus >= TextToSpeech.LANG_COUNTRY_AVAILABLE) {
      try {
        instance.language = targetLocale
        return
      } catch (_: Exception) {
      }
    }
    if (exactStatus >= TextToSpeech.LANG_AVAILABLE) {
      try {
        instance.language = targetLocale
        return
      } catch (_: Exception) {
      }
    }
    val baseLocale = Locale.forLanguageTag(VoiceReaderLogic.baseLanguageOf(canonical))
    val baseStatus = try {
      instance.isLanguageAvailable(baseLocale)
    } catch (_: Exception) {
      TextToSpeech.LANG_MISSING_DATA
    }
    try {
      instance.language = when {
        baseStatus >= TextToSpeech.LANG_AVAILABLE -> baseLocale
        else -> Locale.US
      }
    } catch (_: Exception) {
    }
  }

  private fun voiceMatchesTargetLocale(voice: Voice, localeTag: String): Boolean {
    val voiceTag = VoiceReaderLogic.normalizeLocaleTag(voice.locale?.toLanguageTag())
    val targetTag = VoiceReaderLogic.normalizeLocaleTag(localeTag)
    if (voiceTag.equals(targetTag, ignoreCase = true)) return true
    return VoiceReaderLogic.baseLanguageOf(voiceTag) == VoiceReaderLogic.baseLanguageOf(targetTag)
  }

  private fun applyVoiceAndProsody(
    instance: TextToSpeech,
    voiceName: String?,
    prosody: ProsodyParams,
    localeTag: String = preferredLocaleTag,
    lockLanguage: Boolean = lockVoiceLanguage
  ) {
    val candidate = if (!voiceName.isNullOrBlank()) activeVoicesByName[voiceName] else null
    val chosen = when {
      candidate == null -> null
      !lockLanguage -> candidate
      voiceMatchesTargetLocale(candidate, localeTag) -> candidate
      else -> null
    }
    if (chosen != null) {
      instance.voice = chosen
    } else {
      // Never leave a previous speaker's foreign-language voice active on the TTS instance.
      applyPreferredLanguage(instance, localeTag)
    }
    instance.setPitch(prosody.pitch)
    instance.setSpeechRate(prosody.speechRate)
  }

  private fun publishSnapshot(instance: TextToSpeech) {
    val defaultPkg = try {
      instance.defaultEngine
    } catch (_: Exception) {
      null
    }

    val engines = try {
      instance.engines.orEmpty().map { info ->
        InstalledTtsEngine(
          packageName = info.name,
          label = info.label.takeIf { !it.isNullOrBlank() } ?: info.name,
          isSystemDefault = info.name == defaultPkg
        )
      }.sortedWith(compareByDescending<InstalledTtsEngine> { it.isSystemDefault }.thenBy { it.label })
    } catch (e: Exception) {
      Log.w(TAG, "Failed listing TTS engines", e)
      emptyList()
    }

    val activePkg = selectedEnginePackage ?: defaultPkg
    val activeLabel = engines.firstOrNull { it.packageName == activePkg }?.label
      ?: activePkg
      ?: "System Default"

    val rawVoices = try {
      instance.voices.orEmpty().filter { it.locale != null }
    } catch (e: Exception) {
      Log.w(TAG, "Failed listing TTS voices", e)
      emptySet()
    }

    val map = LinkedHashMap<String, Voice>(rawVoices.size)
    rawVoices.forEach { map[it.name] = it }
    activeVoicesByName = map

    val targetTag = VoiceReaderLogic.normalizeLocaleTag(preferredLocaleTag)
    val targetLang = VoiceReaderLogic.baseLanguageOf(targetTag)
    val sortedVoices = rawVoices.sortedWith(
      compareByDescending<Voice> {
        VoiceReaderLogic.normalizeLocaleTag(it.locale.toLanguageTag()).equals(targetTag, ignoreCase = true)
      }
        .thenByDescending { it.locale.language.equals(targetLang, ignoreCase = true) }
        .thenByDescending { it.locale.language.equals("en", ignoreCase = true) }
        .thenBy { it.isNetworkConnectionRequired }
        .thenByDescending { it.quality }
        .thenBy { it.name }
    )

    val labelCounters = mutableMapOf<String, Int>()
    val uiVoices = sortedVoices.map { voice ->
      val tag = voice.locale.toLanguageTag()
      val count = (labelCounters[tag] ?: 0) + 1
      labelCounters[tag] = count
      val locality = if (voice.isNetworkConnectionRequired) "Online" else "Local"
      val qualityTag = when {
        voice.quality >= Voice.QUALITY_VERY_HIGH -> "HD"
        voice.quality >= Voice.QUALITY_HIGH -> "High"
        else -> ""
      }
      val meta = listOf(locality, qualityTag).filter { it.isNotEmpty() }.joinToString(", ")
      val shortName = voice.name
        .substringAfterLast('#')
        .substringAfterLast('-')
        .takeIf { it.length in 2..12 && it.any(Char::isLetter) }
      val title = if (shortName != null) "$tag • #$count ($shortName) • $meta" else "$tag • Voice $count • $meta"
      InstalledTtsVoice(
        name = voice.name,
        displayLabel = title,
        localeTag = tag,
        quality = voice.quality,
        isNetworkRequired = voice.isNetworkConnectionRequired
      )
    }

    val status = if (uiVoices.isEmpty()) {
      "Engine ready ($activeLabel). No downloadable voice list reported — using engine default voice."
    } else {
      null
    }

    onCatalogUpdated(
      TtsCatalogSnapshot(
        isReady = true,
        activeEngineLabel = activeLabel,
        engines = engines,
        voices = uiVoices,
        statusMessage = status
      )
    )
  }

  private fun completeUtterance(utteranceId: String?, result: Result<Unit>) {
    if (utteranceId == null || pendingUtteranceId.get() != utteranceId) return
    pendingUtteranceId.set(null)
    val cont = pendingContinuation.getAndSet(null)
    abandonAudioFocus()
    if (cont != null && cont.isActive) {
      cont.resume(result)
    }
  }

  private fun cancelPending(result: Result<Unit>) {
    pendingUtteranceId.set(null)
    val cont = pendingContinuation.getAndSet(null)
    if (cont != null && cont.isActive) {
      cont.resume(result)
    }
  }

  private fun requestAudioFocus() {
    val am = audioManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setOnAudioFocusChangeListener { }
          .build()
        focusRequest = req
        am.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        am.requestAudioFocus(
          null,
          AudioManager.STREAM_MUSIC,
          AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        )
      }
    } catch (_: Exception) {
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        focusRequest?.let { am.abandonAudioFocusRequest(it) }
        focusRequest = null
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(null)
      }
    } catch (_: Exception) {
    }
  }

  companion object {
    fun openSystemTtsSettings(context: Context): Boolean {
      val intents = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
      )
      for (intent in intents) {
        try {
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          context.startActivity(intent)
          return true
        } catch (_: ActivityNotFoundException) {
        } catch (_: Exception) {
        }
      }
      return false
    }

    fun openInstallTtsData(context: Context, enginePackage: String? = null): Boolean {
      return try {
        val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
          if (!enginePackage.isNullOrBlank()) {
            setPackage(enginePackage)
          }
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
      } catch (_: Exception) {
        openSystemTtsSettings(context)
      }
    }
  }
}
