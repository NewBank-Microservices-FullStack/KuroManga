package com.example.data.remote

import com.example.data.local.MangaEntity
import com.example.data.model.OnlineSource
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared JavaScript extraction scripts and JSON-to-MangaEntity mappers used by both the
 * background Chromium scraper and the interactive Source Verification Popup.
 */
object SourceExtractionScripts {

  const val CLOUDFLARE_CHALLENGE_CHECK_JS = """
    (function() {
      try {
        var t = (document.title || '').toLowerCase();
        if (t.indexOf('just a moment') !== -1 ||
            t.indexOf('attention required') !== -1 ||
            t.indexOf('checking your browser') !== -1 ||
            t.indexOf('one more step') !== -1 ||
            t.indexOf('ddos-guard') !== -1 ||
            t.indexOf('security check') !== -1 ||
            t.indexOf('access denied') !== -1) return 'true';
        if (document.querySelector('#challenge-running, #challenge-form, .cf-browser-verification, #cf-challenge-running, .cf-turnstile, iframe[src*="challenges.cloudflare.com"], input[name="cf-turnstile-response"]')) return 'true';
        var bodyTxt = ((document.body && document.body.innerText) || '').toLowerCase();
        if (bodyTxt.length < 900 && (
            bodyTxt.indexOf('verify you are human') !== -1 ||
            bodyTxt.indexOf('checking if the site connection is secure') !== -1 ||
            bodyTxt.indexOf('enable javascript and cookies to continue') !== -1 ||
            bodyTxt.indexOf('please stand by, while we are checking your browser') !== -1)) return 'true';
        return 'false';
      } catch (e) {
        return 'false';
      }
    })();
  """

  const val PAGE_DIAGNOSTIC_JS = """
    (function() {
      try {
        var links = document.querySelectorAll('a[href]');
        var imgs = document.querySelectorAll('img');
        var samples = [];
        for (var i = 0; i < links.length && samples.length < 4; i++) {
          var h = (links[i].getAttribute('href') || '').trim();
          if (h && h !== '#' && h !== '/' && h.indexOf('javascript:') !== 0) {
            samples.push(h.slice(0, 60));
          }
        }
        var bodyTxt = (document.body && document.body.innerText) || '';
        return JSON.stringify({
          title: (document.title || '').trim(),
          url: window.location.href || '',
          links: links.length,
          imgs: imgs.length,
          textLen: bodyTxt.trim().length,
          sample: samples.join(', ')
        });
      } catch (e) {
        return JSON.stringify({ title: '', url: '', links: 0, imgs: 0, textLen: 0, sample: '' });
      }
    })();
  """

  const val PAGE_HTML_SNAPSHOT_JS = """
    (function() {
      try {
        var html = (document.documentElement && document.documentElement.outerHTML) || '';
        return html.length > 650000 ? html.slice(0, 650000) : html;
      } catch (e) {
        return '';
      }
    })();
  """

  /**
   * Reusable visual-card fallback: walks rendered portrait-like <img> elements outside
   * header/nav/footer and climbs to their enclosing or sibling comic link.
   */
  private const val GENERIC_PORTRAIT_CARD_HELPER = """
    function appendGenericPortraitCards(out, seen, addEntry, maxCount) {
      var imgs = document.querySelectorAll('img');
      for (var k = 0; k < imgs.length && out.length < maxCount; k++) {
        var im = imgs[k];
        if (im.closest && im.closest('header, nav, footer, aside')) continue;
        var rect = im.getBoundingClientRect ? im.getBoundingClientRect() : null;
        var attrW = parseInt(im.getAttribute('width') || '0', 10) || 0;
        var attrH = parseInt(im.getAttribute('height') || '0', 10) || 0;
        var w = (rect && rect.width >= 48) ? rect.width : (im.naturalWidth || attrW || 0);
        var h = (rect && rect.height >= 64) ? rect.height : (im.naturalHeight || attrH || 0);
        if (w < 48 || h < 64) continue;
        if (h > 0 && (w / h) > 1.35) continue;
        var src = im.getAttribute('data-src') || im.getAttribute('data-lazy-src') || im.getAttribute('data-original') || im.currentSrc || im.getAttribute('src') || '';
        if (!src || src.indexOf('data:') === 0 || /logo|avatar|icon|emoji|spinner|banner|blank\.gif|\.svg/i.test(src)) continue;
        var anchor = im.closest ? im.closest('a[href]') : null;
        var box = im.parentElement;
        if (!anchor && box) {
          for (var d = 0; d < 3 && box && !anchor; d++) {
            anchor = box.querySelector('a[href]');
            box = box.parentElement;
          }
        }
        if (!anchor) continue;
        var href = anchor.getAttribute('href') || '';
        var card = anchor.closest ? (anchor.closest('article, li, [class*="card"], [class*="item"], [class*="grid"] > div') || anchor.parentElement) : anchor.parentElement;
        var title = anchor.getAttribute('title') || (im.getAttribute('alt') || '') || '';
        if (title.trim().length < 2 && card) {
          var hd = card.querySelector('h1, h2, h3, h4, h5, .title, .post-title, .tt, span.font-bold, span.font-semibold, p');
          if (hd) title = hd.textContent || '';
        }
        if (title.trim().length < 2) title = anchor.textContent || '';
        title = title.replace(/cover image/i, '').replace(/poster/i, '').trim();
        addEntry(href, title, src);
      }
    }
  """

