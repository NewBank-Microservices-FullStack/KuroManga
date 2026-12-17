package com.example.voice

import com.squareup.moshi.JsonWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface CustomTtsResult {
  data class Audio(val bytes: ByteArray, val extension: String) : CustomTtsResult
  data class Failure(val message: String, val isTransient: Boolean) : CustomTtsResult
}

/**
 * Clean HTTP client for user-configured OpenAI-compatible `/v1/audio/speech` servers
 * (e.g., Kokoro-FastAPI, OpenedAI-Speech / Piper, AllTalk TTS). Uses an isolated OkHttpClient
 * with no cookies and no manga site Referer headers so reader cookies are never leaked.
 */
class CustomTtsHttpClient {

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .cookieJar(CookieJar.NO_COOKIES)
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(35, TimeUnit.SECONDS)
      .writeTimeout(15, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()
  }

  suspend fun synthesize(
    config: CustomTtsConfig,
    text: String,
    voice: String,
    speed: Float
  ): CustomTtsResult = withContext(Dispatchers.IO) {
    val rawUrl = config.endpointUrl.trim()
    val parsedUrl = rawUrl.toHttpUrlOrNull()
      ?: return@withContext CustomTtsResult.Failure(
        "Invalid TTS server URL. Enter a full https:// (or local http://127.0.0.1) endpoint.",
        isTransient = false
      )
    if (parsedUrl.scheme != "https" && parsedUrl.scheme != "http") {
      return@withContext CustomTtsResult.Failure(
        "Only http:// and https:// endpoints are supported.",
        isTransient = false
      )
    }

    val safeSpeed = speed.coerceIn(0.5f, 2.0f)
    val modelName = config.model.trim().ifEmpty { "tts-1" }
    val voiceName = voice.trim().ifEmpty { "alloy" }
    val jsonBody = buildSpeechRequestJson(modelName, text, voiceName, safeSpeed)

    val reqBuilder = Request.Builder()
      .url(parsedUrl)
      .header("Accept", "audio/*, application/octet-stream")
      .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))

    val token = config.apiKey.trim()
    if (token.isNotEmpty()) {
      reqBuilder.header("Authorization", "Bearer $token")
    }

    try {
      client.newCall(reqBuilder.build()).execute().use { response ->
        if (!response.isSuccessful) {
          val errSnippet = runCatching { response.body?.string()?.take(140)?.trim() }.getOrNull().orEmpty()
          val detail = if (errSnippet.isNotEmpty()) " ($errSnippet)" else ""
          val isTransient = response.code == 429 || response.code in 500..599
          return@withContext CustomTtsResult.Failure(
            "Custom TTS server returned HTTP ${response.code}$detail",
            isTransient = isTransient
          )
        }
        val body = response.body
          ?: return@withContext CustomTtsResult.Failure("Custom TTS server returned an empty response.", isTransient = true)
        val contentLength = body.contentLength()
        if (contentLength > MAX_AUDIO_BYTES) {
          return@withContext CustomTtsResult.Failure("Custom TTS audio clip exceeded 25 MB limit.", isTransient = false)
        }
        val bytes = body.bytes()
        if (bytes.isEmpty()) {
          return@withContext CustomTtsResult.Failure("Custom TTS server returned 0 audio bytes.", isTransient = true)
        }
        if (bytes.size > MAX_AUDIO_BYTES) {
          return@withContext CustomTtsResult.Failure("Custom TTS audio clip exceeded 25 MB limit.", isTransient = false)
        }
        val ext = detectAudioExtension(response.header("Content-Type"))
        CustomTtsResult.Audio(bytes = bytes, extension = ext)
      }
    } catch (e: IOException) {
      val msg = e.localizedMessage.orEmpty()
      val friendly = if (msg.contains("CLEARTEXT", ignoreCase = true)) {
        "Plain HTTP is only allowed for localhost/127.0.0.1. Use https:// for remote servers (e.g. Tailscale or tunnel)."
      } else {
        "Could not reach Custom TTS server: ${msg.ifBlank { "connection failed" }}"
      }
      CustomTtsResult.Failure(friendly, isTransient = true)
    } catch (e: Exception) {
      CustomTtsResult.Failure(e.localizedMessage ?: "Custom TTS request failed.", isTransient = true)
    }
  }

  companion object {
    private const val MAX_AUDIO_BYTES = 25 * 1024 * 1024
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    fun buildSpeechRequestJson(model: String, input: String, voice: String, speed: Float): String {
      val buffer = Buffer()
      val writer = JsonWriter.of(buffer)
      writer.beginObject()
      writer.name("model").value(model)
      writer.name("input").value(input)
      writer.name("voice").value(voice)
      writer.name("speed").value(speed.toDouble())
      writer.name("response_format").value("wav")
      writer.endObject()
      return buffer.readUtf8()
    }

    fun detectAudioExtension(contentType: String?): String {
      val lower = contentType?.lowercase(Locale.US).orEmpty()
      return when {
        lower.contains("wav") || lower.contains("wave") -> "wav"
        lower.contains("mpeg") || lower.contains("mp3") -> "mp3"
        lower.contains("ogg") || lower.contains("opus") -> "ogg"
        lower.contains("flac") -> "flac"
        lower.contains("aac") || lower.contains("mp4") -> "m4a"
        else -> "wav"
      }
    }
  }
}
