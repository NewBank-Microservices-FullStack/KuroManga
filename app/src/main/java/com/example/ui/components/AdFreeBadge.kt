package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieGoldDark
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.NeonViolet

@Composable
fun AdFreeBanner(
  modifier: Modifier = Modifier
) {
  var showDetailsDialog by remember { mutableStateOf(false) }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(
        Brush.horizontalGradient(
          listOf(
            CookieGoldDark.copy(alpha = 0.25f),
            NeonViolet.copy(alpha = 0.2f),
            EmeraldGreen.copy(alpha = 0.2f)
          )
        )
      )
      .border(
        width = 1.dp,
        brush = Brush.horizontalGradient(
          listOf(CookieGold.copy(alpha = 0.4f), EmeraldGreen.copy(alpha = 0.4f))
        ),
        shape = RoundedCornerShape(12.dp)
      )
      .clickable { showDetailsDialog = true }
      .padding(horizontal = 14.dp, vertical = 10.dp)
      .testTag("ad_free_banner")
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(EmeraldGreen.copy(alpha = 0.25f))
          .padding(6.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Shield,
          contentDescription = "Ad-free guarantee",
          tint = EmeraldGreen,
          modifier = Modifier.size(18.dp)
        )
      }

      Spacer(modifier = Modifier.width(10.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "KuroManga Ad-Free Shield",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
          )
          Spacer(modifier = Modifier.width(6.dp))
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(EmeraldGreen)
              .padding(horizontal = 4.dp, vertical = 1.dp)
          ) {
            Text(
              text = "ACTIVE",
              color = Color.Black,
              fontSize = 9.sp,
              fontWeight = FontWeight.Black
            )
          }
        }
        Text(
          text = "Zero ads, zero intrusive trackers. Offline caching enabled.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }

  if (showDetailsDialog) {
    AlertDialog(
      onDismissRequest = { showDetailsDialog = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Security, contentDescription = null, tint = EmeraldGreen)
          Spacer(modifier = Modifier.width(8.dp))
          Text("KuroManga Ad-Free Architecture")
        }
      },
      text = {
        Column {
          AdPromiseItem("No video popups or banner interruptions during manga reading.")
          AdPromiseItem("Full offline reader with zero network dependencies.")
          AdPromiseItem("Privacy-first reading history and personalized recommendations stored locally.")
          AdPromiseItem("Smooth 60/120fps continuous webtoon rendering with zero ad lag.")
        }
      },
      confirmButton = {
        TextButton(
          onClick = { showDetailsDialog = false },
          modifier = Modifier.testTag("dismiss_ad_dialog")
        ) {
          Text("Awesome", color = CookieGold)
        }
      }
    )
  }
}

@Composable
private fun AdPromiseItem(text: String) {
  Row(
    modifier = Modifier.padding(vertical = 4.dp),
    verticalAlignment = Alignment.Top
  ) {
    Icon(
      imageVector = Icons.Default.CheckCircle,
      contentDescription = null,
      tint = EmeraldGreen,
      modifier = Modifier
        .size(16.dp)
        .padding(top = 2.dp)
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface
    )
  }
}