  const val ASURA_CATALOG_EXTRACT_JS = """
    (function() {
      try {
        var out = [];
        var seenIdx = {};
        var wideCoverByIdx = {};
        var origin = window.location.origin;
        var badTitles = {'ongoing':1,'completed':1,'hiatus':1,'dropped':1,'manhwa':1,'manga':1,'manhua':1,'comic':1,'comics':1,'novel':1,'novels':1,'browse':1,'new':1,'hot':1,'top':1,'series':1,'bookmarks':1,'home':1,'login':1,'register':1,'recruitment':1,'asura':1,'asura scans':1,'coming soon':1};
        var badHref = /\/(chapter|chapter-|novels?|genre|tag|author|artist|login|register|account|dmca|privacy|terms|contact|bookmark|bookmarks|recruitment|random|search|browse)(\/|$|\?)/i;
        var numericChapterHref = /\/comics\/[^\/]+\/\d+(?:\.\d+)?(?:\/|$)/i;
        function cleanTitle(raw) {
          return (raw || '').replace(/\s+/g, ' ').trim();
        }
        function isGoodTitle(t) {
          var low = t.toLowerCase();
          return t.length >= 2 && t.length <= 140 && !badTitles[low] && low.indexOf('chapter') !== 0 && !/^\d+(\.\d+)?$/.test(t) && !/\bago$/i.test(low);
        }
        function normalizeCover(cover) {
          if (!cover) return '';
          cover = String(cover).trim().replace(/\\\//g, '/');
          if (!cover || cover.indexOf('data:') === 0) return '';
          if (cover.indexOf('/_next/image') !== -1) {
            var um = cover.match(/[?&]url=([^&]+)/i);
            if (um) {
              try { cover = decodeURIComponent(um[1]); } catch (e) {}
            }
          }
          if (cover.indexOf('//') === 0) return 'https:' + cover;
          if (cover.indexOf('/asura-images/') === 0) return 'https://cdn.asurascans.com' + cover;
          if (cover.indexOf('asura-images/') === 0) return 'https://cdn.asurascans.com/' + cover;
          if (cover.indexOf('/') === 0) return origin + cover;
          return cover;
        }
        function addEntry(href, title, cover, isWideCover) {
          if (!href || href === '#' || href.indexOf('javascript:') === 0 || badHref.test(href)) return;
          var abs = href.indexOf('http') === 0 ? href : (origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].split('#')[0].replace(/\/+$/, '');
          if (norm === origin || /\/(series|manga|comics?|novels?)$/.test(norm) || numericChapterHref.test(norm)) return;
          var normCover = normalizeCover(cover);
          if (Object.prototype.hasOwnProperty.call(seenIdx, norm)) {
            var existingIdx = seenIdx[norm];
            if (normCover) {
              if (!out[existingIdx].cover) {
                out[existingIdx].cover = normCover;
                if (isWideCover) wideCoverByIdx[existingIdx] = true;
              } else if (!isWideCover && wideCoverByIdx[existingIdx]) {
                out[existingIdx].cover = normCover;
                wideCoverByIdx[existingIdx] = false;
              }
            }
            return;
          }
          var t = cleanTitle(title);
          if (!isGoodTitle(t)) return;
          var newIdx = out.length;
          seenIdx[norm] = newIdx;
          if (isWideCover) wideCoverByIdx[newIdx] = true;
          out.push({ title: t, url: norm, cover: normCover });
        }
        function unwrapAstro(v) {
          if (!Array.isArray(v) || v.length !== 2 || typeof v[0] !== 'number') return v;
          var tag = v[0], val = v[1];
          if (tag === 0) {
            if (val && typeof val === 'object' && !Array.isArray(val)) {
              var o = {};
              var ks = Object.keys(val);
              for (var i = 0; i < ks.length; i++) o[ks[i]] = unwrapAstro(val[ks[i]]);
              return o;
            }
            return val;
          }
          if (tag === 1 && Array.isArray(val)) {
            var a = [];
            for (var j = 0; j < val.length; j++) a.push(unwrapAstro(val[j]));
            return a;
          }
          return val;
        }
        var MAX_ITEMS = 120;
        function collectLinks(nodeList, skipAside) {
          for (var i = 0; i < nodeList.length && out.length < MAX_ITEMS; i++) {
            var a = nodeList[i];
            if (a.closest) {
              if (a.closest('header, nav, footer')) continue;
              if (skipAside && a.closest('aside, .sidebar')) continue;
            }
            var href = a.getAttribute('href') || '';
            if (!href || href.indexOf('/chapter/') !== -1 || href.indexOf('/novels/') !== -1 || numericChapterHref.test(href)) continue;
            var container = a.closest ? (a.closest('article, div') || a.parentElement || a) : a;
            var outer = container.parentElement || container;
            var img = a.querySelector('img') || container.querySelector('img') || outer.querySelector('img');
            var cover = img ? (img.getAttribute('data-src') || img.currentSrc || img.getAttribute('src') || '') : '';
            var isWide = false;
            if (img) {
              var nw = img.naturalWidth || 0, nh = img.naturalHeight || 0;
              if (nw > 0 && nh > 0 && (nw / nh) > 1.45) isWide = true;
              else {
                var rr = img.getBoundingClientRect ? img.getBoundingClientRect() : null;
                if (rr && rr.width >= 80 && rr.height >= 40 && (rr.width / rr.height) > 1.45) isWide = true;
              }
            }
            var title = '';
            var candidates = a.querySelectorAll('span.font-bold, span.font-semibold, span.font-medium, h1, h2, h3, h4, p, span');
            for (var c = 0; c < candidates.length; c++) {
              var txt = cleanTitle(candidates[c].textContent);
              if (isGoodTitle(txt)) { title = txt; break; }
            }
            if (!title && img) title = cleanTitle(img.getAttribute('alt'));
            if (!title) title = cleanTitle(a.textContent);
            if (!title && outer) {
              var sib = outer.querySelector('span.font-bold, h2, h3, h4');
              if (sib) title = cleanTitle(sib.textContent);
            }
            addEntry(href, title, cover, isWide);
          }
        }
        collectLinks(document.querySelectorAll('main a[href*="comics/"], main a[href*="series/"], [class*="grid"] a[href*="comics/"], [class*="grid"] a[href*="series/"]'), true);
        collectLinks(document.querySelectorAll('a[href*="comics/"], a[href*="series/"]'), false);
        var islands = document.querySelectorAll('astro-island[props]');
        function scanAstroNode(node, depth) {
          if (!node || depth > 7 || out.length >= MAX_ITEMS) return;
          if (Array.isArray(node)) {
            for (var i = 0; i < node.length && out.length < MAX_ITEMS; i++) scanAstroNode(node[i], depth + 1);
            return;
          }
          if (typeof node === 'object') {
            var slug = typeof node.slug === 'string' ? node.slug.trim() : '';
            var title = node.title || node.name || '';
            var typeStr = String(node.type || node.comic_type || node.series_type || node.kind || '').toLowerCase();
            if (slug && typeof title === 'string' && slug.length >= 2 && slug.indexOf('chapter') === -1 && typeStr.indexOf('novel') === -1) {
              var cov = node.cover_url || node.coverUrl || node.cover || node.cover_image || node.thumb || node.thumbnail || node.poster || '';
              if (typeof cov !== 'string') cov = '';
              if (cov || node.status || node.chapters_count !== undefined || node.rating !== undefined || node.latest_chapter !== undefined) {
                addEntry('/comics/' + slug.replace(/^\/+|\/+$/g, ''), title, cov);
              }
            }
            var ks = Object.keys(node);
            for (var k = 0; k < ks.length && out.length < MAX_ITEMS; k++) {
              scanAstroNode(node[ks[k]], depth + 1);
            }
          }
        }
        for (var ii = 0; ii < islands.length && out.length < MAX_ITEMS; ii++) {
          try {
            var rawProps = islands[ii].getAttribute('props');
            if (!rawProps) continue;
            var parsedProps = JSON.parse(rawProps);
            var unwrapped = unwrapAstro([0, parsedProps]);
            scanAstroNode(unwrapped, 0);
          } catch (ae) {}
        }
        var scripts = document.querySelectorAll('script');
        for (var s = 0; s < scripts.length && out.length < MAX_ITEMS; s++) {
          var sc = scripts[s].textContent || '';
          if ((sc.indexOf('__next_f') === -1 && sc.indexOf('asura-images') === -1) || sc.indexOf('slug') === -1) continue;
          var cleaned = sc.replace(/\\"/g, '"').replace(/\\\//g, '/')
            .replace(/"genres"\s*:\s*\[[^\]]*\]/g, '')
            .replace(/"status"\s*:\s*\{[^}]*\}/g, '');
          var slugRe = /"slug"\s*:\s*"([a-z0-9][a-z0-9-]{3,})"/g;
          var nameRe = /"(?:name|title)"\s*:\s*"([^"\\]{2,120})"/g;
          var m;
          while ((m = slugRe.exec(cleaned)) !== null && out.length < MAX_ITEMS) {
            var slug = m[1];
            if (slug.indexOf('chapter') !== -1 || slug.indexOf('novel') !== -1) continue;
            var wStart = Math.max(0, m.index - 600);
            var wEnd = Math.min(cleaned.length, m.index + 600);
            var win = cleaned.slice(wStart, wEnd);
            if (/"(?:type|series_type|comic_type)"\s*:\s*"[^"]*novel/i.test(win)) continue;
            var relSlug = m.index - wStart;
            nameRe.lastIndex = 0;
            var bestName = '';
            var bestDist = 99999;
            var nm;
            while ((nm = nameRe.exec(win)) !== null) {
              var cand = cleanTitle(nm[1]);
              if (!isGoodTitle(cand) || cand.toLowerCase() === slug.toLowerCase()) continue;
              var dist = Math.abs(nm.index - relSlug);
              if (dist < bestDist) {
                bestDist = dist;
                bestName = cand;
              }
            }
            if (!bestName) {
              bestName = slug.replace(/-[0-9a-f]{6,10}$/i, '').replace(/-/g, ' ');
            }
            var covM = win.match(/(?:https:\/\/[^"'\s\\<>]+)?\/(?:asura-images|storage\/media)\/[^"'\s\\<>]+/);
            if (isGoodTitle(bestName)) {
              addEntry('/comics/' + slug, bestName, covM ? covM[0] : '');
            }
          }
        }
        if (out.length < 3) {
          $GENERIC_PORTRAIT_CARD_HELPER
          appendGenericPortraitCards(out, seenIdx, addEntry, 48);
        }
        return JSON.stringify(out);
      } catch (e) {
        return '[]';
      }
    })();
  """

