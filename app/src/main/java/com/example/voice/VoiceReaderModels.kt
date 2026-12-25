package com.example.voice

import com.squareup.moshi.JsonReader
import okio.Buffer
import java.util.Locale
import kotlin.math.abs

enum class DialogueSourceMode(val displayName: String) {
  OFFLINE_OCR("Offline OCR"),
  AI_VISION("AI Vision")
}

enum class VoiceEngineMode(val displayName: String) {
  ANDROID_TTS("Android TTS"),
  CUSTOM_SERVER("Custom TTS"),
  AI_EXPRESSIVE("AI Expressive")
}

enum class DialogueEmotion(
  val displayLabel: String,
  val styleDirection: String,
  val pitchDelta: Float,
  val rateMultiplier: Float,
  val pauseBeforeMs: Long,
  val pauseAfterMs: Long
) {
  NEUTRAL("Neutral", "natural, conversational comic dialogue", 0.00f, 1.00f, 90L, 260L),
  ANGRY("Angry", "sharp, angry, tense delivery", -0.04f, 1.09f, 60L, 220L),
  SHOUTING("Shouting", "intense, shouting, dramatic urgency", 0.14f, 1.16f, 40L, 240L),
  WHISPER("Whisper", "soft, hushed whisper, secretive", -0.08f, 0.86f, 150L, 340L),
  SAD("Sad", "melancholic, gentle, downcast tone", -0.10f, 0.88f, 160L, 380L),
  EXCITED("Excited", "energetic, upbeat, enthusiastic", 0.12f, 1.12f, 50L, 220L),
  SARCASTIC("Sarcastic", "dry, wry, slightly ironic", -0.03f, 0.94f, 110L, 300L),
  FEARFUL("Fearful", "nervous, trembling, hesitant", 0.10f, 1.10f, 80L, 240L),
  CALM("Calm", "steady, composed, warm narration", -0.02f, 0.95f, 120L, 320L);

  companion object {
    fun fromString(raw: String?): DialogueEmotion {
      val key = raw?.trim()?.uppercase(Locale.US).orEmpty()
      return entries.firstOrNull { it.name == key } ?: NEUTRAL
    }
  }
}

enum class BubbleType(val displayLabel: String) {
  SPEECH("Speech"),
  THOUGHT("Thought"),
  NARRATION("Narration"),
  SHOUT("Shout");

  companion object {
    fun fromString(raw: String?): BubbleType {
      val key = raw?.trim()?.uppercase(Locale.US).orEmpty()
      return entries.firstOrNull { it.name == key } ?: SPEECH
    }
  }
}

enum class VoiceArchetype(val displayLabel: String) {
  HERO_MALE("Lead Male"),
  HEROINE_FEMALE("Lead Female"),
  DEEP_MALE("Deep Male"),
  MATURE_FEMALE("Mature Female"),
  YOUTHFUL("Youthful"),
  ELDER("Elder"),
  NARRATOR("Narrator"),
  INNER_THOUGHT("Inner Voice");

  companion object {
    fun fromString(raw: String?): VoiceArchetype {
      val key = raw?.trim()?.uppercase(Locale.US).orEmpty()
      return entries.firstOrNull { it.name == key } ?: HERO_MALE
    }
  }
}

data class DialogueLine(
  val id: String,
  val speaker: String,
  val voiceArchetype: VoiceArchetype,
  val emotion: DialogueEmotion,
  val bubbleType: BubbleType,
  val text: String,
  val styleHint: String = "",
  val boxY: Int = 500
)

data class PageScript(
  val chapterId: String,
  val pageNumber: Int,
  val pageKey: String,
  val lines: List<DialogueLine>,
  val isSamplePlaceholder: Boolean = false,
  val sourceMode: DialogueSourceMode = DialogueSourceMode.OFFLINE_OCR
)

data class AiVoicePreset(
  val name: String,
  val tone: String,
  val archetypeHint: VoiceArchetype
)

data class InstalledTtsEngine(
  val packageName: String,
  val label: String,
  val isSystemDefault: Boolean = false
)

