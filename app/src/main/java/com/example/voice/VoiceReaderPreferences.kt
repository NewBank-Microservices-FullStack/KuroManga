package com.example.voice

import android.content.Context
import android.util.Log
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import okio.Buffer

private const val TAG = "VoiceReaderPrefs"
private const val PREFS_NAME = "kuromanga_voice_reader_prefs"
private const val KEY_DIALOGUE_SOURCE = "dialogue_source"
private const val KEY_ENGINE_MODE = "engine_mode"
private const val KEY_PREFER_FAST_AI = "prefer_fast_ai"
private const val KEY_ANDROID_ENGINE = "android_engine_pkg"
private const val KEY_CUSTOM_PRESET = "custom_tts_preset"
private const val KEY_CUSTOM_ENDPOINT = "custom_tts_endpoint"
private const val KEY_CUSTOM_MODEL = "custom_tts_model"
private const val KEY_CUSTOM_VOICES = "custom_tts_voices"
private const val KEY_CUSTOM_API_KEY = "custom_tts_api_key"
private const val KEY_GLOBAL_SPEED = "global_speed"
private const val KEY_EMOTION_INTENSITY = "emotion_intensity"
private const val KEY_AUTO_TURN_PAGE = "auto_turn_page"
private const val KEY_AUTO_NEXT_CHAPTER = "auto_next_chapter"
private const val KEY_SCROLL_TO_BUBBLE = "scroll_to_bubble"
private const val KEY_VOICE_LOCALE_TAG = "voice_locale_tag"
private const val KEY_LOCK_VOICE_LANGUAGE = "lock_voice_language"
private const val KEY_CAST_PREFIX = "cast_overrides_"

class VoiceReaderPreferences(context: Context) {

  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun loadSettings(isAiBackendAvailable: Boolean): VoiceReaderSettings {
    val savedSourceName = prefs.getString(KEY_DIALOGUE_SOURCE, null)
    val parsedSource = DialogueSourceMode.entries.firstOrNull { it.name == savedSourceName }
    val resolvedSource = when {
      parsedSource == null -> if (isAiBackendAvailable) DialogueSourceMode.AI_VISION else DialogueSourceMode.OFFLINE_OCR
      !isAiBackendAvailable && parsedSource == DialogueSourceMode.AI_VISION -> DialogueSourceMode.OFFLINE_OCR
      else -> parsedSource
    }

    val savedModeName = prefs.getString(KEY_ENGINE_MODE, null)
    val parsedMode = VoiceEngineMode.entries.firstOrNull { it.name == savedModeName }
    val resolvedMode = when {
      parsedMode == null -> if (isAiBackendAvailable) VoiceEngineMode.AI_EXPRESSIVE else VoiceEngineMode.ANDROID_TTS
      !isAiBackendAvailable && parsedMode == VoiceEngineMode.AI_EXPRESSIVE -> VoiceEngineMode.ANDROID_TTS
      else -> parsedMode
    }

    val defaultCustom = CustomTtsConfig()
    val customTts = CustomTtsConfig(
      presetId = prefs.getString(KEY_CUSTOM_PRESET, defaultCustom.presetId) ?: defaultCustom.presetId,
      endpointUrl = prefs.getString(KEY_CUSTOM_ENDPOINT, defaultCustom.endpointUrl) ?: defaultCustom.endpointUrl,
      model = prefs.getString(KEY_CUSTOM_MODEL, defaultCustom.model) ?: defaultCustom.model,
      voicesCsv = prefs.getString(KEY_CUSTOM_VOICES, defaultCustom.voicesCsv) ?: defaultCustom.voicesCsv,
      apiKey = prefs.getString(KEY_CUSTOM_API_KEY, defaultCustom.apiKey) ?: defaultCustom.apiKey
    )

    return VoiceReaderSettings(
      dialogueSource = resolvedSource,
      engineMode = resolvedMode,
      preferFastAiVoice = prefs.getBoolean(KEY_PREFER_FAST_AI, false),
      androidEnginePackage = prefs.getString(KEY_ANDROID_ENGINE, null)?.takeIf { it.isNotBlank() },
      customTts = customTts,
      globalSpeed = prefs.getFloat(KEY_GLOBAL_SPEED, 1.0f).coerceIn(0.6f, 1.6f),
      emotionIntensity = prefs.getFloat(KEY_EMOTION_INTENSITY, 0.85f).coerceIn(0f, 1.2f),
      autoTurnPage = prefs.getBoolean(KEY_AUTO_TURN_PAGE, true),
      autoNextChapter = prefs.getBoolean(KEY_AUTO_NEXT_CHAPTER, true),
      scrollToBubble = prefs.getBoolean(KEY_SCROLL_TO_BUBBLE, true),
      voiceLocaleTag = VoiceReaderLogic.normalizeLocaleTag(
        prefs.getString(KEY_VOICE_LOCALE_TAG, VoiceReaderLogic.DEFAULT_VOICE_LOCALE_TAG)
      ),
      lockVoiceLanguage = prefs.getBoolean(KEY_LOCK_VOICE_LANGUAGE, true)
    )
  }

