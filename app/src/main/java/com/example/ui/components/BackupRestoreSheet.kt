package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.backup.BackupFeedback
import com.example.data.backup.BackupOptions
import com.example.data.backup.BackupUiState
import com.example.data.backup.PendingBackupImport
import com.example.data.backup.RestoreMode
import com.example.ui.theme.CoralRose
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TextMutedDark
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreSheet(
  state: BackupUiState,
  onUpdateOptions: (BackupOptions) -> Unit,
  onRequestExport: () -> Unit,
  onRequestImport: () -> Unit,
  onInspectSafetySnapshot: () -> Unit,
  onSelectRestoreMode: (RestoreMode) -> Unit,
  onCancelImport: () -> Unit,
  onConfirmImport: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier
) {
  val isBusyNow by rememberUpdatedState(state.isBusy)
  val sheetState = rememberModalBottomSheetState(
    skipPartiallyExpanded = true,
    confirmValueChange = { target -> !isBusyNow || target != SheetValue.Hidden }
  )

  ModalBottomSheet(
    onDismissRequest = { if (!state.isBusy) onDismiss() },
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    tonalElevation = 0.dp,
    modifier = modifier.testTag("backup_restore_sheet")
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .align(Alignment.CenterHorizontally)
        .navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, bottom = 24.dp)
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (state.pendingImport != null) {
              stringResource(R.string.backup_restore_preview_heading)
            } else {
              stringResource(R.string.backup_restore_title)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          if (state.pendingImport == null) {
            val lastLabel = formatBackupTimestamp(state.lastBackupTimestamp)
            Text(
              text = if (lastLabel != null) "Last backup · $lastLabel"
              else stringResource(R.string.backup_restore_never),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
        IconButton(
          onClick = onDismiss,
          enabled = !state.isBusy,
          modifier = Modifier.testTag("backup_close_button")
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.backup_restore_close_cd),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
          )
        }
      }

      if (state.isBusy) {
        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
          modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .clip(RoundedCornerShape(2.dp)),
          color = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        if (!state.busyMessage.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = state.busyMessage,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      val feedback = state.feedback
      if (feedback != null) {
        Spacer(modifier = Modifier.height(10.dp))
        BackupFeedbackBanner(feedback = feedback)
      }

      Spacer(modifier = Modifier.height(14.dp))

      val pending = state.pendingImport
      if (pending != null) {
        BackupImportPreviewContent(
          pending = pending,
          isBusy = state.isBusy,
          onSelectMode = onSelectRestoreMode,
          onCancel = onCancelImport,
          onConfirm = onConfirmImport
        )
      } else {
        BackupOverviewContent(
          state = state,
          onUpdateOptions = onUpdateOptions,
          onRequestExport = onRequestExport,
          onRequestImport = onRequestImport,
          onInspectSafetySnapshot = onInspectSafetySnapshot
        )
      }
    }
  }
}