data class InstalledTtsVoice(
  val name: String,
  val displayLabel: String,
  val localeTag: String,
  val quality: Int,
  val isNetworkRequired: Boolean
)

data class SpeakerVoiceOverride(
  val speakerKey: String,
  val speakerDisplayName: String,
  val aiVoiceName: String? = null,
  val androidVoiceName: String? = null,
  val customVoiceName: String? = null,
  val pitchOffset: Float = 0f,
  val rateMultiplier: Float = 1f
)

data class CastMemberUi(
  val speakerKey: String,
  val speakerName: String,
  val archetype: VoiceArchetype,
  val assignedAiVoice: String,
  val assignedAndroidVoice: String?,
  val assignedAndroidVoiceLabel: String,
  val assignedCustomVoice: String = "af_heart",
  val pitchOffset: Float,
  val rateMultiplier: Float,
  val hasCustomOverride: Boolean
)

data class CustomTtsConfig(
  val presetId: String = "kokoro",
  val endpointUrl: String = "",
  val model: String = "kokoro",
  val voicesCsv: String = "af_heart,am_adam,af_bella,am_michael,bf_emma,bm_george",
  val apiKey: String = ""
) {
  val voiceList: List<String>
    get() = voicesCsv
      .split(',', '\n', ';')
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinct()
      .ifEmpty { listOf("alloy") }

  val isConfigured: Boolean
    get() {
      val trimmed = endpointUrl.trim().lowercase(Locale.US)
      return (trimmed.startsWith("http://") || trimmed.startsWith("https://")) && trimmed.length > 10
    }
}

sealed interface CustomTtsTestState {
  data object Idle : CustomTtsTestState
  data object Testing : CustomTtsTestState
  data class Success(val message: String) : CustomTtsTestState
  data class Error(val message: String) : CustomTtsTestState
}

data class VoiceReaderSettings(
  val dialogueSource: DialogueSourceMode = DialogueSourceMode.OFFLINE_OCR,
  val engineMode: VoiceEngineMode = VoiceEngineMode.ANDROID_TTS,
  val preferFastAiVoice: Boolean = false,
  val androidEnginePackage: String? = null,
  val customTts: CustomTtsConfig = CustomTtsConfig(),
  val globalSpeed: Float = 1.0f,
  val emotionIntensity: Float = 0.85f,
  val autoTurnPage: Boolean = true,
  val autoNextChapter: Boolean = true,
  val scrollToBubble: Boolean = true,
  val voiceLocaleTag: String = VoiceReaderLogic.DEFAULT_VOICE_LOCALE_TAG,
  val lockVoiceLanguage: Boolean = true
)

data class ProsodyParams(
  val pitch: Float,
  val speechRate: Float,
  val pauseBeforeMs: Long,
  val pauseAfterMs: Long
)

sealed interface VoicePlaybackState {
  data object Idle : VoicePlaybackState
  data class LoadingScript(
    val pageNumber: Int,
    val sourceMode: DialogueSourceMode = DialogueSourceMode.OFFLINE_OCR
  ) : VoicePlaybackState

  data class Synthesizing(
    val pageNumber: Int,
    val line: DialogueLine,
    val lineIndex: Int,
    val totalLines: Int,
    val isSampleScript: Boolean,
    val isOfflineOcr: Boolean = false
  ) : VoicePlaybackState

  data class Playing(
    val pageNumber: Int,
    val line: DialogueLine,
    val lineIndex: Int,
    val totalLines: Int,
    val isSampleScript: Boolean,
    val isOfflineOcr: Boolean = false
  ) : VoicePlaybackState

  data class Paused(
    val pageNumber: Int,
    val line: DialogueLine,
    val lineIndex: Int,
    val totalLines: Int,
    val isSampleScript: Boolean,
    val isOfflineOcr: Boolean = false
  ) : VoicePlaybackState

  data class EmptyPage(
    val pageNumber: Int,
    val isSampleScript: Boolean,
    val isOfflineOcr: Boolean = false
  ) : VoicePlaybackState

