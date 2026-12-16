package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceVariantDark

@Composable
fun GenreChip(
  label: String,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val bgColor by animateColorAsState(
    targetValue = if (isSelected) CookieGold else CookieSurfaceVariantDark,
    label = "chip_bg"
  )
  val textColor by animateColorAsState(
    targetValue = if (isSelected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
    label = "chip_text"
  )

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(20.dp))
      .background(bgColor)
      .then(
        if (!isSelected) {
          Modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
            shape = RoundedCornerShape(20.dp)
          )
        } else {
          Modifier
        }
      )
      .clickable { onClick() }
      .padding(horizontal = 14.dp, vertical = 7.dp)
      .testTag("genre_chip_$label")
  ) {
    Text(
      text = label,
      color = textColor,
      fontSize = 12.sp,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
    )
  }
}