@Composable
private fun BackupOverviewContent(
  state: BackupUiState,
  onUpdateOptions: (BackupOptions) -> Unit,
  onRequestExport: () -> Unit,
  onRequestImport: () -> Unit,
  onInspectSafetySnapshot: () -> Unit
) {
  val counts = state.currentCounts
  val summaryText = remember(counts) {
    formatBackupCounts(
      mangas = counts.mangaCount,
      chapters = counts.chapterCount,
      history = counts.historyCount
    )
  }

  Text(
    text = summaryText,
    style = MaterialTheme.typography.bodySmall,
    color = TextMutedDark
  )

  Spacer(modifier = Modifier.height(12.dp))
  HorizontalDivider(
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant
  )
  Spacer(modifier = Modifier.height(10.dp))

  Text(
    text = stringResource(R.string.backup_restore_include_header),
    style = MaterialTheme.typography.labelSmall,
    color = TextMutedDark,
    modifier = Modifier.padding(bottom = 2.dp)
  )

  val opts = state.exportOptions
  BackupOptionRow(
    title = stringResource(R.string.backup_restore_include_library),
    subtitle = stringResource(R.string.backup_restore_include_library_sub),
    checked = opts.includeLibrary,
    enabled = !state.isBusy,
    onCheckedChange = { onUpdateOptions(opts.copy(includeLibrary = it)) },
    tag = "backup_toggle_library"
  )
  BackupOptionRow(
    title = stringResource(R.string.backup_restore_include_progress),
    subtitle = stringResource(R.string.backup_restore_include_progress_sub),
    checked = opts.includeProgress,
    enabled = !state.isBusy,
    onCheckedChange = { onUpdateOptions(opts.copy(includeProgress = it)) },
    tag = "backup_toggle_progress"
  )
  BackupOptionRow(
    title = stringResource(R.string.backup_restore_include_prefs),
    subtitle = stringResource(R.string.backup_restore_include_prefs_sub),
    checked = opts.includePreferences,
    enabled = !state.isBusy,
    onCheckedChange = { onUpdateOptions(opts.copy(includePreferences = it)) },
    tag = "backup_toggle_preferences"
  )

  Spacer(modifier = Modifier.height(16.dp))

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Button(
      onClick = onRequestExport,
      enabled = !state.isBusy && opts.hasAnySelection,
      shape = RoundedCornerShape(10.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
      ),
      modifier = Modifier
        .weight(1f)
        .heightIn(min = 48.dp)
        .testTag("backup_export_button")
    ) {
      Icon(
        imageVector = Icons.Outlined.Upload,
        contentDescription = null,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.backup_restore_export),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    OutlinedButton(
      onClick = onRequestImport,
      enabled = !state.isBusy,
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
      colors = ButtonDefaults.outlinedButtonColors(
        contentColor = MaterialTheme.colorScheme.onSurface
      ),
      modifier = Modifier
        .weight(1f)
        .heightIn(min = 48.dp)
        .testTag("backup_import_button")
    ) {
      Icon(
        imageVector = Icons.Outlined.Download,
        contentDescription = null,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.backup_restore_import),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }

  Spacer(modifier = Modifier.height(10.dp))
  Text(
    text = stringResource(R.string.backup_restore_export_note),
    style = MaterialTheme.typography.labelSmall,
    color = TextMutedDark
  )

  val snapshotLabel = formatBackupTimestamp(state.safetySnapshotTimestamp)
  if (snapshotLabel != null) {
    Spacer(modifier = Modifier.height(14.dp))
    HorizontalDivider(
      thickness = 0.5.dp,
      color = MaterialTheme.colorScheme.outlineVariant
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = Icons.Outlined.History,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp)
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.backup_restore_snapshot_title),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = snapshotLabel,
          style = MaterialTheme.typography.labelSmall,
          color = TextMutedDark
        )
      }
      TextButton(
        onClick = onInspectSafetySnapshot,
        enabled = !state.isBusy,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("backup_restore_snapshot_button")
      ) {
        Text(
          text = stringResource(R.string.backup_restore_snapshot_action),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary
        )
      }
    }
  }
}