  const val MELON_CATALOG_EXTRACT_JS = """
    (function() {
      try {
        var out = [];
        var seen = {};
        var origin = window.location.origin;
        var badHref = /\/(chapter|genre|tag|author|artist|login|register|account|dmca|privacy|terms|contact|bookmark|page|search|wp-admin|wp-login|feed|category|random)(\/|$|\?)/i;
        var goodPath = /\/(manga|series|comics?|titles?|manhwa|webtoon|read|work|book)\//i;
        var badTitles = {'home':1,'manga':1,'comics':1,'comic':1,'series':1,'manhwa':1,'manhua':1,'latest':1,'popular':1,'bookmarks':1,'login':1,'register':1,'search':1,'all':1,'new':1,'hot':1,'ongoing':1,'completed':1};
        function addEntry(href, title, cover) {
          if (!href || href === '#' || href.indexOf('javascript:') === 0 || badHref.test(href)) return;
          var abs = href.indexOf('http') === 0 ? href : (origin + (href.indexOf('/') === 0 ? href : '/' + href));
          if (abs.indexOf(origin) !== 0 && !/mangamelon/i.test(abs)) return;
          var norm = abs.split('?')[0].split('#')[0].replace(/\/+$/, '');
          if (norm === origin || /\/(manga|series|comics?|titles?|manhwa|webtoon|read|work|book)$/.test(norm) || seen[norm]) return;
          var cleanTitle = (title || '').replace(/\s+/g, ' ').trim();
          if (cleanTitle.length < 2) {
            var seg = norm.split('/').pop() || '';
            cleanTitle = seg.replace(/[-_]+/g, ' ').trim();
          }
          if (cleanTitle.length < 2 || cleanTitle.length > 140 || /^chapter\s*\d+/i.test(cleanTitle) || badTitles[cleanTitle.toLowerCase()]) return;
          if (cover && cover.indexOf('//') === 0) cover = 'https:' + cover;
          else if (cover && cover.indexOf('/') === 0) cover = origin + cover;
          if (cover && (cover.indexOf('data:') === 0 || /logo|avatar|icon|spinner|blank\.gif|\.svg/i.test(cover))) cover = '';
          seen[norm] = true;
          out.push({ title: cleanTitle, url: norm, cover: cover || '' });
        }
        var MAX_ITEMS = 100;
        var cards = document.querySelectorAll('.page-item-detail, .c-tabs-item__content, .bsx, .manga-item, .listupd .bs, .utao, .luf, article');
        for (var i = 0; i < cards.length && out.length < MAX_ITEMS; i++) {
          var c = cards[i];
          if (c.closest && c.closest('header, nav, footer, aside, .sidebar, .widget')) continue;
          var a = c.querySelector('a[href*="/manga/"], a[href*="/series/"], a[href*="/comic"], a[href*="/title/"], a[href*="/manhwa/"], a[href*="/read/"], a[href*="/work/"], a[href]');
          if (!a) continue;
          var img = c.querySelector('img');
          var cover = img ? (img.getAttribute('data-src') || img.getAttribute('data-lazy-src') || img.getAttribute('data-original') || img.currentSrc || img.getAttribute('src') || '') : '';
          var tEl = c.querySelector('h3, h4, h2, .post-title, .tt, .title, .series');
          var t = a.getAttribute('title') || (tEl ? tEl.textContent : '') || (img ? img.getAttribute('alt') : '') || a.textContent || '';
          addEntry(a.getAttribute('href'), t, cover);
        }
        var allLinks = document.querySelectorAll('a[href]');
        for (var j = 0; j < allLinks.length && out.length < MAX_ITEMS; j++) {
          var lnk = allLinks[j];
          if (lnk.closest && lnk.closest('header, nav, footer, aside, .sidebar, .widget')) continue;
          var href = lnk.getAttribute('href') || '';
          if (!goodPath.test(href)) continue;
          var im = lnk.querySelector('img');
          var cov = im ? (im.getAttribute('data-src') || im.getAttribute('data-lazy-src') || im.currentSrc || im.getAttribute('src') || '') : '';
          var innerT = lnk.querySelector('h2, h3, h4, .title, span, p');
          var tt = lnk.getAttribute('title') || (innerT ? innerT.textContent : lnk.textContent) || (im ? im.getAttribute('alt') : '');
          addEntry(href, tt, cov);
        }
        if (out.length < 3) {
          $GENERIC_PORTRAIT_CARD_HELPER
          appendGenericPortraitCards(out, seen, addEntry, 48);
        }
        return JSON.stringify(out);
      } catch (e) {
        return '[]';
      }
    })();
  """

  const val MANGADEX_CATALOG_EXTRACT_JS = """
    (function() {
      try {
        var links = document.querySelectorAll('a[href*="/title/"]');
        var out = [];
        var seen = {};
        for (var i = 0; i < links.length && out.length < 24; i++) {
          var a = links[i];
          var href = a.getAttribute('href') || '';
          var m = href.match(/\/title\/([0-9a-f-]{32,})/i);
          if (!m) continue;
          var id = m[1];
          if (seen[id]) continue;
          var card = a.closest ? (a.closest('.manga-card, [class*="manga-card"], div[class*="card"], div[class*="grid"] > div') || a.parentElement || a) : (a.parentElement || a);
          if (card && !card.querySelector('img') && card.parentElement) card = card.parentElement;
          var title = (a.textContent || '').replace(/\s+/g, ' ').trim();
          if (title.length < 2 && card) {
            var tEl = card.querySelector('a.title, .title, h6, h5, span.font-bold, span.font-semibold');
            if (tEl) title = (tEl.textContent || '').replace(/\s+/g, ' ').trim();
          }
          if (title.length < 2 && card) {
            var allCardLinks = card.querySelectorAll('a[href*="' + id + '"]');
            for (var k = 0; k < allCardLinks.length; k++) {
              var cand = (allCardLinks[k].textContent || '').replace(/\s+/g, ' ').trim();
              if (cand.length >= 2) { title = cand; break; }
            }
          }
          if (title.length < 2 && card) {
            var imAlt = card.querySelector('img');
            if (imAlt) title = (imAlt.getAttribute('alt') || '').replace(/cover image/i, '').trim();
          }
          if (title.length < 2) continue;
          var img = card ? card.querySelector('img') : null;
          var cover = img ? (img.currentSrc || img.getAttribute('src') || img.getAttribute('data-src') || '') : '';
          if (cover && cover.indexOf('data:') === 0) cover = '';
          seen[id] = true;
          out.push({ id: id, title: title, url: 'https://mangadex.org/title/' + id, cover: cover });
        }
        return JSON.stringify(out);
      } catch (e) {
        return '[]';
      }
    })();
  """

  const val ASURA_CHAPTERS_READY_JS = """
    (function() {
      try {
        if (document.querySelectorAll('a[href*="/chapter/"], a[href*="/chapter-"]').length >= 1) return 'true';
        var pm = (window.location.pathname || '').match(/\/(?:comics|series)\/([^\/]+)/i);
        if (pm) {
          var slug = pm[1].toLowerCase();
          var links = document.querySelectorAll('a[href]');
          var re = new RegExp('/comics/' + slug.replace(/[.*+?^$|()[\]\\{}]/g, '\\$&') + '/\\d+(?:\\.\\d+)?(?:\/|$)', 'i');
          for (var i = 0; i < links.length; i++) {
            var h = (links[i].getAttribute('href') || '').split('?')[0].split('#')[0];
            if (re.test(h)) return 'true';
          }
        }
        return 'false';
      } catch (e) {
        return 'false';
      }
    })();
  """

  const val ASURA_CHAPTERS_EXTRACT_JS = """
    (function() {
      try {
        var links = document.querySelectorAll('a[href]');
        var chapters = [];
        var seen = {};
        var pm = (window.location.pathname || '').match(/\/(?:comics|series)\/([^\/]+)/i);
        var currentSlug = pm ? pm[1].toLowerCase() : '';
        var escapedSlug = currentSlug.replace(/[.*+?^|()[\]\\{}]/g, '\\$&');
        var numericRe = currentSlug ? new RegExp('/comics/' + escapedSlug + '/\\d+(?:\\.\\d+)?(?:\/|$)', 'i') : null;
        for (var i = 0; i < links.length; i++) {
          var a = links[i];
          if (a.closest && a.closest('header, nav, footer, aside, .sidebar, .widget')) continue;
          var rawHref = a.getAttribute('href') || '';
          if (!rawHref || rawHref === '#' || rawHref.indexOf('javascript:') === 0) continue;
          var abs = '';
          try { abs = new URL(rawHref, window.location.href).href; } catch (e) { abs = a.href || rawHref; }
          if (!abs) continue;
          var norm = abs.split('?')[0].split('#')[0].replace(/\/+$/, '');
          var low = norm.toLowerCase();
          if (low.indexOf('/novels/') !== -1) continue;
          var isCh = low.indexOf('/chapter/') !== -1 || low.indexOf('/chapter-') !== -1 || (numericRe && numericRe.test(low));
          if (!isCh || seen[norm]) continue;
          seen[norm] = true;
          var txt = (a.textContent || '').replace(/\s+/g, ' ').trim();
          chapters.push({ title: txt, url: norm });
        }
        var synEl = document.querySelector('span.font-medium.text-sm, div.col-span-12 p, [class*="synopsis"], [class*="description"], .summary__content');
        var synopsis = synEl ? (synEl.textContent || '').replace(/\s+/g, ' ').trim() : '';
        var imgEl = document.querySelector('img[alt*="poster" i], img[src*="asura-images/covers"], img[src*="asura-images"], img[src*="storage/media"], .summary_image img');
        var cover = imgEl ? (imgEl.getAttribute('src') || imgEl.getAttribute('data-src') || '') : '';
        return JSON.stringify({ synopsis: synopsis, cover: cover, chapters: chapters });
      } catch (e) {
        return JSON.stringify({ synopsis: '', cover: '', chapters: [] });
      }
    })();
  """

