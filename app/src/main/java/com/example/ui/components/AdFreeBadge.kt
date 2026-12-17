package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.EmeraldGreen

@Composable
fun AdFreeBanner(
  modifier: Modifier = Modifier
) {
  var showDetailsDialog by remember { mutableStateOf(false) }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
      .clickable { showDetailsDialog = true }
      .padding(horizontal = 14.dp, vertical = 12.dp)
      .testTag("ad_free_banner"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = Icons.Outlined.Shield,
      contentDescription = "Ad-free protection",
      tint = EmeraldGreen,
      modifier = Modifier.size(18.dp)
    )
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = "Ad-free shield active",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = "Blocks popups, ads, and trackers locally.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }

  if (showDetailsDialog) {
    AdFreeInfoDialog(onDismiss = { showDetailsDialog = false })
  }
}

@Composable
fun AdFreeInfoDialog(
  adsBlockedCount: Int? = null,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Outlined.Shield,
          contentDescription = null,
          tint = EmeraldGreen,
          modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Ad-Free Shield",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (adsBlockedCount != null && adsBlockedCount > 0) {
          Text(
            text = "$adsBlockedCount ads and trackers blocked this session.",
            style = MaterialTheme.typography.bodySmall,
            color = EmeraldGreen,
            fontWeight = FontWeight.Medium
          )
        }
        AdPromiseItem("No video popups or banner interruptions while reading.")
        AdPromiseItem("Offline chapter downloads and voice reading work locally.")
        AdPromiseItem("Reading history and library stay private on your device.")
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("dismiss_ad_dialog")
      ) {
        Text("Done", color = MaterialTheme.colorScheme.primary)
      }
    }
  )
}

@Composable
private fun AdPromiseItem(text: String) {
  Row(verticalAlignment = Alignment.Top) {
    Icon(
      imageVector = Icons.Outlined.CheckCircle,
      contentDescription = null,
      tint = EmeraldGreen,
      modifier = Modifier
        .padding(top = 2.dp)
        .size(15.dp)
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}
