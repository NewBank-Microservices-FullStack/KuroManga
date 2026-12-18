package com.example.ui.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.decode.DataSource
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.data.remote.KuroHttpClient

/**
 * Shared 5:7 portrait ratio matching standard manga (B6 ~0.703), manhwa (~0.714),
 * 2:3 (0.667), and 3:4 (0.75) posters across every card, row, and details screen.
 */
const val MANGA_POSTER_ASPECT_RATIO = 0.71f

enum class CoverFitMode {
  /** Fills edge-to-edge when close to the frame ratio; otherwise fits the full poster over a blurred backdrop. */
  ADAPTIVE,
  /** Always fits the full uncropped poster inside the frame over a blurred backdrop. */
  FIT,
  /** Always crops edge-to-edge (used for decorative atmospheric backdrops). */
  CROP
}

internal enum class ResolvedCoverScale {
  CROP,
  FIT_WITH_BACKDROP
}

internal fun resolveCoverScale(
  imageWidth: Int,
  imageHeight: Int,
  frameWidth: Float,
  frameHeight: Float,
  fitMode: CoverFitMode,
  maxCropMismatch: Float = 1.16f
): ResolvedCoverScale {
  if (fitMode == CoverFitMode.CROP) return ResolvedCoverScale.CROP
  if (fitMode == CoverFitMode.FIT) return ResolvedCoverScale.FIT_WITH_BACKDROP
  if (imageWidth <= 0 || imageHeight <= 0 || frameWidth <= 0f || frameHeight <= 0f) {
    return ResolvedCoverScale.CROP
  }
  val imgRatio = imageWidth.toFloat() / imageHeight.toFloat()
  val frameRatio = frameWidth / frameHeight
  val mismatch = maxOf(imgRatio / frameRatio, frameRatio / imgRatio)
  return if (mismatch > maxCropMismatch) {
    ResolvedCoverScale.FIT_WITH_BACKDROP
  } else {
    ResolvedCoverScale.CROP
  }
}

private fun quantizeTargetPx(rawPx: Int): Int {
  return (((rawPx.coerceAtLeast(32) + 31) / 32) * 32).coerceAtMost(1280)
}