  data class Error(
    val message: String,
    val pageNumber: Int,
    val canRetry: Boolean = true,
    val canSwitchToAndroidTts: Boolean = false,
    val canSwitchToOfflineOcr: Boolean = false
  ) : VoicePlaybackState
}

data class VoiceReaderUiState(
  val playback: VoicePlaybackState = VoicePlaybackState.Idle,
  val settings: VoiceReaderSettings = VoiceReaderSettings(),
  val isAiBackendAvailable: Boolean = false,
  val aiNoticeBanner: String? = null,
  val cast: List<CastMemberUi> = emptyList(),
  val installedEngines: List<InstalledTtsEngine> = emptyList(),
  val installedVoices: List<InstalledTtsVoice> = emptyList(),
  val activeEngineLabel: String = "System Default",
  val isTtsReady: Boolean = false,
  val ttsStatusMessage: String? = null,
  val customTtsTestState: CustomTtsTestState = CustomTtsTestState.Idle
) {
  val isActive: Boolean get() = playback !is VoicePlaybackState.Idle
  val isPlaying: Boolean get() = playback is VoicePlaybackState.Playing
  val offlineVoiceCount: Int get() = installedVoices.count { !it.isNetworkRequired }
  val onlineVoiceCount: Int get() = installedVoices.count { it.isNetworkRequired }
}

/**
 * Pure, JVM-testable logic for dialogue script parsing, prosody computation,
 * and deterministic multi-speaker voice casting.
 */
object VoiceReaderLogic {

  const val DEFAULT_VOICE_LOCALE_TAG = "en-US"

  val COMMON_VOICE_LOCALE_TAGS: List<String> = listOf(
    "en-US",
    "en-GB",
    "en-IN",
    "en-AU",
    "en-CA"
  )

  private val KOKORO_VOICE_REGEX = Regex("^[a-z][fm]_[a-z0-9_]+$")

  val PREBUILT_AI_VOICES: List<AiVoicePreset> = listOf(
    AiVoicePreset("Puck", "Upbeat", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Fenrir", "Excitable", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Orus", "Firm", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Achird", "Friendly", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Iapetus", "Clear", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Umbriel", "Easy-going", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Zubenelgenubi", "Casual", VoiceArchetype.HERO_MALE),
    AiVoicePreset("Algenib", "Gravelly", VoiceArchetype.DEEP_MALE),
    AiVoicePreset("Alnilam", "Firm", VoiceArchetype.DEEP_MALE),
    AiVoicePreset("Charon", "Informative", VoiceArchetype.DEEP_MALE),
    AiVoicePreset("Enceladus", "Breathy", VoiceArchetype.INNER_THOUGHT),
    AiVoicePreset("Algieba", "Smooth", VoiceArchetype.NARRATOR),
    AiVoicePreset("Rasalgethi", "Informative", VoiceArchetype.NARRATOR),
    AiVoicePreset("Sadaltager", "Knowledgeable", VoiceArchetype.ELDER),
    AiVoicePreset("Schedar", "Even", VoiceArchetype.NARRATOR),
    AiVoicePreset("Kore", "Firm", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Aoede", "Breezy", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Zephyr", "Bright", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Callirrhoe", "Easy-going", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Despina", "Smooth", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Erinome", "Clear", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Pulcherrima", "Forward", VoiceArchetype.HEROINE_FEMALE),
    AiVoicePreset("Sadachbia", "Lively", VoiceArchetype.YOUTHFUL),
    AiVoicePreset("Leda", "Youthful", VoiceArchetype.YOUTHFUL),
    AiVoicePreset("Autonoe", "Bright", VoiceArchetype.YOUTHFUL),
    AiVoicePreset("Laomedeia", "Upbeat", VoiceArchetype.YOUTHFUL),
    AiVoicePreset("Gacrux", "Mature", VoiceArchetype.MATURE_FEMALE),
    AiVoicePreset("Sulafat", "Warm", VoiceArchetype.MATURE_FEMALE),
    AiVoicePreset("Vindemiatrix", "Gentle", VoiceArchetype.MATURE_FEMALE),
    AiVoicePreset("Achernar", "Soft", VoiceArchetype.INNER_THOUGHT)
  )