  fun saveSettings(settings: VoiceReaderSettings) {
    prefs.edit()
      .putString(KEY_DIALOGUE_SOURCE, settings.dialogueSource.name)
      .putString(KEY_ENGINE_MODE, settings.engineMode.name)
      .putBoolean(KEY_PREFER_FAST_AI, settings.preferFastAiVoice)
      .putString(KEY_ANDROID_ENGINE, settings.androidEnginePackage.orEmpty())
      .putString(KEY_CUSTOM_PRESET, settings.customTts.presetId)
      .putString(KEY_CUSTOM_ENDPOINT, settings.customTts.endpointUrl.trim())
      .putString(KEY_CUSTOM_MODEL, settings.customTts.model.trim())
      .putString(KEY_CUSTOM_VOICES, settings.customTts.voicesCsv.trim())
      .putString(KEY_CUSTOM_API_KEY, settings.customTts.apiKey.trim())
      .putFloat(KEY_GLOBAL_SPEED, settings.globalSpeed)
      .putFloat(KEY_EMOTION_INTENSITY, settings.emotionIntensity)
      .putBoolean(KEY_AUTO_TURN_PAGE, settings.autoTurnPage)
      .putBoolean(KEY_AUTO_NEXT_CHAPTER, settings.autoNextChapter)
      .putBoolean(KEY_SCROLL_TO_BUBBLE, settings.scrollToBubble)
      .putString(KEY_VOICE_LOCALE_TAG, VoiceReaderLogic.normalizeLocaleTag(settings.voiceLocaleTag))
      .putBoolean(KEY_LOCK_VOICE_LANGUAGE, settings.lockVoiceLanguage)
      .apply()
  }

  fun loadCastOverrides(mangaId: String): Map<String, SpeakerVoiceOverride> {
    val raw = prefs.getString(castKey(mangaId), null) ?: return emptyMap()
    if (raw.isBlank()) return emptyMap()
    val result = linkedMapOf<String, SpeakerVoiceOverride>()
    return try {
      val reader = JsonReader.of(Buffer().writeUtf8(raw))
      reader.beginArray()
      while (reader.hasNext()) {
        var key = ""
        var display = ""
        var aiVoice: String? = null
        var androidVoice: String? = null
        var customVoice: String? = null
        var pitchOffset = 0f
        var rateMultiplier = 1f
        reader.beginObject()
        while (reader.hasNext()) {
          val field = reader.nextName()
          if (reader.peek() == JsonReader.Token.NULL) {
            reader.nextNull<Unit>()
            continue
          }
          when (field) {
            "k" -> key = reader.nextString()
            "d" -> display = reader.nextString()
            "ai" -> aiVoice = reader.nextString().takeIf { it.isNotBlank() }
            "an" -> androidVoice = reader.nextString().takeIf { it.isNotBlank() }
            "cu" -> customVoice = reader.nextString().takeIf { it.isNotBlank() }
            "p" -> pitchOffset = reader.nextDouble().toFloat().coerceIn(-0.25f, 0.25f)
            "r" -> rateMultiplier = reader.nextDouble().toFloat().coerceIn(0.8f, 1.25f)
            else -> reader.skipValue()
          }
        }
        reader.endObject()
        if (key.isNotBlank()) {
          result[key] = SpeakerVoiceOverride(
            speakerKey = key,
            speakerDisplayName = display.ifBlank { key },
            aiVoiceName = aiVoice,
            androidVoiceName = androidVoice,
            customVoiceName = customVoice,
            pitchOffset = pitchOffset,
            rateMultiplier = rateMultiplier
          )
        }
      }
      reader.endArray()
      result
    } catch (e: Exception) {
      Log.w(TAG, "Failed to read cast overrides for $mangaId", e)
      emptyMap()
    }
  }

  fun saveCastOverrides(mangaId: String, overrides: Map<String, SpeakerVoiceOverride>) {
    try {
      val buffer = Buffer()
      val writer = JsonWriter.of(buffer)
      writer.beginArray()
      for (item in overrides.values) {
        writer.beginObject()
        writer.name("k").value(item.speakerKey)
        writer.name("d").value(item.speakerDisplayName)
        writer.name("ai").value(item.aiVoiceName)
        writer.name("an").value(item.androidVoiceName)
        writer.name("cu").value(item.customVoiceName)
        writer.name("p").value(item.pitchOffset.toDouble())
        writer.name("r").value(item.rateMultiplier.toDouble())
        writer.endObject()
      }
      writer.endArray()
      prefs.edit().putString(castKey(mangaId), buffer.readUtf8()).apply()
    } catch (e: Exception) {
      Log.w(TAG, "Failed to save cast overrides for $mangaId", e)
    }
  }

  private fun castKey(mangaId: String): String {
    val sanitized = mangaId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
    return "$KEY_CAST_PREFIX$sanitized"
  }
}