@Composable
fun MangaCoverImage(
  coverUrl: String?,
  coverDrawableName: String = "",
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop,
  fitMode: CoverFitMode = if (contentScale == ContentScale.Fit) CoverFitMode.FIT else CoverFitMode.ADAPTIVE,
  maxCropMismatch: Float = 1.16f,
  cropAlignment: Alignment = BiasAlignment(0f, -0.35f),
  blurRadius: Dp = 0.dp
) {
  val surfaceLow = MaterialTheme.colorScheme.surfaceContainerLow
  val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
  val placeholderTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
  val trimmedUrl = coverUrl?.trim().orEmpty()

  BoxWithConstraints(
    modifier = modifier
      .clipToBounds()
      .background(surfaceLow),
    contentAlignment = Alignment.Center
  ) {
    val density = LocalDensity.current
    val hasBoundedSize = constraints.hasBoundedWidth && constraints.hasBoundedHeight
    val frameWidthPx = if (hasBoundedSize) with(density) { maxWidth.roundToPx() }.coerceAtLeast(1) else 0
    val frameHeightPx = if (hasBoundedSize) with(density) { maxHeight.roundToPx() }.coerceAtLeast(1) else 0
    val requestWidthPx = if (hasBoundedSize) quantizeTargetPx(frameWidthPx) else 0
    val requestHeightPx = if (hasBoundedSize) quantizeTargetPx(frameHeightPx) else 0
    val minSideDp = minOf(maxWidth, maxHeight)

    if (trimmedUrl.isBlank()) {
      CoverPlaceholder(
        surfaceLow = surfaceLow,
        surfaceHigh = surfaceHigh,
        iconTint = placeholderTint,
        showIcon = fitMode != CoverFitMode.CROP && blurRadius == 0.dp,
        minSideDp = minSideDp
      )
      return@BoxWithConstraints
    }

    val context = LocalContext.current
    val imageLoader = remember(context) { KuroHttpClient.getImageLoader(context) }
    val request = remember(trimmedUrl, requestWidthPx, requestHeightPx) {
      ImageRequest.Builder(context)
        .data(trimmedUrl)
        .crossfade(false)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .apply {
          if (requestWidthPx > 0 && requestHeightPx > 0) {
            size(requestWidthPx, requestHeightPx)
          }
        }
        .build()
    }

    val painter = rememberAsyncImagePainter(
      model = request,
      imageLoader = imageLoader,
      contentScale = ContentScale.Crop
    )
    val state = painter.state
    val successState = state as? AsyncImagePainter.State.Success
    val intrinsicW = successState?.result?.drawable?.intrinsicWidth ?: 0
    val intrinsicH = successState?.result?.drawable?.intrinsicHeight ?: 0
    val hasValidBitmap = successState != null && intrinsicW > 4 && intrinsicH > 4
    val fromMemory = successState?.result?.dataSource == DataSource.MEMORY_CACHE
    val imageAlpha by animateFloatAsState(
      targetValue = if (hasValidBitmap) 1f else 0f,
      animationSpec = tween(durationMillis = if (fromMemory) 0 else 180),
      label = "cover_fade"
    )

    if (!hasValidBitmap || imageAlpha < 0.99f) {
      CoverPlaceholder(
        surfaceLow = surfaceLow,
        surfaceHigh = surfaceHigh,
        iconTint = placeholderTint,
        showIcon = fitMode != CoverFitMode.CROP && blurRadius == 0.dp && state is AsyncImagePainter.State.Error,
        minSideDp = minSideDp
      )
    }

    if (hasValidBitmap) {
      val resolvedScale = resolveCoverScale(
        imageWidth = intrinsicW,
        imageHeight = intrinsicH,
        frameWidth = frameWidthPx.toFloat(),
        frameHeight = frameHeightPx.toFloat(),
        fitMode = fitMode,
        maxCropMismatch = maxCropMismatch
      )
      if (resolvedScale == ResolvedCoverScale.FIT_WITH_BACKDROP) {
        val backdropBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          Modifier.blur(18.dp, BlurredEdgeTreatment.Rectangle)
        } else {
          Modifier
        }
        Image(
          painter = painter,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          alignment = Alignment.Center,
          alpha = 0.42f * imageAlpha,
          modifier = Modifier
            .fillMaxSize()
            .then(backdropBlur)
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.30f * imageAlpha))
        )
        Image(
          painter = painter,
          contentDescription = contentDescription,
          contentScale = ContentScale.Fit,
          alignment = Alignment.Center,
          alpha = imageAlpha,
          modifier = Modifier.fillMaxSize()
        )
      } else {
        val blurMod = if (blurRadius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          Modifier.blur(blurRadius, BlurredEdgeTreatment.Rectangle)
        } else {
          Modifier
        }
        Image(
          painter = painter,
          contentDescription = contentDescription,
          contentScale = ContentScale.Crop,
          alignment = cropAlignment,
          alpha = imageAlpha,
          modifier = Modifier
            .fillMaxSize()
            .then(blurMod)
        )
      }
    }
  }
}

@Composable
private fun CoverPlaceholder(
  surfaceLow: Color,
  surfaceHigh: Color,
  iconTint: Color,
  showIcon: Boolean,
  minSideDp: Dp
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Brush.verticalGradient(listOf(surfaceHigh.copy(alpha = 0.85f), surfaceLow))),
    contentAlignment = Alignment.Center
  ) {
    if (showIcon && minSideDp >= 34.dp) {
      val iconSize = (minSideDp * 0.28f).coerceIn(14.dp, 28.dp)
      Icon(
        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(iconSize)
      )
    }
  }
}
