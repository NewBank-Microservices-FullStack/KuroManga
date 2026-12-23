package com.example.voice

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Raw text region extracted by on-device OCR, using pixel coordinates in the full page image.
 */
data class OcrTextBlock(
  val text: String,
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  val imageWidth: Int,
  val imageHeight: Int
) {
  val width: Int get() = (right - left).coerceAtLeast(1)
  val height: Int get() = (bottom - top).coerceAtLeast(1)
  val centerX: Float get() = (left + right) / 2f
  val centerY: Float get() = (top + bottom) / 2f
}

/**
 * Pure, JVM-testable converter that cleans raw OCR blocks from a manga/manhwa/webtoon page,
 * deduplicates overlapping webtoon tile results, groups nearby lines into speech bubbles,
 * orders bubbles by reading direction, normalizes ALL-CAPS comic lettering, infers emotion
 * and bubble type, and alternates multi-speaker turns so each character gets a distinct voice.
 */
object MangaOcrScriptBuilder {

  private val WATERMARK_PATTERNS = listOf(
    "http://",
    "https://",
    "www.",
    ".com",
    ".net",
    ".org",
    ".gg/",
    "discord.gg",
    "asuracomic",
    "asurascans",
    "asura scans",
    "mangadex",
    "mangamelon",
    "anime-planet",
    "mangapill",
    "weebcentral",
    "flamecomics",
    "read on ",
    "read at ",
    "translated by",
    "typeset by",
    "proofread by",
    "support us on patreon"
  )

  private val PRESERVED_ACRONYMS = setOf(
    "I", "OK", "TV", "PC", "AI", "HP", "MP", "XP", "SP", "AP", "DP", "LV", "LVL",
    "NPC", "RPG", "MVP", "BOSS", "CEO", "VIP", "DNA", "IQ", "KO", "SOS", "USA", "UK",
    "HQ", "ID", "SS", "SSS", "EX", "GM", "FPS", "DM", "PM", "AM", "MR", "MRS", "MS", "DR"
  )

  private val ANGRY_KEYWORDS = listOf(
    "shut up", "damn", "bastard", "idiot", "fool", "stop!", "enough!", "die!",
    "hate", "kill", "get out", "how dare", "liar", "traitor", "leave me alone", "don't touch"
  )

  private val EXCITED_KEYWORDS = listOf(
    "haha", "hehe", "yes!", "yeah!", "whoa", "wow", "awesome", "amazing", "finally",
    "nice!", "we did it", "great!", "level up", "congratulations", "hooray"
  )

  private val SAD_KEYWORDS = listOf(
    "sorry", "forgive", "goodbye", "farewell", "miss you", "crying", "tears", "hurt", "alone", "died"
  )

  private val FEAR_KEYWORDS = listOf(
    "no way", "impossible", "please don't", "help me", "run!", "run away", "what is that", "monster", "stay back"
  )

  private val NARRATION_STARTERS = listOf(
    "meanwhile", "later that", "the next day", "a few ", "long ago", "once upon",
    "years later", "months later", "days later", "at that moment", "in the end",
    "suddenly,", "chapter ", "back then"
  )

  private val PAGE_NUMBER_REGEX = Regex("""^\d{1,3}(\s*/\s*\d{1,3})?$""")
  private val PURE_PUNCT_REGEX = Regex("""^[\p{P}\p{S}\s]+$""")
  private val REPEATED_SINGLE_CHAR_REGEX = Regex("""^([a-zA-Z])\1{3,}[!?.]*$""")
  private val SENTENCE_START_REGEX = Regex("""(^|[.!?…]\s+|[\[\("]\s*)([a-z])""")

