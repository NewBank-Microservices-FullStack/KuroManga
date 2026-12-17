package com.example.data.model

/**
 * Monotonic programmatic seek command emitted by the page slider, Prev/Next Page buttons,
 * or the Voice Reader auto-turn/scroll-to-bubble actions.
 */
data class ReaderSeekRequest(
  val page: Int,
  val token: Long,
  val scrollFractionY: Float? = null
)

/**
 * Pure helper functions for reader resume position resolution, slider clamping,
 * and Webtoon LazyColumn <-> 1-based page index mapping.
 * Kept free of Android framework dependencies for plain JVM unit testing.
 */
object ReaderProgressHelper {

  /**
   * Resolves which 1-based page the reader should restore when opening a chapter.
   *
   * - An explicit positive [requestedPage] (for example, tapping a history entry) always wins.
   * - Opening the manga's most recently read chapter resumes its saved page literally.
   * - Opening a different partially read chapter resumes its [targetChapterReadProgress].
   * - Opening a different already-completed chapter starts at page 1 for a clean re-read.
   */
  fun resolveResumePage(
    requestedPage: Int?,
    targetChapterId: String,
    targetChapterReadProgress: Int,
    targetChapterIsRead: Boolean,
    targetChapterPageCount: Int,
    mangaLastReadChapterId: String?,
    mangaLastReadPage: Int
  ): Int {
    if (requestedPage != null && requestedPage >= 1) {
      return requestedPage
    }

    val isLastReadChapter = !mangaLastReadChapterId.isNullOrBlank() &&
      mangaLastReadChapterId == targetChapterId

    if (isLastReadChapter) {
      return if (mangaLastReadPage > 1) {
        mangaLastReadPage
      } else {
        targetChapterReadProgress.coerceAtLeast(1)
      }
    }

    if (targetChapterReadProgress > 1) {
      val isFinishedMultiPage = targetChapterIsRead &&
        targetChapterPageCount > 1 &&
        targetChapterReadProgress >= targetChapterPageCount
      return if (isFinishedMultiPage) 1 else targetChapterReadProgress
    }

    return 1
  }

  /**
   * Clamps a 1-based page number safely into `1..max(totalPages, 1)`.
   */
  fun clampPage(page: Int, totalPages: Int): Int {
    return page.coerceIn(1, totalPages.coerceAtLeast(1))
  }

  /**
   * Maps a Webtoon LazyColumn `firstVisibleItemIndex` to a 1-based page number.
   * Index 0 is the chapter title header banner; page `p` lives at index `p`.
   */
  fun webtoonIndexToPage(firstVisibleItemIndex: Int, totalPages: Int): Int {
    val safeTotal = totalPages.coerceAtLeast(1)
    if (firstVisibleItemIndex <= 1) return 1
    return firstVisibleItemIndex.coerceAtMost(safeTotal)
  }

  /**
   * Maps a 1-based page number to the Webtoon LazyColumn target item index.
   * When jumping to page 1 without a vertical bubble anchor, returns 0 so the header is visible.
   */
  fun pageToWebtoonIndex(page: Int, totalPages: Int, hasBubbleAnchor: Boolean = false): Int {
    val clamped = clampPage(page, totalPages)
    return if (clamped == 1 && !hasBubbleAnchor) 0 else clamped
  }

  /**
   * Converts a raw Compose Slider float into a valid 1-based page number using rounding.
   */
  fun sliderValueToPage(sliderValue: Float, totalPages: Int): Int {
    val safeTotal = totalPages.coerceAtLeast(1)
    if (sliderValue.isNaN()) return 1
    return kotlin.math.round(sliderValue).toInt().coerceIn(1, safeTotal)
  }
}