  const val MELON_CHAPTERS_READY_JS = """
    (function() {
      try {
        if (window.__kuroMelonAjaxPending) return 'false';
        var sels = '.wp-manga-chapter a, li.wp-manga-chapter a, .listing-chapters_wrap a, #chapterlist a, .eplister a, ul.chapters a, .chapter-list a, .chapters-list a, [class*="chapter-list"] a, [class*="chapter_list"] a, a[href*="chapter"], a[href*="/ch-"], a[href*="/ch_"], a[href*="/ep-"], a[href*="/episode"]';
        var els = document.querySelectorAll(sels);
        var seen = {};
        var count = 0;
        for (var i = 0; i < els.length; i++) {
          var a = els[i];
          if (a.closest && a.closest('header, footer, aside, .sidebar, .related-manga, .widget')) continue;
          var h = (a.getAttribute('href') || '').split('#')[0].replace(/\/+$/, '');
          if (!h || seen[h]) continue;
          seen[h] = true;
          count++;
        }
        if (window.__kuroMelonAjaxCount && window.__kuroMelonAjaxCount > count) {
          count = window.__kuroMelonAjaxCount;
        }
        return count >= 2 ? 'true' : 'false';
      } catch (e) {
        return 'false';
      }
    })();
  """

  const val MELON_CHAPTERS_COUNT_JS = """
    (function() {
      try {
        if (window.__kuroMelonAjaxPending) return '0';
        var explicitEls = document.querySelectorAll('.wp-manga-chapter a, li.wp-manga-chapter a, .listing-chapters_wrap a, #chapterlist a, .eplister a, ul.chapters a, .chapter-list a, .chapters-list a, [class*="chapter-list"] a, [class*="chapter_list"] a');
        var els = explicitEls.length > 0 ? explicitEls : document.querySelectorAll('a[href*="chapter"], a[href*="/ch-"], a[href*="/ch_"], a[href*="/ep-"], a[href*="/episode"]');
        var seen = {};
        var count = 0;
        for (var i = 0; i < els.length; i++) {
          var a = els[i];
          if (a.closest && a.closest('header, footer, aside, .sidebar, .related-manga, .widget')) continue;
          var h = (a.getAttribute('href') || '').split('#')[0].replace(/\/+$/, '');
          if (!h || seen[h]) continue;
          seen[h] = true;
          count++;
        }
        if (window.__kuroMelonAjaxCount && window.__kuroMelonAjaxCount > count) {
          count = window.__kuroMelonAjaxCount;
        }
        return String(count);
      } catch (e) {
        return '0';
      }
    })();
  """

  const val MELON_CHAPTERS_PREPARE_JS = """
    (function() {
      try {
        var btns = document.querySelectorAll('.chapter-readmore, span.chapter-readmore, .c-chapter-readmore span, button, [role="button"], a[href="#"], a[href^="javascript:"]');
        var expandRe = /\b(show|load|view|see)\s+(all|more)\b|\ball\s+chapters?\b|\bmore\s+chapters?\b|\bolder\s+chapters?\b|\bexpand\b/i;
        for (var i = 0; i < btns.length; i++) {
          var b = btns[i];
          var txt = (b.textContent || '').replace(/\s+/g, ' ').trim();
          var isReadMoreCls = b.classList && b.classList.contains('chapter-readmore');
          if (isReadMoreCls || (txt.length > 0 && txt.length <= 42 && expandRe.test(txt))) {
            if (!b.__kuroClicked) {
              b.__kuroClicked = true;
              try { b.click(); } catch (err) {}
            }
          }
        }
        var currentList = document.querySelectorAll('.wp-manga-chapter a, #chapterlist a, .eplister a, .listing-chapters_wrap a, a[href*="/chapter"]');
        if (!window.__kuroMelonAjaxTried && currentList.length < 10) {
          window.__kuroMelonAjaxTried = true;
          window.__kuroMelonAjaxPending = true;
          var base = window.location.href.split('?')[0].split('#')[0].replace(/\/+$/, '');
          fetch(base + '/ajax/chapters/', {
            method: 'POST',
            headers: { 'X-Requested-With': 'XMLHttpRequest' },
            credentials: 'include'
          }).then(function(r) { return r.ok ? r.text() : ''; })
            .then(function(html) {
              if (html && html.indexOf('<a') !== -1) {
                window.__kuroMelonAjaxHtml = html;
                var matches = html.match(/<a\b[^>]+href=/gi);
                window.__kuroMelonAjaxCount = matches ? matches.length : 0;
              }
            }).catch(function() {})
            .then(function() { window.__kuroMelonAjaxPending = false; });
        }
        var scrollers = document.querySelectorAll('#chapterlist, .eplister, .listing-chapters_wrap, .chapter-list, .chapters-list, [class*="chapter-list"]');
        for (var s = 0; s < scrollers.length; s++) {
          if (scrollers[s].scrollHeight > scrollers[s].clientHeight) {
            scrollers[s].scrollTop = scrollers[s].scrollHeight;
          }
        }
        return 'ok';
      } catch (e) {
        window.__kuroMelonAjaxPending = false;
        return 'err';
      }
    })();
  """

  const val MELON_CHAPTERS_EXTRACT_JS = """
    (function() {
      try {
        var chapters = [];
        var seen = {};
        var origin = window.location.origin;
        var pagePath = (window.location.pathname || '/').replace(/\/+$/, '');
        var slug = (pagePath.split('/').filter(Boolean).pop() || '').toLowerCase();
        var badHref = /\/(genre|tag|author|artist|login|register|account|dmca|privacy|terms|contact|bookmark|comment|comments|wp-admin|wp-login|feed|category)(\/|$|\?)/i;
        var keepQueryRe = /(?:^|&)(?:id|chapter|chap|ch|ep|episode|slug|c|num)=[^&]+/i;
        function normalizeChapterHref(rawHref) {
          var abs = rawHref.indexOf('http') === 0 ? rawHref : (origin + (rawHref.indexOf('/') === 0 ? rawHref : '/' + rawHref));
          var noFrag = abs.split('#')[0];
          var qi = noFrag.indexOf('?');
          if (qi >= 0) {
            var p = noFrag.slice(0, qi).replace(/\/+$/, '');
            var q = noFrag.slice(qi + 1);
            return keepQueryRe.test(q) ? (p + '?' + q) : p;
          }
          return noFrag.replace(/\/+$/, '');
        }
        function addChapter(href, rawTitle) {
          if (!href || href === '#' || href.indexOf('javascript:') === 0 || badHref.test(href)) return;
          var norm = normalizeChapterHref(href);
          if (norm === origin || norm === (origin + pagePath) || seen[norm]) return;
          seen[norm] = true;
          var txt = (rawTitle || '').replace(/\s+/g, ' ').trim();
          chapters.push({ title: txt, url: norm });
        }
        function collectFromAnchors(nodeList, skipNavChrome, skipHeaderFooter) {
          for (var i = 0; i < nodeList.length; i++) {
            var a = nodeList[i];
            if (skipHeaderFooter && a.closest && a.closest('header, footer, aside, .sidebar, .related-manga, .widget')) continue;
            if (skipNavChrome && a.closest && a.closest('nav')) continue;
            var href = a.getAttribute('href') || '';
            var chEl = a.querySelector ? a.querySelector('.chapternum, .chapter-title, .ch-num') : null;
            var txt = chEl ? chEl.textContent : a.textContent;
            addChapter(href, txt);
          }
        }
        collectFromAnchors(document.querySelectorAll('.wp-manga-chapter a, li.wp-manga-chapter a, .listing-chapters_wrap a, #chapterlist a, .eplister a, ul.chapters a, .chapter-list a, .chapters-list a, [class*="chapter-list"] a, [class*="chapter_list"] a'), false, true);
        if (window.__kuroMelonAjaxHtml && typeof DOMParser !== 'undefined') {
          try {
            var ajaxDoc = new DOMParser().parseFromString(window.__kuroMelonAjaxHtml, 'text/html');
            collectFromAnchors(ajaxDoc.querySelectorAll('a[href]'), false, false);
          } catch (err) {}
        }
        collectFromAnchors(document.querySelectorAll('a[href*="chapter"], a[href*="/ch-"], a[href*="/ch_"], a[href*="/ep-"], a[href*="/episode"]'), true, true);
        if (chapters.length < 10) {
          // Also include chapter links inside <nav> if no container matched them yet
          collectFromAnchors(document.querySelectorAll('nav a[href*="/chapter"], nav a[href*="/ch-"]'), false, true);
        }
        if (chapters.length < 10 && pagePath.length > 2) {
          var allA = document.querySelectorAll('a[href]');
          for (var k = 0; k < allA.length; k++) {
            var el = allA[k];
            if (el.closest && el.closest('header, footer, aside, .sidebar, .related-manga, .widget')) continue;
            var h = el.getAttribute('href') || '';
            var normH = normalizeChapterHref(h);
            if (normH.indexOf(origin + pagePath + '/') === 0) {
              var tail = normH.slice((origin + pagePath + '/').length);
              if (tail && tail.indexOf('/') === -1 && /\d/.test(tail)) {
                addChapter(normH, el.textContent);
              }
            }
          }
          var opts = document.querySelectorAll('select option[value]');
          for (var o = 0; o < opts.length; o++) {
            var ov = opts[o].getAttribute('value') || '';
            if (/(chapter|ch[-_]|ep[-_]|episode)/i.test(ov) || (ov.indexOf(pagePath + '/') !== -1 && /\d/.test(ov))) {
              addChapter(ov, opts[o].textContent);
            }
          }
        }
        if (chapters.length < 10) {
          var scripts = document.querySelectorAll('script');
          for (var si = 0; si < scripts.length; si++) {
            var raw = (scripts[si].textContent || '').replace(/\\\//g, '/').replace(/\\"/g, '"');
            if (raw.indexOf('"chapters"') === -1) continue;
            var bm = raw.match(/"chapters"\s*:\s*\[[\s\S]*?\]/);
            if (!bm) continue;
            var objRe = /\{[^{}]{0,400}?"(?:url|href|link|slug)"\s*:\s*"([^"]+)"[^{}]{0,400}?\}/gi;
            var om;
            while ((om = objRe.exec(bm[0])) !== null) {
              var u = om[1];
              var tm = om[0].match(/"(?:title|name|chapter_title|label)"\s*:\s*"([^"]+)"/i);
              var nm = om[0].match(/"(?:chapter_number|number|chap)"\s*:\s*"?(\d+(?:\.\d+)?)"?/i);
              var lbl = tm ? tm[1] : (nm ? ('Chapter ' + nm[1]) : '');
              if (/^(https?:\/\/|\/)/i.test(u) && /(chapter|ch[-_]|ep[-_]|episode)/i.test(u)) {
                addChapter(u, lbl);
              } else if (/(chapter|ch[-_]|ep[-_])/i.test(u)) {
                addChapter((slug && u.toLowerCase().indexOf(slug) === -1) ? ('/manga/' + slug + '/' + u) : ('/chapter/' + u), lbl);
              }
            }
          }
        }
        var synEl = document.querySelector('.summary__content, .description-summary, .entry-content');
        var synopsis = synEl ? (synEl.textContent || '').replace(/\s+/g, ' ').trim() : '';
        var imgEl = document.querySelector('.summary_image img, .thumb img');
        var cover = imgEl ? (imgEl.getAttribute('data-src') || imgEl.getAttribute('src') || '') : '';
        return JSON.stringify({ synopsis: synopsis, cover: cover, chapters: chapters });
      } catch (e) {
        return JSON.stringify({ synopsis: '', cover: '', chapters: [] });
      }
    })();
  """