  private val ARCHETYPE_BASE_PITCH = mapOf(
    VoiceArchetype.HERO_MALE to -0.02f,
    VoiceArchetype.HEROINE_FEMALE to 0.14f,
    VoiceArchetype.DEEP_MALE to -0.16f,
    VoiceArchetype.MATURE_FEMALE to 0.06f,
    VoiceArchetype.YOUTHFUL to 0.20f,
    VoiceArchetype.ELDER to -0.12f,
    VoiceArchetype.NARRATOR to -0.06f,
    VoiceArchetype.INNER_THOUGHT to -0.04f
  )

  fun normalizeSpeakerKey(speaker: String): String {
    val cleaned = speaker.trim().lowercase(Locale.US)
      .replace(Regex("[^a-z0-9]+"), "_")
      .trim('_')
    return cleaned.ifEmpty { "narrator" }
  }

  fun defaultPitchOffsetFor(speakerKey: String, archetype: VoiceArchetype): Float {
    val base = ARCHETYPE_BASE_PITCH[archetype] ?: 0f
    val jitterSteps = listOf(0.0f, -0.05f, 0.05f, -0.09f, 0.09f)
    val jitter = jitterSteps[abs(speakerKey.hashCode()) % jitterSteps.size]
    return (base + jitter).coerceIn(-0.25f, 0.25f)
  }

  fun computeProsody(
    emotion: DialogueEmotion,
    bubbleType: BubbleType,
    globalSpeed: Float,
    emotionIntensity: Float,
    speakerPitchOffset: Float = 0f,
    speakerRateMultiplier: Float = 1f
  ): ProsodyParams {
    val intensity = emotionIntensity.coerceIn(0f, 1.5f)
    val bubblePitchDelta = when (bubbleType) {
      BubbleType.THOUGHT -> -0.05f
      BubbleType.NARRATION -> -0.03f
      BubbleType.SHOUT -> 0.08f
      BubbleType.SPEECH -> 0f
    }
    val bubbleRateFactor = when (bubbleType) {
      BubbleType.THOUGHT -> 0.94f
      BubbleType.NARRATION -> 0.96f
      BubbleType.SHOUT -> 1.07f
      BubbleType.SPEECH -> 1.0f
    }

    val pitch = (1.0f + speakerPitchOffset + (emotion.pitchDelta + bubblePitchDelta) * intensity)
      .coerceIn(0.55f, 1.65f)
    val emotionRateDelta = (emotion.rateMultiplier - 1.0f) * intensity
    val speechRate = (globalSpeed * speakerRateMultiplier * bubbleRateFactor * (1.0f + emotionRateDelta))
      .coerceIn(0.55f, 1.90f)

    val speedScale = 1.0f / globalSpeed.coerceIn(0.6f, 1.6f)
    val pauseBefore = (emotion.pauseBeforeMs * speedScale).toLong().coerceIn(20L, 450L)
    val pauseAfter = (emotion.pauseAfterMs * speedScale).toLong().coerceIn(100L, 700L)

    return ProsodyParams(
      pitch = pitch,
      speechRate = speechRate,
      pauseBeforeMs = pauseBefore,
      pauseAfterMs = pauseAfter
    )
  }

  fun normalizeLocaleTag(tag: String?): String {
    val raw = tag?.trim()?.replace('_', '-').orEmpty()
    if (raw.isEmpty()) return DEFAULT_VOICE_LOCALE_TAG
    val parsed = Locale.forLanguageTag(raw)
    val canonical = parsed.toLanguageTag()
    if (canonical.isNotBlank() && !canonical.equals("und", ignoreCase = true)) {
      return canonical
    }
    return raw
  }

  fun baseLanguageOf(tag: String?): String {
    return normalizeLocaleTag(tag).substringBefore('-').lowercase(Locale.US)
  }

