package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class AppUpdateRelease(
  val tagName: String,
  val versionName: String,
  val title: String,
  val changelog: String,
  val htmlUrl: String,
  val publishedDate: String,
  val apkName: String?,
  val apkDownloadUrl: String?,
  val apkSizeBytes: Long
) {
  val formattedSize: String
    get() = AppUpdateChecker.formatFileSize(apkSizeBytes)
}

sealed class AppUpdateState {
  data object Idle : AppUpdateState()
  data object Checking : AppUpdateState()
  data class UpToDate(
    val currentVersion: String,
    val latestTag: String?,
    val repoUrl: String
  ) : AppUpdateState()

  data class UpdateAvailable(
    val currentVersion: String,
    val release: AppUpdateRelease
  ) : AppUpdateState()

  data class NoReleasesYet(
    val currentVersion: String,
    val repoUrl: String
  ) : AppUpdateState()

  data class Error(val message: String) : AppUpdateState()
}

object AppUpdateChecker {
  const val GITHUB_OWNER = "YashMane424"
  const val GITHUB_REPO = "KuroManga"
  const val REPO_HTML_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
  const val RELEASES_HTML_URL = "$REPO_HTML_URL/releases"
  private const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
  private const val ALL_RELEASES_API = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=1"

  suspend fun checkLatestRelease(currentVersion: String): AppUpdateState = withContext(Dispatchers.IO) {
    try {
      val latestResponse = fetchGithubJson(LATEST_RELEASE_API)
      val releaseJson: JSONObject? = when (latestResponse.first) {
        200 -> JSONObject(latestResponse.second)
        404 -> {
          val listResponse = fetchGithubJson(ALL_RELEASES_API)
          if (listResponse.first == 200) {
            val arr = JSONArray(listResponse.second)
            if (arr.length() > 0) arr.getJSONObject(0) else null
          } else if (listResponse.first == 404) {
            return@withContext AppUpdateState.Error(
              "Repository $GITHUB_OWNER/$GITHUB_REPO was not found or is private."
            )
          } else {
            return@withContext AppUpdateState.Error("GitHub returned HTTP ${listResponse.first}.")
          }
        }
        403 -> return@withContext AppUpdateState.Error("GitHub API rate limit reached. Try again later.")
        else -> return@withContext AppUpdateState.Error("GitHub returned HTTP ${latestResponse.first}.")
      }

      if (releaseJson == null) {
        return@withContext AppUpdateState.NoReleasesYet(
          currentVersion = normalizeVersion(currentVersion),
          repoUrl = RELEASES_HTML_URL
        )
      }

      val release = parseReleaseJson(releaseJson)
      if (isNewerVersion(release.tagName, currentVersion)) {
        AppUpdateState.UpdateAvailable(
          currentVersion = normalizeVersion(currentVersion),
          release = release
        )
      } else {
        AppUpdateState.UpToDate(
          currentVersion = normalizeVersion(currentVersion),
          latestTag = release.tagName,
          repoUrl = release.htmlUrl.ifBlank { RELEASES_HTML_URL }
        )
      }
    } catch (e: Exception) {
      AppUpdateState.Error(
        e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not connect to GitHub."
      )
    }
  }

  private fun fetchGithubJson(url: String): Pair<Int, String> {
    val request = Request.Builder()
      .url(url)
      .header("Accept", "application/vnd.github+json")
      .header("X-GitHub-Api-Version", "2022-11-28")
      .get()
      .build()

    KuroHttpClient.okHttpClient.newCall(request).execute().use { response ->
      val body = response.body?.string().orEmpty()
      return response.code to body
    }
  }

  fun parseReleaseJson(json: JSONObject): AppUpdateRelease {
    val tagName = json.optString("tag_name", "").trim()
    val versionName = normalizeVersion(tagName)
    val rawTitle = json.optString("name", "").trim()
    val title = rawTitle.ifBlank { tagName.ifBlank { "New Release" } }
    val body = json.optString("body", "").trim()
    val htmlUrl = json.optString("html_url", RELEASES_HTML_URL).trim()
    val publishedRaw = json.optString("published_at", "").trim()
    val publishedDate = if (publishedRaw.length >= 10) publishedRaw.substring(0, 10) else ""

    var chosenApkName: String? = null
    var chosenApkUrl: String? = null
    var chosenApkSize = 0L

    val assets = json.optJSONArray("assets")
    if (assets != null) {
      for (i in 0 until assets.length()) {
        val asset = assets.optJSONObject(i) ?: continue
        val name = asset.optString("name", "").trim()
        val downloadUrl = asset.optString("browser_download_url", "").trim()
        if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
          val isPreferred = chosenApkUrl == null ||
            name.contains("release", ignoreCase = true) ||
            (chosenApkName?.contains("unsigned", ignoreCase = true) == true &&
              !name.contains("unsigned", ignoreCase = true))
          if (isPreferred) {
            chosenApkName = name
            chosenApkUrl = downloadUrl
            chosenApkSize = asset.optLong("size", 0L)
          }
        }
      }
    }

    return AppUpdateRelease(
      tagName = tagName,
      versionName = versionName,
      title = title,
      changelog = body,
      htmlUrl = htmlUrl,
      publishedDate = publishedDate,
      apkName = chosenApkName,
      apkDownloadUrl = chosenApkUrl,
      apkSizeBytes = chosenApkSize
    )
  }

  fun normalizeVersion(raw: String): String {
    return raw.trim().removePrefix("v").removePrefix("V").trim()
  }

  fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
    val remoteClean = normalizeVersion(remoteTag)
    val currentClean = normalizeVersion(currentVersion)
    if (remoteClean.isBlank() || currentClean.isBlank()) return false

    val remoteParts = remoteClean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val currentParts = currentClean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val maxLen = maxOf(remoteParts.size, currentParts.size)

    for (i in 0 until maxLen) {
      val r = remoteParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (r > c) return true
      if (r < c) return false
    }

    // Equal base numbers: stable release > pre-release (e.g. 1.1.0 > 1.1.0-beta)
    val remoteIsPre = remoteClean.contains('-')
    val currentIsPre = currentClean.contains('-')
    return !remoteIsPre && currentIsPre
  }

  fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
      String.format(Locale.US, "%.1f MB", mb)
    } else {
      val kb = bytes / 1024.0
      String.format(Locale.US, "%.0f KB", kb)
    }
  }
}