  const val CHAPTER_PAGES_READY_JS =
    "(function(){ return (document.querySelectorAll('.reading-content img, #readerarea img, .chapter-content img, div.w-full.mx-auto img, img.js-page, img[src*=\"storage/media\"], img[data-src*=\"http\"], section img[src*=\"http\"], img[alt*=\"page\" i], img[alt*=\"chapter\" i]').length >= 2) ? 'true' : 'false'; })();"

  const val ASURA_CHAPTER_PAGES_READY_JS = """
    (function() {
      try {
        var path = (window.location.pathname || '').toLowerCase();
        var isChapterPath = path.indexOf('/chapter/') !== -1 ||
          path.indexOf('/chapter-') !== -1 ||
          /\/comics\/[^\/]+\/\d+(?:\.\d+)?\/?$/.test(path);
        if (!isChapterPath) return 'false';
        var altImgs = document.querySelectorAll('img[alt*="chapter page" i], img[alt*="page " i]');
        if (altImgs && altImgs.length >= 2) return 'true';
        var islands = document.querySelectorAll('astro-island[props]');
        for (var ii = 0; ii < islands.length; ii++) {
          var p = (islands[ii].getAttribute('props') || '').toLowerCase();
          if ((p.indexOf('"pages"') !== -1 || p.indexOf('"chapter_pages"') !== -1 || p.indexOf('"images"') !== -1) &&
              (p.indexOf('asura-images') !== -1 || p.indexOf('storage/media') !== -1 || p.indexOf('.webp') !== -1 || p.indexOf('.jpg') !== -1)) {
            return 'true';
          }
        }
        if (Array.isArray(self.__next_f)) {
          var joined = '';
          for (var i = 0; i < self.__next_f.length; i++) {
            var item = self.__next_f[i];
            if (Array.isArray(item) && typeof item[1] === 'string') joined += item[1];
          }
          if (joined.indexOf('"pages":[') !== -1 && (joined.indexOf('asura-images') !== -1 || joined.indexOf('storage/media') !== -1)) return 'true';
        }
        var imgs = document.querySelectorAll('img');
        var count = 0;
        for (var j = 0; j < imgs.length; j++) {
          var im = imgs[j];
          if (im.closest && im.closest('a[href], header, nav, footer, aside, .sidebar, .widget')) continue;
          var alt = (im.getAttribute('alt') || '').toLowerCase();
          if (/\b(poster|cover|thumb|avatar|logo|icon|banner)\b/.test(alt)) continue;
          var src = (im.getAttribute('data-src') || im.getAttribute('data-lazy-src') || im.getAttribute('src') || im.currentSrc || '').toLowerCase();
          if ((src.indexOf('asura-images/chapters') !== -1 || src.indexOf('asura-images/') !== -1 || src.indexOf('/storage/media/') !== -1) &&
              src.indexOf('/covers/') === -1 && src.indexOf('/cover/') === -1 && src.indexOf('/thumbs/') === -1) {
            count++;
            if (count >= 2) return 'true';
          }
        }
        return 'false';
      } catch (e) {
        return 'false';
      }
    })();
  """

