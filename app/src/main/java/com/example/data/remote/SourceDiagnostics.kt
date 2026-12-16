package com.example.data.remote

import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource

enum class SourceFetchState(val label: String) {
  IDLE("Idle"),
  LOADING("Loading"),
  SUCCESS("Ready"),
  NEEDS_VERIFICATION("Verify Needed"),
  EMPTY("Empty"),
  ERROR("Error")
}

enum class SourceFetchMethod(val label: String) {
  NONE("—"),
  HTTP_API("API"),
  HTTP_HTML("HTML"),
  WEBVIEW_API("Browser API"),
  WEBVIEW_DOM("Browser DOM"),
  VERIFY_POPUP("Verified")
}

data class SourceDiagnostic(
  val source: OnlineSource,
  val state: SourceFetchState = SourceFetchState.IDLE,
  val method: SourceFetchMethod = SourceFetchMethod.NONE,
  val itemCount: Int = 0,
  val httpStatus: Int? = null,
  val finalUrl: String? = null,
  val pageTitle: String? = null,
  val summary: String = "Not checked yet",
  val debugDetail: String = "",
  val updatedAtMs: Long = System.currentTimeMillis()
)

data class SourceVerifyRequest(
  val source: OnlineSource,
  val url: String,
  val query: String = "",
  val comicType: String = "ALL",
  val reason: String = "Verification required"
)

data class SourceCatalogUpdate(
  val source: OnlineSource,
  val mangas: List<MangaEntity>,
  val diagnostic: SourceDiagnostic
)

data class HttpGetResult(
  val body: String? = null,
  val statusCode: Int? = null,
  val finalUrl: String? = null,
  val challengeDetected: Boolean = false,
  val errorMessage: String? = null
) {
  val isOk: Boolean get() = !body.isNullOrBlank() && !challengeDetected
}

data class WebExtractionResult(
  val payload: String? = null,
  val httpStatus: Int? = null,
  val finalUrl: String? = null,
  val pageTitle: String? = null,
  val challengeDetected: Boolean = false,
  val rendererCrashed: Boolean = false,
  val timedOut: Boolean = false,
  val errorReason: String? = null,
  val linkCount: Int = 0,
  val imageCount: Int = 0,
  val textLength: Int = 0,
  val sampleLinks: String = ""
)

object SourceDiagnosticsFormatter {
  val concreteSources: List<OnlineSource> = listOf(
    OnlineSource.ASURA,
    OnlineSource.MANGAMELON,
    OnlineSource.MANGADEX,
    OnlineSource.MANGAPILL,
    OnlineSource.WEEBCENTRAL
  )

  fun formatReport(
    diagnostics: Map<OnlineSource, SourceDiagnostic>,
    browserUserAgent: String = KuroHttpClient.USER_AGENT
  ): String {
    val sb = StringBuilder()
    sb.appendLine("KuroManga Source Diagnostics")
    sb.appendLine("UA: $browserUserAgent")
    for (src in concreteSources) {
      val d = diagnostics[src]
      if (d == null) {
        sb.appendLine("- ${src.displayName}: IDLE")
      } else {
        sb.append("- ${src.displayName}: ${d.state.label}")
        if (d.method != SourceFetchMethod.NONE) sb.append(" [${d.method.label}]")
        sb.append(" items=${d.itemCount}")
        if (d.httpStatus != null) sb.append(" http=${d.httpStatus}")
        sb.appendLine(" | ${d.summary}")
        if (!d.finalUrl.isNullOrBlank()) sb.appendLine("  url: ${d.finalUrl}")
        if (!d.pageTitle.isNullOrBlank()) sb.appendLine("  title: ${d.pageTitle.take(120)}")
        if (d.debugDetail.isNotBlank()) sb.appendLine("  detail: ${d.debugDetail.take(300)}")
      }
    }
    return sb.toString().trimEnd()
  }

  fun extractHost(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return try {
      java.net.URI(url).host?.removePrefix("www.")
    } catch (_: Exception) {
      null
    }
  }
}
