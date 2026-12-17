package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun GenreChip(
  label: String,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val bgColor by animateColorAsState(
    targetValue = if (isSelected) {
      MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
      Color.Transparent
    },
    animationSpec = tween(180),
    label = "chip_bg"
  )
  val borderColor by animateColorAsState(
    targetValue = if (isSelected) {
      MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    } else {
      MaterialTheme.colorScheme.outlineVariant
    },
    animationSpec = tween(180),
    label = "chip_border"
  )
  val textColor by animateColorAsState(
    targetValue = if (isSelected) {
      MaterialTheme.colorScheme.onPrimaryContainer
    } else {
      MaterialTheme.colorScheme.onSurfaceVariant
    },
    animationSpec = tween(180),
    label = "chip_text"
  )

  val shape = RoundedCornerShape(10.dp)
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(shape)
      .background(bgColor)
      .border(width = 0.75.dp, color = borderColor, shape = shape)
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 7.dp)
      .testTag("genre_chip_$label"),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = textColor,
      fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}