  const val ASURA_CHAPTER_PAGES_EXTRACT_JS = """
    (function() {
      try {
        var coverIds = {};
        var coverUrls = {};
        var path = (window.location.pathname || '').toLowerCase();
        function isChapterHref(h) {
          var low = (h || '').toLowerCase().split('?')[0].split('#')[0];
          return low.indexOf('/chapter/') !== -1 || low.indexOf('/chapter-') !== -1 || /\/comics\/[^\/]+\/\d+(?:\.\d+)?\/?$/.test(low);
        }
        function normalize(u) {
          if (!u) return '';
          u = String(u).trim().replace(/\\\//g, '/').replace(/&amp;/g, '&');
          if (!u || u.indexOf('data:') === 0 || u.indexOf('blob:') === 0 || u.indexOf('javascript:') === 0) return '';
          if (u.indexOf('/_next/image') !== -1) {
            var um = u.match(/[?&]url=([^&]+)/i);
            if (um) {
              try { u = decodeURIComponent(um[1]); } catch (e) {}
            }
          }
          if (u.indexOf('//') === 0) return 'https:' + u;
          if (u.indexOf('/asura-images/') === 0) return 'https://cdn.asurascans.com' + u;
          if (u.indexOf('asura-images/') === 0) return 'https://cdn.asurascans.com/' + u;
          if (u.indexOf('/') === 0) return window.location.origin + u;
          return u;
        }
        function mediaKey(u) {
          u = normalize(u);
          if (!u) return '';
          var m = u.match(/\/storage\/media\/(\d+)/i);
          if (m) return 'id:' + m[1];
          var cm = u.match(/\/asura-images\/(?:covers?|posters?|comics?)\/([^?#]+)/i);
          if (cm) return 'cov:' + cm[1].toLowerCase().replace(/-(?:thumb-small|thumb-large|thumbnail|thumb|optimized|small|medium|large)(?=\.[a-z0-9]+$)/i, '');
          return u.split('?')[0].split('#')[0].replace(/\/+$/, '').toLowerCase();
        }
        function recordCover(u) {
          if (!u || String(u).indexOf('data:') === 0) return;
          var k = mediaKey(u);
          if (k) coverUrls[k] = true;
          var m = String(u).match(/\/storage\/media\/(\d+)/i);
          if (m) coverIds[m[1]] = true;
        }
        var metas = document.querySelectorAll('meta[property="og:image"], meta[name="twitter:image"]');
        for (var mi = 0; mi < metas.length; mi++) recordCover(metas[mi].getAttribute('content') || '');
        var cardImgs = document.querySelectorAll('a[href*="/comics/"] img, a[href*="/series/"] img, a[href*="/novels/"] img');
        for (var ci = 0; ci < cardImgs.length; ci++) {
          var anc = cardImgs[ci].closest ? cardImgs[ci].closest('a[href]') : null;
          var ah = anc ? (anc.getAttribute('href') || '') : '';
          if (!isChapterHref(ah) || ah.toLowerCase().indexOf('/novels/') !== -1) {
            recordCover(cardImgs[ci].getAttribute('data-src') || cardImgs[ci].getAttribute('data-lazy-src') || cardImgs[ci].getAttribute('src') || cardImgs[ci].currentSrc || '');
          }
        }
        var allImgs = document.querySelectorAll('img');
        for (var ai = 0; ai < allImgs.length; ai++) {
          var aAlt = (allImgs[ai].getAttribute('alt') || '').toLowerCase();
          if (/\b(poster|cover|thumbnail|thumb|avatar|logo|icon|banner)\b/.test(aAlt) && !/\b(chapter\s*page|page\s*\d+|panel\s*\d+)\b/.test(aAlt)) {
            recordCover(allImgs[ai].getAttribute('data-src') || allImgs[ai].getAttribute('data-lazy-src') || allImgs[ai].getAttribute('src') || allImgs[ai].currentSrc || '');
          }
        }
        var globalJunk = /discord|paypal|ko-fi|patreon|adserver|spinner|blank\.gif|spacer\.|favicon|\.svg|recruitment|asura-plus|asuraplus|watermark/i;
        var pathJunk = /\/(covers?|posters?|thumbs?|thumbnails|avatars?|logos?|icons?|banners?)\/|\/asura-images\/(covers?|posters?|banners?)\//i;
        var fileJunk = /thumb|avatar|logo|icon|banner|poster|cover-|-cover\.|cover_|_cover|placeholder|default-cover|no-image/i;
        function isBad(u) {
          var low = u.toLowerCase();
          if (low.indexOf('http://') !== 0 && low.indexOf('https://') !== 0) return true;
          if (globalJunk.test(low)) return true;
          var noQ = low.split('?')[0].split('#')[0];
          if (pathJunk.test(noQ)) return true;
          var fileName = noQ.substring(noQ.lastIndexOf('/') + 1);
          if (fileName && fileJunk.test(fileName)) return true;
          var k = mediaKey(u);
          if (coverUrls[k]) return true;
          var m = u.match(/\/storage\/media\/(\d+)/i);
          if (m && coverIds[m[1]]) return true;
          return false;
        }
        function looksLikeImage(u) {
          var low = u.toLowerCase();
          return low.indexOf('/asura-images/chapters/') !== -1 || low.indexOf('/storage/media/') !== -1 || /\.(?:webp|jpe?g|png|avif)(?:$|[?#])/.test(low);
        }
        function readImg(im) {
          var raw = im.getAttribute('data-src') || im.getAttribute('data-lazy-src') || im.getAttribute('data-original') || im.getAttribute('data-cfsrc') || im.getAttribute('src') || im.currentSrc || '';
          if (!raw) {
            var ss = im.getAttribute('srcset') || '';
            if (ss) {
              var parts = ss.split(',');
              raw = (parts[parts.length - 1] || '').trim().split(' ')[0] || '';
            }
          }
          return normalize(raw);
        }
        var pages = [];
        var seen = {};
        function addPage(u) {
          u = normalize(u);
          if (!u || !looksLikeImage(u) || isBad(u) || seen[u]) return;
          seen[u] = true;
          pages.push(u);
        }
        function detectLocked() {
          var txt = ((document.body && document.body.innerText) || '').replace(/\s+/g, ' ').toLowerCase();
          if (!txt) return false;
          var phrases = [
            'this chapter is locked', 'unlock this chapter', 'early access chapter',
            'subscribe to asura plus', 'subscribe to asura+', 'asura plus members',
            'login to read this chapter', 'sign in to read this chapter',
            'sign in to unlock', 'premium chapter', 'available to read for free in',
            'public release in', 'unlock with coins', 'buy coins to unlock'
          ];
          for (var i = 0; i < phrases.length; i++) {
            if (txt.indexOf(phrases[i]) !== -1) return true;
          }
          return (txt.indexOf('asura plus') !== -1 || txt.indexOf('asura+') !== -1) &&
            (txt.indexOf('early access') !== -1 || txt.indexOf('unlock') !== -1);
        }
        var onChapter = isChapterHref(path);
        var seriesKeys = {'slug':1,'series_type':1,'series_status':1,'comic_type':1,'rating':1,'chapters':1,'chapters_count':1,'genres':1,'thumb':1,'thumbnail':1,'synopsis':1,'description':1};
        function extractFromArray(arr) {
          if (!Array.isArray(arr) || arr.length === 0) return null;
          var list = [], hasOrder = false;
          for (var qi = 0; qi < arr.length; qi++) {
            var it = arr[qi];
            if (typeof it === 'string') {
              var su = normalize(it);
              if (su && looksLikeImage(su) && !isBad(su)) list.push({ ord: qi, idx: qi, url: su });
            } else if (it && typeof it === 'object') {
              var ks = Object.keys(it);
              var hits = 0;
              for (var ki = 0; ki < ks.length; ki++) {
                if (seriesKeys[ks[ki].toLowerCase()]) hits++;
              }
              var rawU = it.url || it.image || it.image_url || it.imageUrl || it.src || it.file || it.path || '';
              if (hits >= 2 || (hits >= 1 && !rawU)) return null;
              var ou = normalize(rawU);
              if (!ou || !looksLikeImage(ou) || isBad(ou)) continue;
              var oRaw = (it.order !== undefined) ? it.order : ((it.page !== undefined) ? it.page : ((it.page_number !== undefined) ? it.page_number : it.pageNumber));
              var oNum = (oRaw !== undefined && oRaw !== null && !isNaN(Number(oRaw))) ? Number(oRaw) : null;
              if (oNum !== null) hasOrder = true;
              list.push({ ord: oNum !== null ? oNum : qi, idx: qi, url: ou });
            }
          }
          if (list.length === 0) return null;
          list.sort(function(a, b) { return (a.ord - b.ord) || (a.idx - b.idx); });
          return { list: list, hasOrder: hasOrder };
        }
        function unwrapAstro(v) {
          if (!Array.isArray(v) || v.length !== 2 || typeof v[0] !== 'number') return v;
          var tag = v[0], val = v[1];
          if (tag === 0) {
            if (val && typeof val === 'object' && !Array.isArray(val)) {
              var o = {};
              var ks = Object.keys(val);
              for (var i = 0; i < ks.length; i++) o[ks[i]] = unwrapAstro(val[ks[i]]);
              return o;
            }
            return val;
          }
          if (tag === 1 && Array.isArray(val)) {
            var a = [];
            for (var j = 0; j < val.length; j++) a.push(unwrapAstro(val[j]));
            return a;
          }
          return val;
        }
        // 1. Explicit "chapter page" / "page N" / "panel N" alt images
        if (onChapter) {
          var altEntries = [];
          for (var k = 0; k < allImgs.length; k++) {
            var im = allImgs[k];
            if (im.closest && im.closest('a[href], header, nav, footer, aside, .sidebar, .widget')) continue;
            var alt = (im.getAttribute('alt') || '').toLowerCase();
            if (!/\b(chapter\s*(?:\d+\s*[-:]?\s*)?page|page\s*\d+|panel\s*\d+)\b/.test(alt) || /\b(poster|cover|thumb|avatar|logo|icon|banner)\b/.test(alt)) continue;
            var u = readImg(im);
            if (!u || !looksLikeImage(u) || isBad(u)) continue;
            var nums = alt.match(/\d+/g);
            var ord = nums && nums.length ? parseInt(nums[nums.length - 1], 10) : k;
            altEntries.push({ ord: ord, idx: k, url: u });
          }
          if (altEntries.length >= 1) {
            altEntries.sort(function(a, b) { return (a.ord - b.ord) || (a.idx - b.idx); });
            for (var e = 0; e < altEntries.length; e++) addPage(altEntries[e].url);
          }
        }
        // 2. Astro <astro-island props="..."> typed-tuple payloads
        if (onChapter && pages.length === 0) {
          var pageKeys = {'pages':1,'chapter_pages':1,'chapterpages':1,'images':1,'page_list':1,'chapterimages':1,'media':1,'files':1};
          var covKeys = {'thumb':1,'thumbnail':1,'cover':1,'cover_url':1,'coverurl':1,'cover_image':1,'poster':1,'banner':1};
          var bestAstro = null;
          function collectAstroCovers(node, d) {
            if (!node || d > 8) return;
            if (Array.isArray(node)) { for (var i = 0; i < node.length; i++) collectAstroCovers(node[i], d + 1); return; }
            if (typeof node === 'object') {
              var ks = Object.keys(node);
              for (var i = 0; i < ks.length; i++) {
                var key = ks[i].toLowerCase();
                if (covKeys[key] && typeof node[ks[i]] === 'string') recordCover(node[ks[i]]);
                else collectAstroCovers(node[ks[i]], d + 1);
              }
            }
          }
          function findAstroPages(node, d) {
            if (!node || d > 8) return;
            if (Array.isArray(node)) { for (var i = 0; i < node.length; i++) findAstroPages(node[i], d + 1); return; }
            if (typeof node === 'object') {
              var ks = Object.keys(node);
              for (var i = 0; i < ks.length; i++) {
                var key = ks[i].toLowerCase();
                var val = node[ks[i]];
                if (pageKeys[key] && Array.isArray(val)) {
                  var res = extractFromArray(val);
                  if (res && (!bestAstro || (res.hasOrder && !bestAstro.hasOrder) || (res.hasOrder === bestAstro.hasOrder && res.list.length > bestAstro.list.length))) {
                    bestAstro = res;
                  }
                } else {
                  findAstroPages(val, d + 1);
                }
              }
            }
          }
          var islands = document.querySelectorAll('astro-island[props]');
          var decodedIslands = [];
          for (var ii = 0; ii < islands.length; ii++) {
            try {
              var rp = islands[ii].getAttribute('props');
              if (!rp) continue;
              var uo = unwrapAstro([0, JSON.parse(rp)]);
              decodedIslands.push(uo);
              collectAstroCovers(uo, 0);
            } catch (ae) {}
          }
          for (var di = 0; di < decodedIslands.length; di++) findAstroPages(decodedIslands[di], 0);
          if (bestAstro) {
            for (var bi = 0; bi < bestAstro.list.length; bi++) addPage(bestAstro.list[bi].url);
          }
        }
        // 3. Reassembled Next.js __next_f "pages" array
        if (onChapter && pages.length === 0 && Array.isArray(self.__next_f)) {
          var joined = '';
          for (var fi = 0; fi < self.__next_f.length; fi++) {
            var entry = self.__next_f[fi];
            if (Array.isArray(entry) && typeof entry[1] === 'string') joined += entry[1];
          }
          var thumbRe = /"(?:thumb|thumbnail|cover|cover_url|cover_image|poster|banner)"\s*:\s*"((?:https?:|\/\/|\/)[^"\\]+)"/gi;
          var tm;
          while ((tm = thumbRe.exec(joined)) !== null) recordCover(tm[1].replace(/\\\//g, '/'));
          var keyRe = /"(?:pages|chapter_pages|chapterPages|images|page_list)"\s*:\s*\[/gi;
          var km;
          var bestNext = null;
          while ((km = keyRe.exec(joined)) !== null) {
            var start = km.index + km[0].length - 1;
            var depth = 0, inStr = false, esc = false, end = -1;
            for (var p = start; p < joined.length && p < start + 400000; p++) {
              var ch = joined[p];
              if (inStr) {
                if (esc) esc = false;
                else if (ch === '\\') esc = true;
                else if (ch === '"') inStr = false;
              } else {
                if (ch === '"') inStr = true;
                else if (ch === '[') depth++;
                else if (ch === ']') { depth--; if (depth === 0) { end = p + 1; break; } }
              }
            }
            if (end === -1) continue;
            try {
              var parsed = extractFromArray(JSON.parse(joined.slice(start, end)));
              if (parsed && (!bestNext || (parsed.hasOrder && !bestNext.hasOrder) || (parsed.hasOrder === bestNext.hasOrder && parsed.list.length > bestNext.list.length))) {
                bestNext = parsed;
              }
            } catch (pe) {}
          }
          if (bestNext) {
            for (var ni = 0; ni < bestNext.list.length; ni++) addPage(bestNext.list[ni].url);
          }
        }
        // 4. Unlinked Asura CDN images outside chrome and anchors
        if (onChapter && pages.length === 0) {
          var unlinked = [];
          for (var ui = 0; ui < allImgs.length; ui++) {
            var uim = allImgs[ui];
            if (uim.closest && uim.closest('a[href], header, nav, footer, aside, .sidebar, .widget')) continue;
            var uAlt = (uim.getAttribute('alt') || '').toLowerCase();
            if (/\b(poster|cover|thumbnail|thumb|avatar|logo|icon|banner)\b/.test(uAlt)) continue;
            var uu = readImg(uim);
            if (!uu) continue;
            var ul = uu.toLowerCase();
            var isAsuraCdn = ul.indexOf('/asura-images/') !== -1 || ul.indexOf('cdn.asurascans.com') !== -1 || ul.indexOf('/storage/media/') !== -1;
            if (!isAsuraCdn || isBad(uu)) continue;
            unlinked.push(uu);
          }
          if (unlinked.length >= 2) {
            for (var x = 0; x < unlinked.length; x++) addPage(unlinked[x]);
          }
        }
        // 5. Reader-container fallback (unlinked images on the same dominant host)
        if (onChapter && pages.length === 0) {
          var containers = document.querySelectorAll('[class*="reader"], [id*="reader"], [class*="chapter-content"], [class*="chapter-pages"], [class*="reading-content"], div.w-full.mx-auto, main');
          var bestGroup = [];
          for (var rci = 0; rci < containers.length; rci++) {
            var cImgs = containers[rci].querySelectorAll('img');
            var byHost = {};
            for (var j = 0; j < cImgs.length; j++) {
              var cim = cImgs[j];
              if (cim.closest && cim.closest('a[href], header, nav, footer, aside, .sidebar, .widget')) continue;
              var cAlt = (cim.getAttribute('alt') || '').toLowerCase();
              if (/\b(poster|cover|thumbnail|thumb|avatar|logo|icon|banner)\b/.test(cAlt)) continue;
              var cu = readImg(cim);
              if (!cu || !looksLikeImage(cu) || isBad(cu)) continue;
              var host = '';
              try { host = new URL(cu).host.toLowerCase(); } catch (he) {}
              if (!host) continue;
              if (!byHost[host]) byHost[host] = [];
              byHost[host].push(cu);
            }
            var hosts = Object.keys(byHost);
            for (var hi = 0; hi < hosts.length; hi++) {
              if (byHost[hosts[hi]].length >= 2 && byHost[hosts[hi]].length > bestGroup.length) {
                bestGroup = byHost[hosts[hi]];
              }
            }
          }
          for (var gi = 0; gi < bestGroup.length; gi++) addPage(bestGroup[gi]);
        }
        return JSON.stringify({
          title: document.title || '',
          url: window.location.href || '',
          pages: pages,
          imgCount: allImgs.length,
          locked: pages.length === 0 && detectLocked()
        });
      } catch (e) {
        return JSON.stringify({ title: '', url: window.location.href || '', pages: [], imgCount: 0, locked: false });
      }
    })();
  """

