package com.example.voice

import kotlinx.coroutines.delay

enum class ReadingDirectionHint {
  VERTICAL_WEBTOON,
  RTL_MANGA,
  LTR_COMIC
}

data class PageExtractionRequest(
  val mangaTitle: String,
  val chapterId: String,
  val chapterNumber: Float,
  val pageNumber: Int,
  val pageKey: String,
  val pageUrl: String?,
  val sourceName: String,
  val chapterSourceUrl: String? = null,
  val mangaSourceUrl: String? = null,
  val readingDirection: ReadingDirectionHint,
  val knownSpeakers: List<String>
)

data class SpeechSynthesisRequest(
  val line: DialogueLine,
  val voiceName: String,
  val styleDirection: String,
  val preferFastLite: Boolean
)

sealed interface SpeechSynthesisResult {
  data class AudioWav(val bytes: ByteArray, val mimeType: String = "audio/wav") : SpeechSynthesisResult
  data class Unavailable(val reason: String) : SpeechSynthesisResult
  data class Failure(val message: String, val isTransient: Boolean) : SpeechSynthesisResult
}

/**
 * Single gateway for all AI-powered dialogue vision extraction and expressive speech synthesis.
 *
 * When Firebase AI Logic is enabled, replace [PlaceholderVoiceAiService] with a Firebase-backed
 * implementation (Gemini 4 Hydrogen / Gemini 3.5 Flash-Lite for vision extraction and
 * Gemini 3.8 Flash TTS / Gemini 3.8 Flash-Lite TTS for expressive speech) without changing
 * the controller or UI.
 */
interface VoiceAiService {
  val isFirebaseConnected: Boolean
  val unavailableNotice: String

  suspend fun extractPageScript(request: PageExtractionRequest): PageScript
  suspend fun synthesizeSpeech(request: SpeechSynthesisRequest): SpeechSynthesisResult
}

/**
 * Placeholder implementation used when Firebase setup was declined.
 * Returns clearly labeled sample multi-speaker dialogue so Android TTS engines,
 * custom voices, emotion prosody, captions, and auto page turns can still be tested end-to-end.
 */
class PlaceholderVoiceAiService : VoiceAiService {

  override val isFirebaseConnected: Boolean = false

  override val unavailableNotice: String =
    "AI vision (named characters) & Gemini voices require Firebase. Switch to Offline OCR or Android TTS to read real pages without Firebase."

  override suspend fun extractPageScript(request: PageExtractionRequest): PageScript {
    delay(220L)
    val chLabel = if (request.chapterNumber % 1f == 0f) {
      request.chapterNumber.toInt().toString()
    } else {
      request.chapterNumber.toString()
    }
    val sceneVariant = (request.pageNumber - 1).coerceAtLeast(0) % 3

    val rawLines = when (sceneVariant) {
      0 -> listOf(
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_0",
          speaker = "Narrator",
          voiceArchetype = VoiceArchetype.NARRATOR,
          emotion = DialogueEmotion.CALM,
          bubbleType = BubbleType.NARRATION,
          text = "Sample script for ${request.mangaTitle}, chapter $chLabel, page ${request.pageNumber}. Connect Firebase to scan real speech bubbles.",
          boxY = 140
        ),
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_1",
          speaker = "Protagonist",
          voiceArchetype = VoiceArchetype.HERO_MALE,
          emotion = DialogueEmotion.EXCITED,
          bubbleType = BubbleType.SPEECH,
          text = "Sample line: Every character gets their own voice and emotion! Open Voice Settings to pick your installed TTS engine.",
          boxY = 460
        ),
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_2",
          speaker = "Companion",
          voiceArchetype = VoiceArchetype.HEROINE_FEMALE,
          emotion = DialogueEmotion.WHISPER,
          bubbleType = BubbleType.THOUGHT,
          text = "Sample whisper: Even thoughts and quiet whispers adjust pitch and pacing automatically.",
          boxY = 760
        )
      )
      1 -> listOf(
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_0",
          speaker = "Rival",
          voiceArchetype = VoiceArchetype.DEEP_MALE,
          emotion = DialogueEmotion.SARCASTIC,
          bubbleType = BubbleType.SPEECH,
          text = "Sample line on page ${request.pageNumber}: Still testing the cast? Try switching voices in the Voice Settings sheet.",
          boxY = 220
        ),
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_1",
          speaker = "Protagonist",
          voiceArchetype = VoiceArchetype.HERO_MALE,
          emotion = DialogueEmotion.SHOUTING,
          bubbleType = BubbleType.SHOUT,
          text = "Sample shout: Auto page turn will carry us right into the next panel!",
          boxY = 560
        ),
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_2",
          speaker = "Elder",
          voiceArchetype = VoiceArchetype.ELDER,
          emotion = DialogueEmotion.CALM,
          bubbleType = BubbleType.SPEECH,
          text = "Sample line: Remember, real bubble scanning requires enabling Firebase AI Logic.",
          boxY = 820
        )
      )
      else -> listOf(
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_0",
          speaker = "Companion",
          voiceArchetype = VoiceArchetype.HEROINE_FEMALE,
          emotion = DialogueEmotion.SAD,
          bubbleType = BubbleType.SPEECH,
          text = "Sample line on page ${request.pageNumber}: This is a placeholder script because Firebase is currently off.",
          boxY = 280
        ),
        DialogueLine(
          id = "${request.chapterId}_p${request.pageNumber}_1",
          speaker = "Rival",
          voiceArchetype = VoiceArchetype.DEEP_MALE,
          emotion = DialogueEmotion.ANGRY,
          bubbleType = BubbleType.SPEECH,
          text = "Sample line: Android TTS is active right now, including engines like Google, Samsung, or SherpaTTS!",
          boxY = 660
        )
      )
    }

    return PageScript(
      chapterId = request.chapterId,
      pageNumber = request.pageNumber,
      pageKey = request.pageKey,
      lines = rawLines,
      isSamplePlaceholder = true,
      sourceMode = DialogueSourceMode.AI_VISION
    )
  }

  override suspend fun synthesizeSpeech(request: SpeechSynthesisRequest): SpeechSynthesisResult {
    return SpeechSynthesisResult.Unavailable(
      "Expressive AI voices require Firebase AI Logic. Switch to Android TTS to listen with your installed device voices."
    )
  }
}
