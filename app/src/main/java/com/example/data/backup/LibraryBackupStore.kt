package com.example.data.backup

import android.content.Context
import java.io.File

private const val PREFS_NAME = "kuro_backup_prefs"
private const val KEY_LAST_BACKUP_TS = "last_backup_timestamp"
private const val KEY_SAFETY_SNAPSHOT_TS = "safety_snapshot_timestamp"
private const val BACKUP_DIR_NAME = "backups"
private const val SAFETY_SNAPSHOT_FILE = "pre_restore_snapshot.json"
private const val SAFETY_SNAPSHOT_TMP = "pre_restore_snapshot.json.tmp"

/**
 * Persists backup timestamps and manages the private pre-restore recovery snapshot
 * strictly inside app-private [Context.getFilesDir] using fixed filenames.
 */
class LibraryBackupStore(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun getLastBackupTimestamp(): Long = prefs.getLong(KEY_LAST_BACKUP_TS, 0L)

  fun setLastBackupTimestamp(timestampMs: Long) {
    prefs.edit().putLong(KEY_LAST_BACKUP_TS, timestampMs).apply()
  }

  fun getSafetySnapshotTimestamp(): Long {
    val file = safetySnapshotFile()
    if (!file.exists() || !file.isFile || file.length() <= 0L) return 0L
    return prefs.getLong(KEY_SAFETY_SNAPSHOT_TS, file.lastModified()).coerceAtLeast(0L)
  }

  fun saveSafetySnapshot(json: String, timestampMs: Long): Boolean {
    return try {
      val dir = File(appContext.filesDir, BACKUP_DIR_NAME)
      if (!dir.exists()) dir.mkdirs()
      val tmpFile = File(dir, SAFETY_SNAPSHOT_TMP)
      val targetFile = File(dir, SAFETY_SNAPSHOT_FILE)
      tmpFile.writeText(json, Charsets.UTF_8)
      if (targetFile.exists()) targetFile.delete()
      val moved = tmpFile.renameTo(targetFile)
      if (!moved) {
        targetFile.writeText(json, Charsets.UTF_8)
        tmpFile.delete()
      }
      prefs.edit().putLong(KEY_SAFETY_SNAPSHOT_TS, timestampMs).apply()
      true
    } catch (_: Exception) {
      false
    }
  }

  fun readSafetySnapshot(): String? {
    val file = safetySnapshotFile()
    if (!file.exists() || !file.isFile) return null
    return try {
      file.inputStream().use { LibraryBackupCodec.readBoundedUtf8(it) }
    } catch (_: Exception) {
      null
    }
  }

  private fun safetySnapshotFile(): File {
    return File(File(appContext.filesDir, BACKUP_DIR_NAME), SAFETY_SNAPSHOT_FILE)
  }
}

data class PendingBackupImport(
  val fileName: String,
  val payload: BackupPayload,
  val skippedCount: Int = 0,
  val mode: RestoreMode = RestoreMode.MERGE,
  val fromSafetySnapshot: Boolean = false
)

data class BackupFeedback(
  val message: String,
  val isError: Boolean = false
)

data class BackupUiState(
  val isSheetOpen: Boolean = false,
  val isBusy: Boolean = false,
  val busyMessage: String? = null,
  val exportOptions: BackupOptions = BackupOptions(),
  val currentCounts: BackupCounts = BackupCounts(),
  val lastBackupTimestamp: Long = 0L,
  val safetySnapshotTimestamp: Long = 0L,
  val pendingImport: PendingBackupImport? = null,
  val feedback: BackupFeedback? = null
)