  fun buildScript(
    blocks: List<OcrTextBlock>,
    chapterId: String,
    pageNumber: Int,
    pageKey: String,
    direction: ReadingDirectionHint
  ): PageScript {
    if (blocks.isEmpty()) {
      return PageScript(
        chapterId = chapterId,
        pageNumber = pageNumber,
        pageKey = pageKey,
        lines = emptyList(),
        isSamplePlaceholder = false,
        sourceMode = DialogueSourceMode.OFFLINE_OCR
      )
    }

    val cleaned = blocks
      .map { it.copy(text = normalizeWhitespace(it.text)) }
      .filterNot { isNoiseBlock(it) }

    val deduped = deduplicateOverlaps(cleaned)
    val merged = mergeNearbyBubbleBlocks(deduped)
    val ordered = sortInReadingOrder(merged, direction)

    var lastColumn = -1
    var activeSpeakerSlot = 0
    val lines = ordered.mapIndexedNotNull { index, bubble ->
      val raw = bubble.text.trim()
      if (raw.isEmpty()) return@mapIndexedNotNull null

      val spokenText = normalizeLettering(raw)
      if (spokenText.length < 2 && !spokenText.any(Char::isLetterOrDigit)) return@mapIndexedNotNull null

      val aspectRatio = bubble.width.toFloat() / bubble.height.toFloat().coerceAtLeast(1f)
      val isSystemWindow = (raw.startsWith("[") && raw.endsWith("]")) ||
        (raw.startsWith("<") && raw.endsWith(">")) ||
        raw.startsWith("SYSTEM", ignoreCase = true) ||
        raw.startsWith("QUEST", ignoreCase = true) ||
        raw.startsWith("LEVEL UP", ignoreCase = true)
      val isThought = (raw.startsWith("(") && raw.endsWith(")")) ||
        (raw.startsWith("'") && raw.endsWith("'") && raw.length > 4)
      val lower = raw.lowercase(Locale.US)
      val isNarration = !isSystemWindow && !isThought && (
        aspectRatio >= 3.1f ||
          NARRATION_STARTERS.any { lower.startsWith(it) }
        )

      val emotion = inferEmotion(raw, lower, isThought, isNarration || isSystemWindow)
      val bubbleType = when {
        isSystemWindow || isNarration -> BubbleType.NARRATION
        isThought -> BubbleType.THOUGHT
        emotion == DialogueEmotion.SHOUTING -> BubbleType.SHOUT
        else -> BubbleType.SPEECH
      }

      val relX = (bubble.centerX / bubble.imageWidth.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
      val column = when {
        relX < 0.36f -> 0
        relX > 0.64f -> 2
        else -> 1
      }

      val (speaker, archetype) = when {
        isSystemWindow -> "System" to VoiceArchetype.NARRATOR
        isNarration -> "Narrator" to VoiceArchetype.NARRATOR
        else -> {
          if (lastColumn != -1 && column != lastColumn) {
            activeSpeakerSlot = (activeSpeakerSlot + 1) % 3
          } else if (lastColumn == -1) {
            activeSpeakerSlot = when (column) {
              2 -> 1
              else -> 0
            }
          }
          lastColumn = column
          when (activeSpeakerSlot) {
            0 -> "Speaker 1" to VoiceArchetype.HERO_MALE
            1 -> "Speaker 2" to VoiceArchetype.HEROINE_FEMALE
            else -> "Speaker 3" to VoiceArchetype.DEEP_MALE
          }
        }
      }

      val cleanSpoken = if (isSystemWindow) {
        spokenText.trim('[', ']', '<', '>', ' ')
      } else if (isThought) {
        spokenText.trim('(', ')', ' ')
      } else {
        spokenText
      }.ifBlank { spokenText }

      val boxY = ((bubble.centerY / bubble.imageHeight.toFloat().coerceAtLeast(1f)) * 1000f)
        .toInt()
        .coerceIn(0, 1000)

      DialogueLine(
        id = "${chapterId}_ocr_p${pageNumber}_$index",
        speaker = speaker,
        voiceArchetype = archetype,
        emotion = emotion,
        bubbleType = bubbleType,
        text = cleanSpoken,
        boxY = boxY
      )
    }

    return PageScript(
      chapterId = chapterId,
      pageNumber = pageNumber,
      pageKey = pageKey,
      lines = lines,
      isSamplePlaceholder = false,
      sourceMode = DialogueSourceMode.OFFLINE_OCR
    )
  }

  private fun normalizeWhitespace(raw: String): String {
    // Rejoin hyphenated line breaks typical in narrow manga speech bubbles
    val dehyphenated = raw
      .replace("\r\n", "\n")
      .replace(Regex("""([A-Za-z])-\s*\n\s*([A-Za-z])"""), "$1$2")
      .replace("\n", " ")
    return dehyphenated.replace(Regex("""\s+"""), " ").trim()
  }

  private fun isNoiseBlock(block: OcrTextBlock): Boolean {
    val text = block.text
    if (text.isBlank()) return true
    if (PURE_PUNCT_REGEX.matches(text)) return true
    if (PAGE_NUMBER_REGEX.matches(text)) return true

    val lower = text.lowercase(Locale.US)
    if (WATERMARK_PATTERNS.any { lower.contains(it) }) return true

    val alphaCount = text.count { it.isLetter() }
    val digitCount = text.count { it.isDigit() }
    if (alphaCount == 0 && digitCount <= 2) return true

    // Single stray OCR artifact (keep meaningful 1-letter words only if not alone)
    if (text.length == 1 && lower != "i" && lower != "?") return true

    // Tiny text at very top/bottom edge (often scanlation footer/page number)
    val relTop = block.top.toFloat() / block.imageHeight.toFloat().coerceAtLeast(1f)
    val relHeight = block.height.toFloat() / block.imageHeight.toFloat().coerceAtLeast(1f)
    if ((relTop > 0.965f || relTop < 0.015f) && relHeight < 0.012f && text.length <= 16) {
      return true
    }

    // Pure repeated-letter SFX like "AAAAAA" (keep short expressive interjections like "AH!")
    val compact = text.replace(" ", "")
    if (compact.length >= 6 && REPEATED_SINGLE_CHAR_REGEX.matches(compact)) return true

    return false
  }

  private fun deduplicateOverlaps(blocks: List<OcrTextBlock>): List<OcrTextBlock> {
    if (blocks.size <= 1) return blocks
    val kept = mutableListOf<OcrTextBlock>()
    for (candidate in blocks) {
      val candKey = candidate.text.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
      val duplicateIdx = kept.indexOfFirst { existing ->
        val overlap = overlapRatio(existing, candidate)
        if (overlap < 0.45f) return@indexOfFirst false
        val existKey = existing.text.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        candKey == existKey ||
          (candKey.length >= 4 && existKey.contains(candKey)) ||
          (existKey.length >= 4 && candKey.contains(existKey))
      }
      if (duplicateIdx >= 0) {
        if (candidate.text.length > kept[duplicateIdx].text.length) {
          kept[duplicateIdx] = candidate
        }
      } else {
        kept.add(candidate)
      }
    }
    return kept
  }

  private fun mergeNearbyBubbleBlocks(blocks: List<OcrTextBlock>): List<OcrTextBlock> {
    if (blocks.size <= 1) return blocks
    val sorted = blocks.sortedWith(compareBy<OcrTextBlock> { it.top }.thenBy { it.left })
    val merged = mutableListOf<OcrTextBlock>()

    for (block in sorted) {
      val targetIdx = merged.indexOfFirst { existing -> shouldMerge(existing, block) }
      if (targetIdx >= 0) {
        val existing = merged[targetIdx]
        val combinedText = if (existing.text.endsWith("-")) {
          existing.text.dropLast(1) + block.text
        } else {
          "${existing.text} ${block.text}"
        }
        merged[targetIdx] = OcrTextBlock(
          text = combinedText,
          left = min(existing.left, block.left),
          top = min(existing.top, block.top),
          right = max(existing.right, block.right),
          bottom = max(existing.bottom, block.bottom),
          imageWidth = max(existing.imageWidth, block.imageWidth),
          imageHeight = max(existing.imageHeight, block.imageHeight)
        )
      } else {
        merged.add(block)
      }
    }
    return merged
  }

  private fun shouldMerge(a: OcrTextBlock, b: OcrTextBlock): Boolean {
    val lineHeight = min(a.height, b.height).toFloat().coerceAtLeast(14f)
    val verticalGap = b.top - a.bottom
    if (verticalGap > lineHeight * 1.15f || verticalGap < -lineHeight * 0.4f) return false

    val horizOverlap = min(a.right, b.right) - max(a.left, b.left)
    val minWidth = min(a.width, b.width).toFloat().coerceAtLeast(1f)
    val centerDelta = abs(a.centerX - b.centerX)
    val maxWidth = max(a.width, b.width).toFloat().coerceAtLeast(1f)

    // Must overlap horizontally or share roughly the same bubble center column
    if (horizOverlap < -lineHeight * 0.35f) return false
    if (horizOverlap / minWidth < 0.35f && centerDelta > maxWidth * 0.42f) return false

    // Do not merge across huge width mismatches (e.g., wide narration banner + small bubble)
    if (maxWidth > minWidth * 3.2f) return false

    // Do not merge across excessive vertical span (two stacked separate bubbles)
    val maxAllowedHeight = (a.imageWidth * 0.72f).coerceAtLeast(360f)
    if (max(a.bottom, b.bottom) - min(a.top, b.top) > maxAllowedHeight) return false

    return true
  }

  private fun overlapRatio(a: OcrTextBlock, b: OcrTextBlock): Float {
    val interLeft = max(a.left, b.left)
    val interTop = max(a.top, b.top)
    val interRight = min(a.right, b.right)
    val interBottom = min(a.bottom, b.bottom)
    val interW = (interRight - interLeft).coerceAtLeast(0)
    val interH = (interBottom - interTop).coerceAtLeast(0)
    val interArea = interW.toLong() * interH.toLong()
    if (interArea == 0L) return 0f
    val minArea = min(a.width.toLong() * a.height.toLong(), b.width.toLong() * b.height.toLong()).coerceAtLeast(1L)
    return interArea.toFloat() / minArea.toFloat()
  }

  private fun sortInReadingOrder(
    blocks: List<OcrTextBlock>,
    direction: ReadingDirectionHint
  ): List<OcrTextBlock> {
    if (blocks.size <= 1) return blocks
    if (direction == ReadingDirectionHint.VERTICAL_WEBTOON) {
      return blocks.sortedWith(compareBy<OcrTextBlock> { it.top }.thenBy { it.left })
    }

    // Group into vertical panel bands so bubbles sitting side-by-side sort RTL (manga) or LTR (comic)
    val byTop = blocks.sortedBy { it.top }
    val bands = mutableListOf<MutableList<OcrTextBlock>>()
    val bandTolerance = (byTop.first().imageHeight * 0.085f).coerceIn(48f, 180f)

    for (block in byTop) {
      val existingBand = bands.firstOrNull { band ->
        val bandTop = band.minOf { it.top }
        val bandBottom = band.maxOf { it.bottom }
        block.top <= bandBottom - bandTolerance * 0.3f && abs(block.top - bandTop) <= bandTolerance * 2.2f
      }
      if (existingBand != null) {
        existingBand.add(block)
      } else {
        bands.add(mutableListOf(block))
      }
    }

    val rtl = direction == ReadingDirectionHint.RTL_MANGA
    return bands.flatMap { band ->
      if (rtl) {
        band.sortedWith(compareByDescending<OcrTextBlock> { it.right }.thenBy { it.top })
      } else {
        band.sortedWith(compareBy<OcrTextBlock> { it.left }.thenBy { it.top })
      }
    }
  }

  /**
   * Converts ALL-CAPS comic lettering into natural sentence case so TTS engines pronounce
   * words fluently instead of spelling them out letter-by-letter.
   */
  fun normalizeLettering(raw: String): String {
    val letters = raw.filter { it.isLetter() }
    if (letters.isEmpty()) return raw.trim()
    val upperRatio = letters.count { it.isUpperCase() }.toFloat() / letters.length.toFloat()
    if (upperRatio < 0.78f || letters.length <= 2) return raw.trim()

    val lowered = raw.lowercase(Locale.US)
    val sentenceCased = SENTENCE_START_REGEX.replace(lowered) { match ->
      match.groupValues[1] + match.groupValues[2].uppercase(Locale.US)
    }

    // Restore standalone "I", contractions ("I'm", "I'll"), and common acronyms
    return Regex("""\b([A-Za-z]+)(['’][A-Za-z]+)?\b""").replace(sentenceCased) { match ->
      val word = match.groupValues[1]
      val suffix = match.groupValues[2]
      val upper = word.uppercase(Locale.US)
      when {
        upper == "I" -> "I$suffix"
        upper in PRESERVED_ACRONYMS && suffix.isEmpty() -> upper
        else -> match.value
      }
    }.trim()
  }

  private fun inferEmotion(
    raw: String,
    lower: String,
    isThought: Boolean,
    isNarration: Boolean
  ): DialogueEmotion {
    if (isNarration) return DialogueEmotion.CALM

    val exclamations = raw.count { it == '!' }
    val hasQuestion = raw.contains('?')
    val hasEllipsis = raw.contains("...") || raw.contains('…')
    val letters = raw.filter { it.isLetter() }
    val isAllCaps = letters.length >= 3 && letters.all { it.isUpperCase() }

    if (ANGRY_KEYWORDS.any { lower.contains(it) }) {
      return if (exclamations >= 2 || (isAllCaps && exclamations >= 1)) DialogueEmotion.SHOUTING else DialogueEmotion.ANGRY
    }
    if (FEAR_KEYWORDS.any { lower.contains(it) }) return DialogueEmotion.FEARFUL
    if (SAD_KEYWORDS.any { lower.contains(it) }) return DialogueEmotion.SAD
    if (EXCITED_KEYWORDS.any { lower.contains(it) }) return DialogueEmotion.EXCITED

    if (exclamations >= 2 || (hasQuestion && exclamations >= 1) || (isAllCaps && exclamations >= 1 && !isThought)) {
      return DialogueEmotion.SHOUTING
    }
    if (isThought) {
      return if (hasEllipsis) DialogueEmotion.WHISPER else DialogueEmotion.CALM
    }
    if (hasEllipsis && raw.length <= 28 && exclamations == 0) {
      return DialogueEmotion.WHISPER
    }
    if (exclamations == 1) {
      return DialogueEmotion.EXCITED
    }
    if (hasEllipsis) {
      return DialogueEmotion.CALM
    }
    return DialogueEmotion.NEUTRAL
  }
}