  fun buildSearchFormSubmitJs(query: String): String {
    val quoted = JSONObject.quote(query)
    return """
      (function() {
        try {
          var selectors = [
            'input[type="search"]',
            'input[name="s"]',
            'input[name="q"]',
            'input[name="query"]',
            'input[name="keyword"]',
            'input[name="name"]',
            'input[placeholder*="search" i]',
            'input[placeholder*="title" i]',
            'input[aria-label*="search" i]'
          ];
          var input = null;
          for (var i = 0; i < selectors.length && !input; i++) {
            var els = document.querySelectorAll(selectors[i]);
            for (var j = 0; j < els.length; j++) {
              if (!els[j].disabled) { input = els[j]; break; }
            }
          }
          if (!input) {
            var toggle = document.querySelector('button[aria-label*="search" i], a[aria-label*="search" i], button[title*="search" i], [data-search], .search-toggle, .btn-search');
            if (toggle) {
              toggle.click();
              return 'toggled';
            }
            document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', code: 'KeyK', ctrlKey: true, bubbles: true }));
            document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', code: 'KeyK', metaKey: true, bubbles: true }));
            return 'toggled';
          }
          var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
          if (setter && setter.set) setter.set.call(input, $quoted);
          else input.value = $quoted;
          input.dispatchEvent(new Event('input', { bubbles: true }));
          input.dispatchEvent(new Event('change', { bubbles: true }));
          var form = input.closest ? input.closest('form') : input.form;
          if (form) {
            var btn = form.querySelector('button[type="submit"], input[type="submit"]');
            if (btn) btn.click();
            else if (form.requestSubmit) form.requestSubmit();
            else form.submit();
            return 'submitted';
          }
          input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
          input.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
          return 'submitted';
        } catch (e) {
          return 'error';
        }
      })();
    """.trimIndent()
  }