  fun formatLocaleDisplayLabel(localeTag: String): String {
    val canonical = normalizeLocaleTag(localeTag)
    val locale = Locale.forLanguageTag(canonical)
    val display = locale.getDisplayName(Locale.getDefault()).trim()
    return if (display.isNotEmpty() && !display.equals("und", ignoreCase = true)) {
      display.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    } else {
      canonical
    }
  }

  fun availableLocaleTags(
    availableVoices: List<InstalledTtsVoice>,
    selectedTag: String = DEFAULT_VOICE_LOCALE_TAG
  ): List<String> {
    val canonicalSelected = normalizeLocaleTag(selectedTag)
    val commonOrder = COMMON_VOICE_LOCALE_TAGS.withIndex().associate { it.value.lowercase(Locale.US) to it.index }
    val all = linkedSetOf<String>()
    COMMON_VOICE_LOCALE_TAGS.forEach { all.add(normalizeLocaleTag(it)) }
    all.add(canonicalSelected)
    availableVoices.forEach { voice ->
      if (voice.localeTag.isNotBlank()) {
        all.add(normalizeLocaleTag(voice.localeTag))
      }
    }
    return all.sortedWith(
      compareBy<String> { tag ->
        val lower = tag.lowercase(Locale.US)
        when {
          commonOrder.containsKey(lower) -> 0
          baseLanguageOf(tag) == "en" -> 1
          else -> 2
        }
      }
        .thenBy { commonOrder[it.lowercase(Locale.US)] ?: Int.MAX_VALUE }
        .thenBy { formatLocaleDisplayLabel(it).lowercase(Locale.US) }
    )
  }

  fun filterVoicesForLocale(
    availableVoices: List<InstalledTtsVoice>,
    targetLocaleTag: String? = DEFAULT_VOICE_LOCALE_TAG,
    lockLanguage: Boolean = true
  ): List<InstalledTtsVoice> {
    if (!lockLanguage || availableVoices.isEmpty()) return availableVoices
    val canonicalTarget = normalizeLocaleTag(targetLocaleTag)
    val exact = availableVoices.filter {
      normalizeLocaleTag(it.localeTag).equals(canonicalTarget, ignoreCase = true)
    }
    if (exact.isNotEmpty()) return exact

    val targetLang = baseLanguageOf(canonicalTarget)
    return availableVoices.filter { baseLanguageOf(it.localeTag) == targetLang }
  }

  fun hasExactLocaleVoice(
    availableVoices: List<InstalledTtsVoice>,
    targetLocaleTag: String?
  ): Boolean {
    val canonicalTarget = normalizeLocaleTag(targetLocaleTag)
    return availableVoices.any {
      normalizeLocaleTag(it.localeTag).equals(canonicalTarget, ignoreCase = true)
    }
  }

  fun filterCustomVoicesForLocale(
    voicePool: List<String>,
    targetLocaleTag: String? = DEFAULT_VOICE_LOCALE_TAG,
    lockLanguage: Boolean = true
  ): List<String> {
    val cleanPool = voicePool.map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("alloy") }
    if (!lockLanguage) return cleanPool
    val kokoroVoices = cleanPool.filter { KOKORO_VOICE_REGEX.matches(it.lowercase(Locale.US)) }
    if (kokoroVoices.size < 2) return cleanPool