@Composable
private fun BackupImportPreviewContent(
  pending: PendingBackupImport,
  isBusy: Boolean,
  onSelectMode: (RestoreMode) -> Unit,
  onCancel: () -> Unit,
  onConfirm: () -> Unit
) {
  val payload = pending.payload
  val exportedLabel = formatBackupTimestamp(payload.exportedAt)
  val libraryCount = remember(payload.mangas) {
    payload.mangas.count { it.isFavorite || it.readingStatus != "NONE" }
  }
  val readChapterCount = remember(payload.chapters) {
    payload.chapters.count { it.isRead || it.readProgressPage > 1 }
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
      .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
      .padding(horizontal = 14.dp, vertical = 12.dp)
  ) {
    Text(
      text = pending.fileName,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    if (exportedLabel != null) {
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = "Exported $exportedLabel · v${payload.appVersion}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    val parts = buildList {
      if (payload.includeLibrary) add("$libraryCount ${if (libraryCount == 1) "title" else "titles"}")
      if (payload.includeProgress) {
        add("$readChapterCount ${if (readChapterCount == 1) "chapter" else "chapters"}")
        add("${payload.history.size} history")
      }
      if (payload.includePreferences && payload.preferences != null) add("preferences")
    }
    Text(
      text = if (parts.isNotEmpty()) parts.joinToString(" · ") else "No restorable items found",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface
    )
    if (pending.skippedCount > 0) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "${pending.skippedCount} unsupported ${if (pending.skippedCount == 1) "entry" else "entries"} skipped",
        style = MaterialTheme.typography.labelSmall,
        color = TextMutedDark
      )
    }
  }

  Spacer(modifier = Modifier.height(16.dp))

  Text(
    text = stringResource(R.string.backup_restore_mode_label),
    style = MaterialTheme.typography.labelSmall,
    color = TextMutedDark,
    modifier = Modifier.padding(bottom = 8.dp)
  )

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    RestoreModeOption(
      label = stringResource(R.string.backup_restore_mode_merge),
      selected = pending.mode == RestoreMode.MERGE,
      destructive = false,
      enabled = !isBusy,
      onClick = { onSelectMode(RestoreMode.MERGE) },
      tag = "backup_mode_merge",
      modifier = Modifier.weight(1f)
    )
    RestoreModeOption(
      label = stringResource(R.string.backup_restore_mode_replace),
      selected = pending.mode == RestoreMode.REPLACE,
      destructive = true,
      enabled = !isBusy,
      onClick = { onSelectMode(RestoreMode.REPLACE) },
      tag = "backup_mode_replace",
      modifier = Modifier.weight(1f)
    )
  }

  Spacer(modifier = Modifier.height(8.dp))
  Text(
    text = if (pending.mode == RestoreMode.MERGE) {
      stringResource(R.string.backup_restore_mode_merge_desc)
    } else {
      stringResource(R.string.backup_restore_mode_replace_desc)
    },
    style = MaterialTheme.typography.bodySmall,
    color = if (pending.mode == RestoreMode.REPLACE) CoralRose else MaterialTheme.colorScheme.onSurfaceVariant
  )
  Spacer(modifier = Modifier.height(4.dp))
  Text(
    text = stringResource(R.string.backup_restore_downloads_safe),
    style = MaterialTheme.typography.labelSmall,
    color = TextMutedDark
  )

  Spacer(modifier = Modifier.height(18.dp))

  val isReplace = pending.mode == RestoreMode.REPLACE
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    TextButton(
      onClick = onCancel,
      enabled = !isBusy,
      shape = RoundedCornerShape(10.dp),
      modifier = Modifier
        .weight(1f)
        .heightIn(min = 48.dp)
        .testTag("backup_cancel_import_button")
    ) {
      Text(
        text = stringResource(R.string.backup_restore_cancel),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }

    Button(
      onClick = onConfirm,
      enabled = !isBusy,
      shape = RoundedCornerShape(10.dp),
      colors = if (isReplace) {
        ButtonDefaults.buttonColors(
          containerColor = CoralRose.copy(alpha = 0.22f),
          contentColor = CoralRose
        )
      } else {
        ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary
        )
      },
      modifier = Modifier
        .weight(1f)
        .heightIn(min = 48.dp)
        .testTag("backup_confirm_import_button")
    ) {
      Text(
        text = if (isReplace) {
          stringResource(R.string.backup_restore_confirm_replace)
        } else {
          stringResource(R.string.backup_restore_confirm)
        },
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun BackupOptionRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  enabled: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .clip(RoundedCornerShape(8.dp))
      .clickable(enabled = enabled) { onCheckedChange(!checked) }
      .padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TextMutedDark
      )
    }
    Switch(
      checked = checked,
      enabled = enabled,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedBorderColor = Color.Transparent
      ),
      modifier = Modifier.testTag(tag)
    )
  }
}

@Composable
private fun RestoreModeOption(
  label: String,
  selected: Boolean,
  destructive: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier
) {
  val accent = if (destructive) CoralRose else MaterialTheme.colorScheme.primary
  val shape = RoundedCornerShape(10.dp)
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(shape)
      .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
      .border(
        width = 0.75.dp,
        color = if (selected) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
        shape = shape
      )
      .clickable(enabled = enabled, onClick = onClick)
      .padding(vertical = 10.dp)
      .testTag(tag),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      color = when {
        selected && destructive -> CoralRose
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
      },
      maxLines = 1
    )
  }
}

@Composable
private fun BackupFeedbackBanner(feedback: BackupFeedback) {
  val accent = if (feedback.isError) CoralRose else EmeraldGreen
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(accent.copy(alpha = 0.12f))
      .border(0.75.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag("backup_feedback_banner"),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = if (feedback.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
      contentDescription = null,
      tint = accent,
      modifier = Modifier.size(18.dp)
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = feedback.message,
      style = MaterialTheme.typography.bodySmall,
      color = accent
    )
  }
}

@Composable
fun formatBackupTimestamp(timestampMs: Long): String? {
  if (timestampMs <= 0L) return null
  return remember(timestampMs) {
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(timestampMs))
  }
}

fun formatBackupCounts(mangas: Int, chapters: Int, history: Int): String {
  val mLabel = if (mangas == 1) "title" else "titles"
  val cLabel = if (chapters == 1) "read chapter" else "read chapters"
  return "$mangas $mLabel · $chapters $cLabel · $history history"
}
