package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateState
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import com.example.ui.theme.CoralRose
import com.example.ui.theme.EmeraldGreen

fun openExternalUrl(context: Context, url: String) {
  try {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
  } catch (_: Throwable) {
    // Ignore if no browser/handler is available on device
  }
}

@Composable
fun AppUpdateCard(
  updateState: AppUpdateState,
  onCheckUpdates: () -> Unit,
  onDownloadApk: (String) -> Unit,
  onOpenReleases: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(RoundedCornerShape(16.dp))
      .testTag("app_updates_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f)
        ) {
          Box(
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(CookieGold.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.SystemUpdate,
              contentDescription = stringResource(R.string.app_updates_title),
              tint = CookieGold,
              modifier = Modifier.size(19.dp)
            )
          }
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = stringResource(R.string.app_updates_title),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text = "Installed v${BuildConfig.VERSION_NAME} • ${AppUpdateChecker.GITHUB_OWNER}/${AppUpdateChecker.GITHUB_REPO}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Spacer(modifier = Modifier.width(8.dp))

        OutlinedButton(
          onClick = onCheckUpdates,
          enabled = updateState !is AppUpdateState.Checking,
          shape = RoundedCornerShape(12.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("check_updates_button")
        ) {
          if (updateState is AppUpdateState.Checking) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = CookieGold
            )
          } else {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = stringResource(R.string.app_updates_check_button),
              modifier = Modifier.size(16.dp),
              tint = CookieGold
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.app_updates_check_button),
              color = CookieGold,
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      when (updateState) {
        is AppUpdateState.Idle -> {
          Text(
            text = "Checks GitHub Releases on ${AppUpdateChecker.GITHUB_OWNER}/${AppUpdateChecker.GITHUB_REPO} for new APK builds.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }

        is AppUpdateState.Checking -> {
          Text(
            text = stringResource(R.string.app_updates_checking),
            style = MaterialTheme.typography.bodySmall,
            color = CookieGold
          )
        }

        is AppUpdateState.UpToDate -> {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(EmeraldGreen.copy(alpha = 0.12f))
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.CheckCircle,
              contentDescription = null,
              tint = EmeraldGreen,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = buildString {
                append("You are on the latest version (v${updateState.currentVersion})")
                if (!updateState.latestTag.isNullOrBlank()) {
                  append(" • Release ${updateState.latestTag}")
                }
              },
              style = MaterialTheme.typography.bodySmall,
              color = EmeraldGreen,
              fontWeight = FontWeight.Medium
            )
          }
        }

        is AppUpdateState.NoReleasesYet -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CookieSurfaceHighlight)
              .padding(10.dp)
          ) {
            Text(
              text = "No GitHub Releases published yet on ${AppUpdateChecker.GITHUB_OWNER}/${AppUpdateChecker.GITHUB_REPO}. Push changes to main or push a v* tag to publish an APK release.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = { onOpenReleases(updateState.repoUrl) },
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("open_github_releases_button")
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Open GitHub Releases", fontSize = 12.sp)
            }
          }
        }

        is AppUpdateState.Error -> {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CoralRose.copy(alpha = 0.12f))
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.ErrorOutline,
              contentDescription = null,
              tint = CoralRose,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = updateState.message,
              style = MaterialTheme.typography.bodySmall,
              color = CoralRose
            )
          }
        }

        is AppUpdateState.UpdateAvailable -> {
          val release = updateState.release
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(CookieSurfaceVariantDark)
              .border(1.dp, CookieGold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
              .padding(12.dp)
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.NewReleases,
                contentDescription = null,
                tint = CookieGold,
                modifier = Modifier.size(18.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Update Available: ${release.tagName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = CookieGold
              )
            }

            if (release.title.isNotBlank() && release.title != release.tagName) {
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = release.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
              )
            }

            val metaParts = buildList {
              release.apkName?.let { add(it) }
              if (release.formattedSize.isNotBlank()) add(release.formattedSize)
              if (release.publishedDate.isNotBlank()) add(release.publishedDate)
            }
            if (metaParts.isNotEmpty()) {
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }

            if (release.changelog.isNotBlank()) {
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = release.changelog,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
              )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              val downloadTarget = release.apkDownloadUrl ?: release.htmlUrl
              Button(
                onClick = { onDownloadApk(downloadTarget) },
                colors = ButtonDefaults.buttonColors(
                  containerColor = CookieGold,
                  contentColor = Color.Black
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("download_update_apk_button")
              ) {
                Icon(
                  imageVector = Icons.Default.CloudDownload,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = if (release.apkDownloadUrl != null) {
                    stringResource(R.string.app_updates_download_apk)
                  } else {
                    stringResource(R.string.app_updates_view_release)
                  },
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp
                )
              }

              OutlinedButton(
                onClick = { onOpenReleases(release.htmlUrl) },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("open_github_releases_button")
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                  contentDescription = stringResource(R.string.app_updates_view_release),
                  modifier = Modifier.size(16.dp)
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun AppUpdateAvailableDialog(
  state: AppUpdateState.UpdateAvailable,
  onDownloadApk: (String) -> Unit,
  onOpenRelease: (String) -> Unit,
  onDismiss: () -> Unit
) {
  val release = state.release
  val downloadTarget = release.apkDownloadUrl ?: release.htmlUrl

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Default.NewReleases,
        contentDescription = null,
        tint = CookieGold
      )
    },
    title = {
      Text(
        text = "KuroManga ${release.tagName} Available",
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 260.dp)
          .verticalScroll(rememberScrollState())
      ) {
        Text(
          text = "Installed: v${state.currentVersion} → New: ${release.tagName}",
          style = MaterialTheme.typography.labelMedium,
          color = CookieGold,
          fontWeight = FontWeight.SemiBold
        )
        val details = buildList {
          release.apkName?.let { add(it) }
          if (release.formattedSize.isNotBlank()) add(release.formattedSize)
          if (release.publishedDate.isNotBlank()) add(release.publishedDate)
        }
        if (details.isNotEmpty()) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = details.joinToString(" • "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        if (release.changelog.isNotBlank()) {
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = release.changelog,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
          )
        } else {
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = "A new APK build is ready on GitHub (${AppUpdateChecker.GITHUB_OWNER}/${AppUpdateChecker.GITHUB_REPO}).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onDownloadApk(downloadTarget)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(
          containerColor = CookieGold,
          contentColor = Color.Black
        ),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("dialog_download_update_button")
      ) {
        Icon(
          imageVector = Icons.Default.CloudDownload,
          contentDescription = null,
          modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = if (release.apkDownloadUrl != null) {
            stringResource(R.string.app_updates_download_apk)
          } else {
            stringResource(R.string.app_updates_view_release)
          },
          fontWeight = FontWeight.Bold
        )
      }
    },
    dismissButton = {
      Row {
        TextButton(
          onClick = {
            onOpenRelease(release.htmlUrl)
            onDismiss()
          },
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("GitHub")
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("dialog_dismiss_update_button")
        ) {
          Text(stringResource(R.string.app_updates_later))
        }
      }
    }
  )
}