    val canonicalTarget = normalizeLocaleTag(targetLocaleTag)
    val lang = baseLanguageOf(canonicalTarget)
    val region = canonicalTarget.substringAfter('-', "").uppercase(Locale.US)
    val preferredPrefix: Char? = when (lang) {
      "en" -> when (region) {
        "GB", "UK", "AU", "NZ", "IE" -> 'b'
        else -> 'a'
      }
      "ja" -> 'j'
      "zh" -> 'z'
      "es" -> 'e'
      "fr" -> 'f'
      "hi" -> 'h'
      "it" -> 'i'
      "pt" -> 'p'
      else -> null
    }
    if (preferredPrefix != null) {
      val exactAccent = kokoroVoices.filter { it.lowercase(Locale.US).startsWith(preferredPrefix) }
      if (exactAccent.isNotEmpty()) return exactAccent
    }
    if (lang == "en") {
      val anyEnglish = kokoroVoices.filter {
        val first = it.lowercase(Locale.US).firstOrNull()
        first == 'a' || first == 'b'
      }
      if (anyEnglish.isNotEmpty()) return anyEnglish
    }
    return cleanPool
  }

  fun buildStyleDirection(
    line: DialogueLine,
    targetLocaleTag: String? = null,
    lockLanguage: Boolean = false
  ): String {
    val custom = line.styleHint.trim()
    val bubbleCue = when (line.bubbleType) {
      BubbleType.THOUGHT -> "internal monologue, soft and intimate"
      BubbleType.NARRATION -> "expressive manga narrator, clear pacing"
      BubbleType.SHOUT -> "loud, dramatic shout"
      BubbleType.SPEECH -> ""
    }
    val languageCue = if (lockLanguage && !targetLocaleTag.isNullOrBlank()) {
      "speak strictly in ${formatLocaleDisplayLabel(targetLocaleTag)} accent"
    } else {
      ""
    }
    return listOf(languageCue, line.emotion.styleDirection, bubbleCue, custom)
      .filter { it.isNotBlank() }
      .distinct()
      .joinToString(", ")
  }

  fun assignAiVoice(
    speakerKey: String,
    archetype: VoiceArchetype,
    existingAssignments: Map<String, String>,
    overrideVoice: String? = null
  ): String {
    if (!overrideVoice.isNullOrBlank() && PREBUILT_AI_VOICES.any { it.name == overrideVoice }) {
      return overrideVoice
    }
    existingAssignments[speakerKey]?.let { return it }

    val used = existingAssignments.values.toSet()
    val preferred = PREBUILT_AI_VOICES.filter { it.archetypeHint == archetype }
    val unusedPreferred = preferred.filterNot { it.name in used }
    if (unusedPreferred.isNotEmpty()) {
      return unusedPreferred[abs(speakerKey.hashCode()) % unusedPreferred.size].name
    }
    val unusedAny = PREBUILT_AI_VOICES.filterNot { it.name in used }
    if (unusedAny.isNotEmpty()) {
      return unusedAny[abs(speakerKey.hashCode()) % unusedAny.size].name
    }
    return if (preferred.isNotEmpty()) {
      preferred[abs(speakerKey.hashCode()) % preferred.size].name
    } else {
      PREBUILT_AI_VOICES[abs(speakerKey.hashCode()) % PREBUILT_AI_VOICES.size].name
    }
  }

  fun assignAndroidVoice(
    speakerKey: String,
    availableVoices: List<InstalledTtsVoice>,
    existingAssignments: Map<String, String?>,
    overrideVoice: String? = null,
    targetLocaleTag: String? = DEFAULT_VOICE_LOCALE_TAG,
    lockLanguage: Boolean = true
  ): String? {
    if (availableVoices.isEmpty()) return null
    val eligibleVoices = filterVoicesForLocale(
      availableVoices = availableVoices,
      targetLocaleTag = targetLocaleTag,
      lockLanguage = lockLanguage
    )
    if (eligibleVoices.isEmpty()) return null

    if (!overrideVoice.isNullOrBlank() && eligibleVoices.any { it.name == overrideVoice }) {
      return overrideVoice
    }
    existingAssignments[speakerKey]?.let { cached ->
      if (eligibleVoices.any { it.name == cached }) return cached
    }

    val used = existingAssignments.values.filterNotNull().toSet()
    val localVoices = eligibleVoices.filterNot { it.isNetworkRequired }
    val pool = if (localVoices.isNotEmpty()) localVoices else eligibleVoices
    val unused = pool.filterNot { it.name in used }
    val candidates = if (unused.isNotEmpty()) unused else pool
    return candidates[abs(speakerKey.hashCode()) % candidates.size].name
  }

  fun assignCustomVoice(
    speakerKey: String,
    voicePool: List<String>,
    existingAssignments: Map<String, String>,
    overrideVoice: String? = null,
    targetLocaleTag: String? = DEFAULT_VOICE_LOCALE_TAG,
    lockLanguage: Boolean = true
  ): String {
    val cleanPool = filterCustomVoicesForLocale(
      voicePool = voicePool,
      targetLocaleTag = targetLocaleTag,
      lockLanguage = lockLanguage
    )
    if (!overrideVoice.isNullOrBlank() && overrideVoice in cleanPool) {
      return overrideVoice
    }
    existingAssignments[speakerKey]?.let { cached ->
      if (cached in cleanPool) return cached
    }
    val used = existingAssignments.values.toSet()
    val unused = cleanPool.filterNot { it in used }
    val candidates = if (unused.isNotEmpty()) unused else cleanPool
    return candidates[abs(speakerKey.hashCode()) % candidates.size]
  }

  /**
   * Parses structured dialogue script JSON using Moshi [JsonReader] directly
   * so it works identically on Android and in plain JVM unit tests.
   */
  fun parsePageScriptJson(
    json: String,
    chapterId: String,
    pageNumber: Int,
    pageKey: String,
    isSamplePlaceholder: Boolean = false
  ): PageScript {
    val trimmed = json.trim()
    if (trimmed.isEmpty()) {
      return PageScript(chapterId, pageNumber, pageKey, emptyList(), isSamplePlaceholder)
    }

    val lines = mutableListOf<DialogueLine>()
    val reader = JsonReader.of(Buffer().writeUtf8(trimmed))
    reader.isLenient = true

    when (reader.peek()) {
      JsonReader.Token.BEGIN_OBJECT -> {
        reader.beginObject()
        while (reader.hasNext()) {
          val field = reader.nextName()
          if (field == "lines" && reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
            readLinesArray(reader, chapterId, pageNumber, lines)
          } else {
            reader.skipValue()
          }
        }
        reader.endObject()
      }
      JsonReader.Token.BEGIN_ARRAY -> {
        readLinesArray(reader, chapterId, pageNumber, lines)
      }
      else -> reader.skipValue()
    }

    return PageScript(
      chapterId = chapterId,
      pageNumber = pageNumber,
      pageKey = pageKey,
      lines = lines,
      isSamplePlaceholder = isSamplePlaceholder
    )
  }

  private fun readLinesArray(
    reader: JsonReader,
    chapterId: String,
    pageNumber: Int,
    out: MutableList<DialogueLine>
  ) {
    reader.beginArray()
    var idx = 0
    while (reader.hasNext()) {
      if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
        reader.skipValue()
        continue
      }
      var speaker = "Narrator"
      var archetype = VoiceArchetype.NARRATOR
      var emotion = DialogueEmotion.NEUTRAL
      var bubbleType = BubbleType.SPEECH
      var text = ""
      var styleHint = ""
      var boxY = 500

      reader.beginObject()
      while (reader.hasNext()) {
        val name = reader.nextName()
        if (reader.peek() == JsonReader.Token.NULL) {
          reader.nextNull<Unit>()
          continue
        }
        when (name) {
          "speaker" -> speaker = reader.nextString().trim().ifEmpty { "Narrator" }
          "voiceArchetype" -> archetype = VoiceArchetype.fromString(reader.nextString())
          "emotion" -> emotion = DialogueEmotion.fromString(reader.nextString())
          "bubbleType" -> bubbleType = BubbleType.fromString(reader.nextString())
          "text" -> text = reader.nextString().trim()
          "styleHint" -> styleHint = reader.nextString().trim()
          "boxY" -> boxY = try {
            reader.nextDouble().toInt().coerceIn(0, 1000)
          } catch (_: Exception) {
            reader.skipValue()
            500
          }
          else -> reader.skipValue()
        }
      }
      reader.endObject()

      if (text.isNotBlank()) {
        out.add(
          DialogueLine(
            id = "${chapterId}_p${pageNumber}_$idx",
            speaker = speaker,
            voiceArchetype = archetype,
            emotion = emotion,
            bubbleType = bubbleType,
            text = text,
            styleHint = styleHint,
            boxY = boxY
          )
        )
        idx++
      }
    }
    reader.endArray()
  }
}
