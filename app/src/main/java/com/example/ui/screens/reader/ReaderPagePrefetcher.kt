package com.example.ui.screens.reader

import android.content.Context
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.local.ChapterEntity
import com.example.data.local.MangaEntity
import com.example.data.remote.KuroHttpClient
import java.io.File

internal const val DEFAULT_PREFETCH_AHEAD_COUNT = 4

/**
 * Pure sliding-window selector returning the next [aheadCount] unique image URLs strictly after
 * the 1-indexed [currentPage] so upcoming pages are warm without bursting an entire chapter CDN.
 */
internal fun computePrefetchPageUrls(
  pageUrls: List<String>,
  currentPage: Int,
  aheadCount: Int = DEFAULT_PREFETCH_AHEAD_COUNT
): List<String> {
  if (pageUrls.isEmpty() || aheadCount <= 0) return emptyList()
  val startIndex = currentPage.coerceAtLeast(1)
  if (startIndex >= pageUrls.size) return emptyList()
  val endIndexExclusive = (startIndex + aheadCount).coerceAtMost(pageUrls.size)
  return pageUrls
    .subList(startIndex, endIndexExclusive)
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .distinct()
}

/**
 * Enqueues upcoming chapter images into Coil's cache using the exact same host-matched Referer
 * and bitmap configuration as [LiveWebComicPageItem] so cache entries hit cleanly when displayed.
 */
internal fun enqueueUpcomingPagePrefetch(
  context: Context,
  pageUrls: List<String>,
  currentPage: Int,
  manga: MangaEntity,
  chapter: ChapterEntity,
  alreadyPrefetched: MutableSet<String>,
  aheadCount: Int = DEFAULT_PREFETCH_AHEAD_COUNT
) {
  val targets = computePrefetchPageUrls(pageUrls, currentPage, aheadCount)
    .filterNot { it in alreadyPrefetched }
  if (targets.isEmpty()) return

  val imageLoader = KuroHttpClient.getImageLoader(context)
  for (url in targets) {
    alreadyPrefetched.add(url)
    val modelData: Any = if (url.startsWith("file://")) {
      File(url.removePrefix("file://"))
    } else {
      url
    }
    val builder = ImageRequest.Builder(context)
      .data(modelData)
      .setParameter("retry", 0)
      .crossfade(false)
      .allowHardware(false)
      .precision(Precision.INEXACT)
      .memoryCachePolicy(CachePolicy.ENABLED)
      .diskCachePolicy(CachePolicy.ENABLED)

    val referer = resolveImageReferer(
      imageUrl = url,
      sourceName = manga.sourceName,
      chapterSourceUrl = chapter.sourceUrl,
      mangaSourceUrl = manga.sourceUrl
    )
    if (!referer.isNullOrBlank()) {
      builder.addHeader("Referer", referer)
    }
    imageLoader.enqueue(builder.build())
  }
}
