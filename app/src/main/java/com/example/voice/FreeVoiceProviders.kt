package com.example.voice

import android.content.Context
import android.content.Intent
import android.net.Uri

data class VoiceProviderLink(
  val label: String,
  val url: String
)

data class FreeVoiceEngineProvider(
  val id: String,
  val name: String,
  val packageNames: List<String>,
  val tag: String,
  val description: String,
  val links: List<VoiceProviderLink>
)

data class CustomTtsPreset(
  val id: String,
  val label: String,
  val subtitle: String,
  val defaultEndpoint: String,
  val defaultModel: String,
  val defaultVoicesCsv: String
)

/**
 * Curated directory of free, offline Android TTS engines (which plug directly into KuroManga's
 * system TTS picker with zero extra permissions or dynamic code loading) and quick-fill presets
 * for free, self-hosted OpenAI-compatible TTS servers.
 */
object FreeVoiceProviders {

  val OFFLINE_ANDROID_ENGINES: List<FreeVoiceEngineProvider> = listOf(
    FreeVoiceEngineProvider(
      id = "sherpatts",
      name = "SherpaTTS (Piper & Coqui)",
      packageNames = listOf("org.woheller69.ttsengine"),
      tag = "Open Source • Neural",
      description = "Free offline neural voice engine. Download Piper & Coqui voice packs inside the app, then select it above.",
      links = listOf(
        VoiceProviderLink("F-Droid", "https://f-droid.org/packages/org.woheller69.ttsengine/"),
        VoiceProviderLink("GitHub", "https://github.com/woheller69/ttsEngine")
      )
    ),
    FreeVoiceEngineProvider(
      id = "sherpa_onnx_kokoro",
      name = "Sherpa-ONNX (Kokoro & Piper)",
      packageNames = listOf("com.k2fsa.sherpa.onnx.tts.engine"),
      tag = "11–103 Speakers",
      description = "Official prebuilt offline TTS engine APKs bundling Kokoro, Piper, and Matcha neural voices from k2-fsa.",
      links = listOf(
        VoiceProviderLink("Official APKs", "https://k2-fsa.github.io/sherpa/onnx/tts/apk-engine.html")
      )
    ),
    FreeVoiceEngineProvider(
      id = "google_tts",
      name = "Google Speech Services",
      packageNames = listOf("com.google.android.tts"),
      tag = "Free • 40+ Languages",
      description = "Fast, natural voices with downloadable offline voice packs per language via Android's built-in voice installer.",
      links = listOf(
        VoiceProviderLink("Play Store", "https://play.google.com/store/apps/details?id=com.google.android.tts")
      )
    ),
    FreeVoiceEngineProvider(
      id = "rhvoice",
      name = "RHVoice",
      packageNames = listOf("com.github.olga_yakovleva.rhvoice.android"),
      tag = "Open Source • Lightweight",
      description = "Free offline multi-voice engine with small downloadable voice packs and responsive low-latency speech.",
      links = listOf(
        VoiceProviderLink("Play Store", "https://play.google.com/store/apps/details?id=com.github.olga_yakovleva.rhvoice.android"),
        VoiceProviderLink("F-Droid", "https://f-droid.org/packages/com.github.olga_yakovleva.rhvoice.android/")
      )
    ),
    FreeVoiceEngineProvider(
      id = "espeak_ng",
      name = "eSpeak NG",
      packageNames = listOf("com.redzoc.ramees.tts.espeak", "com.reecedunn.espeak"),
      tag = "Tiny • 100+ Languages",
      description = "Ultra-lightweight offline speech engine covering over 100 languages with instant playback.",
      links = listOf(
        VoiceProviderLink("Play Store", "https://play.google.com/store/apps/details?id=com.redzoc.ramees.tts.espeak")
      )
    )
  )

  val CUSTOM_SERVER_PRESETS: List<CustomTtsPreset> = listOf(
    CustomTtsPreset(
      id = "kokoro",
      label = "Kokoro-FastAPI",
      subtitle = "Free neural multi-voice",
      defaultEndpoint = "http://127.0.0.1:8880/v1/audio/speech",
      defaultModel = "kokoro",
      defaultVoicesCsv = "af_heart,am_adam,af_bella,am_michael,bf_emma,bm_george"
    ),
    CustomTtsPreset(
      id = "piper",
      label = "OpenedAI / Piper",
      subtitle = "Fast local Piper server",
      defaultEndpoint = "http://127.0.0.1:8000/v1/audio/speech",
      defaultModel = "tts-1",
      defaultVoicesCsv = "alloy,echo,fable,onyx,nova,shimmer"
    ),
    CustomTtsPreset(
      id = "alltalk",
      label = "AllTalk TTS",
      subtitle = "Coqui / XTTS / VITS",
      defaultEndpoint = "http://127.0.0.1:7851/v1/audio/speech",
      defaultModel = "tts-1",
      defaultVoicesCsv = "female_01.wav,male_01.wav,female_02.wav,male_02.wav"
    )
  )

  fun findInstalledPackage(
    provider: FreeVoiceEngineProvider,
    installedEngines: List<InstalledTtsEngine>
  ): String? {
    val installedSet = installedEngines.map { it.packageName }.toSet()
    return provider.packageNames.firstOrNull { it in installedSet }
  }

  fun openExternalUrl(context: Context, url: String): Boolean {
    val trimmed = url.trim()
    if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return false
    return try {
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      true
    } catch (_: Exception) {
      false
    }
  }
}