  const val ANIMEPLANET_CATALOG_EXTRACT_JS = """
    (function() {
      var origin = 'https://www.anime-planet.com';
      var skip = /^(all|read-online|top-manga|tags|recommendations|reviews|characters|people|magazines|publishers|news)$/i;
      var items = [];
      var seen = {};
      var cards = document.querySelectorAll('li.card, ul.cardDeck li');
      for (var i = 0; i < cards.length; i++) {
        var card = cards[i];
        var a = card.querySelector('a[href*="/manga/"]');
        if (!a) continue;
        var rawHref = a.getAttribute('href') || '';
        var abs = rawHref.indexOf('http') === 0 ? rawHref : origin + (rawHref.charAt(0) === '/' ? '' : '/') + rawHref;
        var m = abs.match(/\/manga\/([^\/?#]+)/i);
        if (!m || !m[1] || skip.test(m[1])) continue;
        var cleanUrl = origin + '/manga/' + m[1];
        if (seen[cleanUrl]) continue;
        var titleEl = card.querySelector('h3.cardName, h3.mainName, h3, .title');
        var title = (titleEl && titleEl.textContent) || a.getAttribute('title') || '';
        title = title.replace(/\s+/g, ' ').trim();
        if (!title || title.length < 2) continue;
        var img = card.querySelector('img');
        var cover = '';
        if (img) {
          cover = img.getAttribute('data-src') || img.getAttribute('src') || '';
          if (cover.indexOf('data:') === 0) cover = '';
          if (cover && cover.indexOf('//') === 0) cover = 'https:' + cover;
          else if (cover && cover.charAt(0) === '/') cover = origin + cover;
        }
        seen[cleanUrl] = true;
        items.push({ title: title, url: cleanUrl, cover: cover });
        if (items.length >= 36) break;
      }
      return JSON.stringify(items);
    })();
  """

  fun catalogExtractorFor(source: OnlineSource): String = when (source) {
    OnlineSource.ASURA -> ASURA_CATALOG_EXTRACT_JS
    OnlineSource.MANGADEX -> MANGADEX_CATALOG_EXTRACT_JS
    OnlineSource.ANIMEPLANET -> ANIMEPLANET_CATALOG_EXTRACT_JS
    OnlineSource.MANGAMELON,
    OnlineSource.WEEBCENTRAL,
    OnlineSource.ALL -> MELON_CATALOG_EXTRACT_JS
  }

  fun parseExtractedJsonArray(json: String?): List<JSONObject> {
    if (json.isNullOrBlank()) return emptyList()
    val trimmed = json.trim()
    if (!trimmed.startsWith("[")) return emptyList()
    return try {
      val arr = JSONArray(trimmed)
      (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    } catch (_: Exception) {
      emptyList()
    }
  }

  fun mapExtractedCatalogObjects(
    source: OnlineSource,
    json: String?,
    comicTypeHint: String = "ALL"
  ): List<MangaEntity> {
    val resolvedType = if (comicTypeHint.equals("ALL", true)) null else comicTypeHint.uppercase()
    val arr = SourceParsers.parseJson(json) as? JsonNode.Arr ?: return emptyList()
    return arr.items.mapNotNull { node ->
      val obj = node as? JsonNode.Obj ?: return@mapNotNull null
      val title = obj.str("title")
      val seriesUrl = obj.str("url")
      val cover = obj.str("cover").ifBlank { null }
      if (title.isBlank() || seriesUrl.isBlank()) return@mapNotNull null

      when (source) {
        OnlineSource.ASURA -> {
          if (seriesUrl.contains("/novels/", ignoreCase = true) || seriesUrl.contains("/novel/", ignoreCase = true)) {
            return@mapNotNull null
          }
          val normalizedUrl = AsuraChapterParser.migrateLegacySeriesUrl(seriesUrl)
          val slug = AsuraChapterParser.extractSeriesSlug(normalizedUrl).ifBlank {
            normalizedUrl.substringAfterLast('/').trim('/')
          }
          if (slug.isBlank()) return@mapNotNull null
          MangaEntity(
            id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
            title = title,
            altTitle = "Asura Scans Live • Korean Manhwa",
            author = "Asura Scans",
            artist = "Asura Studio",
            coverDrawableName = "cover_shadow_hunter",
            coverUrl = AsuraChapterParser.normalizeMediaUrl(cover) ?: cover,
            sourceName = "ASURA",
            sourceUrl = normalizedUrl,
            synopsis = "Loaded live from Asura Scans. Chapters and pages stream directly inside KuroManga.",
            genres = "Action, Fantasy, Manhwa, Progression",
            comicType = "MANHWA",
            status = "Ongoing",
            rating = 4.9f,
            views = "Asura Live",
            totalChapters = 0
          )
        }
        OnlineSource.MANGAMELON -> {
          val slug = seriesUrl.trimEnd('/').substringAfterLast('/')
          if (slug.isBlank()) return@mapNotNull null
          MangaEntity(
            id = "melon-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
            title = title,
            altTitle = "MangaMelon Live",
            author = "MangaMelon",
            artist = "Web Release",
            coverDrawableName = "cover_murim_blade",
            coverUrl = cover,
            sourceName = "MANGAMELON",
            sourceUrl = seriesUrl,
            synopsis = "Loaded live from MangaMelon. Chapters and pages stream directly inside KuroManga.",
            genres = "Action, Fantasy, Adventure, Webtoon",
            comicType = resolvedType ?: "MANHWA",
            status = "Ongoing",
            rating = 4.8f,
            views = "MangaMelon",
            totalChapters = 0
          )
        }
        OnlineSource.MANGADEX -> {
          val rawId = obj.str("id").ifBlank {
            Regex("""/title/([0-9a-f-]{32,})""", RegexOption.IGNORE_CASE).find(seriesUrl)?.groupValues?.get(1).orEmpty()
          }
          if (rawId.isBlank()) return@mapNotNull null
          MangaEntity(
            id = "mdx-$rawId",
            title = title,
            altTitle = "MangaDex Live",
            author = "MangaDex Creator",
            artist = "MangaDex Studio",
            coverDrawableName = "cover_shonen_manga",
            coverUrl = cover,
            sourceName = "MANGADEX",
            sourceUrl = "https://mangadex.org/title/$rawId",
            synopsis = "Live comic loaded from MangaDex.",
            genres = "Manga, Web",
            comicType = resolvedType ?: "MANGA",
            status = "Ongoing",
            rating = 4.8f,
            views = "Live",
            totalChapters = 0
          )
        }
        OnlineSource.WEEBCENTRAL -> {
          val idPart = seriesUrl.substringAfter("/series/").substringBefore("/").trim()
          if (idPart.isBlank()) return@mapNotNull null
          MangaEntity(
            id = "weeb-$idPart",
            title = title,
            altTitle = "WeebCentral Live",
            author = "WeebCentral",
            artist = "WeebCentral",
            coverDrawableName = "cover_shadow_hunter",
            coverUrl = cover,
            sourceName = "WEEBCENTRAL",
            sourceUrl = seriesUrl,
            synopsis = "Loaded live from WeebCentral.",
            genres = "Action, Fantasy, Adventure",
            comicType = resolvedType ?: "MANHWA",
            status = "Ongoing",
            rating = 4.9f,
            views = "WeebCentral",
            totalChapters = 0
          )
        }
        OnlineSource.ANIMEPLANET -> {
          val slug = Regex("""/manga/([^/?#]+)""", RegexOption.IGNORE_CASE)
            .find(seriesUrl)?.groupValues?.getOrNull(1).orEmpty()
          if (slug.isBlank()) return@mapNotNull null
          MangaEntity(
            id = "ap-${slug.take(40).replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
            title = title,
            altTitle = "Anime-Planet Live",
            author = "Anime-Planet",
            artist = "Anime-Planet",
            coverDrawableName = "cover_shonen_manga",
            coverUrl = cover,
            sourceName = "ANIMEPLANET",
            sourceUrl = "https://www.anime-planet.com/manga/$slug",
            synopsis = "Loaded live from Anime-Planet.",
            genres = "Manga, Action, Fantasy",
            comicType = resolvedType ?: "MANGA",
            status = "Ongoing",
            rating = 4.5f,
            views = "Anime-Planet",
            totalChapters = 0
          )
        }
        OnlineSource.ALL -> null
      }
    }.distinctBy { it.id }
  }
}
