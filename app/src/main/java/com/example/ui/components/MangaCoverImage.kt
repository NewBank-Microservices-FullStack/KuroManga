package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.remote.KuroHttpClient
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.NeonViolet

@Composable
fun MangaCoverImage(
  coverUrl: String?,
  coverDrawableName: String,
  contentDescription: String,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop
) {
  val context = LocalContext.current
  val imageLoader = remember(context) { KuroHttpClient.getImageLoader(context) }

  val rawResId = remember(coverDrawableName) {
    context.resources.getIdentifier(
      coverDrawableName,
      "drawable",
      context.packageName
    )
  }
  val fallbackResId = remember(rawResId) {
    if (rawResId != 0) rawResId
    else context.resources.getIdentifier("cover_shadow_hunter", "drawable", context.packageName)
  }

  if (!coverUrl.isNullOrBlank()) {
    val request = remember(coverUrl, fallbackResId) {
      ImageRequest.Builder(context)
        .data(coverUrl)
        .crossfade(true)
        .apply {
          if (fallbackResId != 0) {
            placeholder(fallbackResId)
            error(fallbackResId)
          }
        }
        .build()
    }
    AsyncImage(
      model = request,
      imageLoader = imageLoader,
      contentDescription = contentDescription,
      contentScale = contentScale,
      modifier = modifier
    )
  } else if (fallbackResId != 0) {
    AsyncImage(
      model = fallbackResId,
      imageLoader = imageLoader,
      contentDescription = contentDescription,
      contentScale = contentScale,
      modifier = modifier
    )
  } else {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(NeonViolet.copy(alpha = 0.5f), CookieSurfaceVariantDark)
          )
        )
    )
  }
}
