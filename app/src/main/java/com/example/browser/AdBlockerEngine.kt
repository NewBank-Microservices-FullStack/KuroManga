package com.example.browser

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URI

/**
 * Ad & tracker blocker for the built-in KuroManga Web Browser.
 * Blocks ad networks, pop-unders, crypto miners, and redirect trackers
 * common on free comic websites while leaving chapter images untouched.
 */
object AdBlockerEngine {

  private val blockedDomains = setOf(
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "googletagservices.com",
    "adservice.google.com",
    "adsystem.com",
    "amazon-adsystem.com",
    "adsterra.com",
    "adsterratools.com",
    "highperformanceformat.com",
    "topcreativeformat.com",
    "popads.net",
    "popcash.net",
    "propellerads.com",
    "propu.sh",
    "monetag.com",
    "hilltopads.net",
    "exoclick.com",
    "exosrv.com",
    "realsrv.com",
    "juicyads.com",
    "tsyndicate.com",
    "taboola.com",
    "outbrain.com",
    "mgid.com",
    "adskeeper.com",
    "adskeeper.co.uk",
    "clickadu.com",
    "admaven.com",
    "dolohen.com",
    "onclkds.com",
    "bidvertiser.com",
    "revcontent.com",
    "trafficjunky.net",
    "trafficfactory.biz",
    "scorecardresearch.com",
    "quantserve.com",
    "criteo.com",
    "criteo.net",
    "rubiconproject.com",
    "pubmatic.com",
    "openx.net",
    "casalemedia.com",
    "adnxs.com",
    "smartadserver.com",
    "adsafeprotected.com",
    "moatads.com",
    "yandex.ru",
    "mc.yandex.ru",
    "ad-maven.com",
    "acscdn.com",
    "a-ads.com",
    "coinzilla.com",
    "bitmedia.io",
    "pushwoosh.com",
    "onesignal.com",
    "izooto.com",
    "sharethis.com",
    "addthis.com",
    "disqusads.com"
  )

  private val blockedKeywords = listOf(
    "/ads/",
    "/adserver",
    "/popunder",
    "/popup.",
    "pagead2.",
    "prebid",
    "ad_banner",
    "banner_ad",
    "adsense",
    "adsby",
    "track.php",
    "clicktrack"
  )

  fun isBlockedUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()

    // Never block Cloudflare Turnstile challenges, comic APIs, or chapter image CDNs
    if (lower.contains("challenges.cloudflare.com") ||
      lower.contains("api.mangadex.org") ||
      lower.contains("mangadex.network") ||
      lower.contains("cdn.asurascans.com") ||
      lower.contains("api.asurascans.com") ||
      lower.contains("asurascans.com/api/") ||
      lower.contains("asurascans.com/asura-images/") ||
      lower.contains("asurascans.com/_astro/") ||
      lower.contains("uploads.mangadex.org") ||
      lower.contains("anime-planet.com") ||
      lower.contains("readdetectiveconan.com") ||
      lower.contains("mangapill.com") ||
      lower.contains("lowee.us") ||
      lower.contains("lastation.us") ||
      lower.contains("planeptune.us")
    ) {
      return false
    }

    val host = try {
      URI(lower).host ?: ""
    } catch (_: Exception) {
      ""
    }

    if (host.isNotEmpty()) {
      for (domain in blockedDomains) {
        if (host == domain || host.endsWith(".$domain")) {
          return true
        }
      }
    }

    for (kw in blockedKeywords) {
      if (lower.contains(kw)) {
        return true
      }
    }

    return false
  }

  fun emptyResponse(): WebResourceResponse {
    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
  }

  /**
   * Injects lightweight CSS to collapse leftover empty ad containers & sticky overlays
   * without affecting comic panel images.
   */
  const val CLEANUP_AD_CSS_JS = """
    (function() {
      if (document.getElementById('kuromanga-adblock-style')) return;
      var style = document.createElement('style');
      style.id = 'kuromanga-adblock-style';
      style.innerHTML = `
        ins.adsbygoogle,
        [id^="div-gpt-ad"],
        [class*="ad-banner"],
        [class*="adsbox"],
        [class*="ad-container"],
        [class*="popup-overlay"],
        [id*="popup-ad"],
        iframe[src*="ads"],
        iframe[src*="doubleclick"] {
          display: none !important;
          height: 0 !important;
          width: 0 !important;
          visibility: hidden !important;
        }
      `;
      document.head.appendChild(style);
    })();
  """

  /**
   * Extracts real comic/manga chapter page images directly from any loaded webpage DOM.
   * Returns a JSON object { title: String, pages: [String] }.
   */
  const val EXTRACT_CHAPTER_IMAGES_JS = """
    (function() {
      var urls = [];
      var seen = {};
      var selectors = [
        'img.js-page',
        '.reading-content img',
        '#readerarea img',
        '.chapter-content img',
        '.container-chapter-reader img',
        'section img',
        'main img',
        'article img',
        'img'
      ];
      var imgs = [];
      for (var s = 0; s < selectors.length; s++) {
        var found = document.querySelectorAll(selectors[s]);
        if (found && found.length >= 2) {
          imgs = found;
          break;
        }
      }
      if (imgs.length === 0) {
        imgs = document.querySelectorAll('img');
      }
      for (var i = 0; i < imgs.length; i++) {
        var img = imgs[i];
        var src = img.getAttribute('data-src') ||
                  img.getAttribute('data-lazy-src') ||
                  img.getAttribute('data-original') ||
                  img.getAttribute('data-cfsrc') || '';
        if (!src && img.parentElement && img.parentElement.tagName === 'PICTURE') {
          var sourceEl = img.parentElement.querySelector('source');
          if (sourceEl) {
            var ss = sourceEl.getAttribute('srcset') || sourceEl.getAttribute('data-srcset') || '';
            src = ss.split(',')[0].trim().split(' ')[0];
          }
        }
        if (!src) {
          src = img.currentSrc || img.getAttribute('src') || '';
        }
        src = src.trim();
        if (!src || src.indexOf('data:') === 0) continue;
        var lower = src.toLowerCase();
        if (lower.indexOf('logo') !== -1 ||
            lower.indexOf('avatar') !== -1 ||
            lower.indexOf('icon') !== -1 ||
            lower.indexOf('discord') !== -1 ||
            lower.indexOf('paypal') !== -1 ||
            lower.indexOf('ko-fi') !== -1 ||
            lower.indexOf('patreon') !== -1 ||
            lower.indexOf('spinner') !== -1 ||
            lower.indexOf('blank.gif') !== -1 ||
            lower.endsWith('.svg')) continue;
        // Filter out tiny UI icons if rendered size is known
        if (img.naturalWidth > 0 && img.naturalWidth < 180) continue;
        if (img.naturalHeight > 0 && img.naturalHeight < 180) continue;
        if (src.indexOf('//') === 0) src = window.location.protocol + src;
        else if (src.indexOf('/') === 0) src = window.location.origin + src;
        if (!seen[src]) {
          seen[src] = true;
          urls.push(src);
        }
      }
      return JSON.stringify({
        title: document.title || 'Web Chapter',
        url: window.location.href,
        pages: urls
      });
    })();
  """
}
