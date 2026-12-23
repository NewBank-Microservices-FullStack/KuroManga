package com.example.voice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.util.Log
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.example.data.remote.KuroHttpClient
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "OfflineOcrExtractor"
private const val MAX_DECODE_WIDTH = 1200
private const val MAX_DECODE_HEIGHT = 8000
private const val TILE_HEIGHT = 1600
private const val TILE_OVERLAP = 220

/**
 * Fully offline, on-device manga dialogue extractor backed by bundled ML Kit Text Recognition.
 * Loads the page image from local downloaded files (`file://`) or KuroManga's shared Coil image
 * cache/network (with source `Referer` headers), slices tall vertical webtoon strips into
 * overlapping horizontal tiles so small bubble text stays legible, and delegates sorting,
 * cleaning, emotion detection, and speaker alternation to [MangaOcrScriptBuilder].
 */
class OfflineOcrDialogueExtractor(context: Context) {

  private val appContext = context.applicationContext

  private val recognizer: TextRecognizer by lazy {
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
  }

  suspend fun extractPageScript(request: PageExtractionRequest): PageScript = withContext(Dispatchers.IO) {
    val pageUrl = request.pageUrl?.trim()
    if (pageUrl.isNullOrBlank()) {
      return@withContext PageScript(
        chapterId = request.chapterId,
        pageNumber = request.pageNumber,
        pageKey = request.pageKey,
        lines = emptyList(),
        isSamplePlaceholder = false,
        sourceMode = DialogueSourceMode.OFFLINE_OCR
      )
    }

    val loaded = loadPageBitmap(request)
      ?: throw IllegalStateException(
        "Could not load page ${request.pageNumber} image for offline OCR. Check your connection or download the chapter."
      )

    val bitmap = loaded.bitmap
    val ownsBitmap = loaded.ownsBitmap
    try {
      val imageWidth = bitmap.width.coerceAtLeast(1)
      val imageHeight = bitmap.height.coerceAtLeast(1)
      val collectedBlocks = mutableListOf<OcrTextBlock>()

      if (imageHeight <= 2200) {
        val visionText = recognizer.process(InputImage.fromBitmap(bitmap, 0)).awaitTask()
        for (block in visionText.textBlocks) {
          val box = block.boundingBox ?: continue
          collectedBlocks.add(
            OcrTextBlock(
              text = block.text,
              left = box.left,
              top = box.top,
              right = box.right,
              bottom = box.bottom,
              imageWidth = imageWidth,
              imageHeight = imageHeight
            )
          )
        }
      } else {
        var tileTop = 0
        val step = (TILE_HEIGHT - TILE_OVERLAP).coerceAtLeast(400)
        while (tileTop < imageHeight) {
          val remaining = imageHeight - tileTop
          val currentHeight = minOf(TILE_HEIGHT, remaining).coerceAtLeast(1)
          val tile = Bitmap.createBitmap(bitmap, 0, tileTop, imageWidth, currentHeight)
          try {
            val visionText = recognizer.process(InputImage.fromBitmap(tile, 0)).awaitTask()
            for (block in visionText.textBlocks) {
              val box = block.boundingBox ?: continue
              collectedBlocks.add(
                OcrTextBlock(
                  text = block.text,
                  left = box.left,
                  top = box.top + tileTop,
                  right = box.right,
                  bottom = box.bottom + tileTop,
                  imageWidth = imageWidth,
                  imageHeight = imageHeight
                )
              )
            }
          } finally {
            if (!tile.isRecycled) tile.recycle()
          }
          if (tileTop + currentHeight >= imageHeight) break
          tileTop += step
        }
      }

      MangaOcrScriptBuilder.buildScript(
        blocks = collectedBlocks,
        chapterId = request.chapterId,
        pageNumber = request.pageNumber,
        pageKey = request.pageKey,
        direction = request.readingDirection
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Offline OCR failed on page ${request.pageNumber}", e)
      throw IllegalStateException("Offline OCR failed on page ${request.pageNumber}: ${e.localizedMessage ?: "unknown error"}")
    } finally {
      if (ownsBitmap && !bitmap.isRecycled) {
        bitmap.recycle()
      }
    }
  }

  fun close() {
    try {
      recognizer.close()
    } catch (_: Exception) {
    }
  }

  private data class LoadedBitmap(val bitmap: Bitmap, val ownsBitmap: Boolean)

  private suspend fun loadPageBitmap(request: PageExtractionRequest): LoadedBitmap? {
    val pageUrl = request.pageUrl?.trim().orEmpty()
    if (pageUrl.startsWith("file://")) {
      val file = File(pageUrl.removePrefix("file://"))
      if (!file.exists() || !file.isFile) return null
      val decoded = decodeLocalFile(file) ?: return null
      return LoadedBitmap(decoded, ownsBitmap = true)
    }

    val builder = ImageRequest.Builder(appContext)
      .data(pageUrl)
      .allowHardware(false)
      .bitmapConfig(Bitmap.Config.ARGB_8888)
      .size(MAX_DECODE_WIDTH, MAX_DECODE_HEIGHT)
      .scale(Scale.FIT)

    if (pageUrl.startsWith("http", ignoreCase = true)) {
      val referer = resolveReferer(request)
      if (!referer.isNullOrBlank()) {
        builder.addHeader("Referer", referer)
      }
    }

    val result = KuroHttpClient.getImageLoader(appContext).execute(builder.build())
    if (result !is SuccessResult) return null
    val drawable = result.drawable
    val rawBitmap = (drawable as? BitmapDrawable)?.bitmap ?: return null
    if (rawBitmap.config == Bitmap.Config.ARGB_8888) {
      return LoadedBitmap(rawBitmap, ownsBitmap = false)
    }
    val copy = rawBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    return LoadedBitmap(copy, ownsBitmap = true)
  }

  private fun decodeLocalFile(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while ((bounds.outWidth / sampleSize) > MAX_DECODE_WIDTH || (bounds.outHeight / sampleSize) > MAX_DECODE_HEIGHT) {
      sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply {
      inSampleSize = sampleSize
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
  }

  private fun resolveReferer(request: PageExtractionRequest): String? {
    return when (request.sourceName.uppercase(Locale.US)) {
      "ASURA" -> "https://asurascans.com/"
      "MANGAMELON" -> "https://mangamelon.com/"
      "WEEBCENTRAL" -> "https://weebcentral.com/"
      "ANIMEPLANET" -> "https://www.anime-planet.com/"
      "MANGAPILL" -> "https://mangapill.com/"
      "MANGADEX" -> "https://mangadex.org/"
      else -> {
        val src = request.chapterSourceUrl ?: request.mangaSourceUrl
        if (!src.isNullOrBlank() && src.startsWith("http", ignoreCase = true)) {
          Regex("""^(https?://[^/]+/?)""").find(src)?.groupValues?.get(1)
        } else null
      }
    }
  }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
  addOnSuccessListener { value ->
    if (cont.isActive) cont.resume(value)
  }
  addOnFailureListener { error ->
    if (cont.isActive) cont.resumeWithException(error)
  }
  addOnCanceledListener {
    if (cont.isActive) cont.cancel()
  }
}
