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
        var seen = {};
        var origin = window.location.origin;
        var badTitles = {'ongoing':1,'completed':1,'hiatus':1,'dropped':1,'manhwa':1,'manga':1,'manhua':1,'comic':1,'new':1,'hot':1,'top':1,'series':1,'bookmarks':1,'home':1,'login':1,'register':1,'recruitment':1,'asura':1,'coming soon':1};
        var badHref = /\/(chapter|genre|tag|author|artist|login|register|account|dmca|privacy|terms|contact|bookmark|bookmarks|recruitment|random|search)/i;
        function cleanTitle(raw) {
          return (raw || '').replace(/\s+/g, ' ').trim();
        }
        function isGoodTitle(t) {
          var low = t.toLowerCase();
          return t.length >= 2 && t.length <= 140 && !badTitles[low] && low.indexOf('chapter') !== 0 && !/^\d+(\.\d+)?$/.test(t) && !/\bago$/i.test(low);
        }
        function addEntry(href, title, cover) {
          if (!href || href === '#' || href.indexOf('javascript:') === 0 || badHref.test(href)) return;
          var abs = href.indexOf('http') === 0 ? href : (origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].split('#')[0].replace(/\/+$/, '');
          if (norm === origin || /\/(series|manga|comics?)$/.test(norm) || seen[norm]) return;
          var t = cleanTitle(title);
          if (!isGoodTitle(t)) return;
          if (cover && cover.indexOf('//') === 0) cover = 'https:' + cover;
          else if (cover && cover.indexOf('/') === 0) cover = origin + cover;
          if (cover && cover.indexOf('data:') === 0) cover = '';
          seen[norm] = true;
          out.push({ title: t, url: norm, cover: cover || '' });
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
            if (!href || href.indexOf('/chapter/') !== -1) continue;
            var container = a.closest ? (a.closest('div') || a.parentElement || a) : a;
            var outer = container.parentElement || container;
            var img = a.querySelector('img') || container.querySelector('img') || outer.querySelector('img');
            var cover = img ? (img.getAttribute('data-src') || img.currentSrc || img.getAttribute('src') || '') : '';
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
            addEntry(href, title, cover);
          }
        }
        collectLinks(document.querySelectorAll('main a[href*="series/"], [class*="grid"] a[href*="series/"]'), true);
        collectLinks(document.querySelectorAll('a[href*="series/"]'), false);
        var scripts = document.querySelectorAll('script');
        for (var s = 0; s < scripts.length && out.length < MAX_ITEMS; s++) {
          var sc = scripts[s].textContent || '';
          if (sc.indexOf('__next_f') === -1 || sc.indexOf('slug') === -1) continue;
          var cleaned = sc.replace(/\\"/g, '"').replace(/\\\//g, '/')
            .replace(/"genres"\s*:\s*\[[^\]]*\]/g, '')
            .replace(/"status"\s*:\s*\{[^}]*\}/g, '');
          var slugRe = /"slug"\s*:\s*"([a-z0-9][a-z0-9-]{3,})"/g;
          var nameRe = /"(?:name|title)"\s*:\s*"([^"\\]{2,120})"/g;
          var m;
          while ((m = slugRe.exec(cleaned)) !== null && out.length < MAX_ITEMS) {
            var slug = m[1];
            if (slug.indexOf('chapter') !== -1) continue;
            var wStart = Math.max(0, m.index - 600);
            var wEnd = Math.min(cleaned.length, m.index + 600);
            var win = cleaned.slice(wStart, wEnd);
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
            var covM = win.match(/https:\/\/[^"'\s\\<>]+\/storage\/media\/[^"'\s\\<>]+/);
            if (isGoodTitle(bestName)) {
              addEntry('/series/' + slug, bestName, covM ? covM[0] : '');
            }
          }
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

  const val ASURA_CHAPTERS_READY_JS =
    "(function(){ return (document.querySelectorAll('a[href*=\"/chapter/\"]').length >= 1) ? 'true' : 'false'; })();"

  const val ASURA_CHAPTERS_EXTRACT_JS = """
    (function() {
      try {
        var links = document.querySelectorAll('a[href*="/chapter/"]');
        var chapters = [];
        var seen = {};
        for (var i = 0; i < links.length; i++) {
          var a = links[i];
          var href = a.getAttribute('href') || '';
          if (!href) continue;
          var abs = href.indexOf('http') === 0 ? href : (window.location.origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].replace(/\/+$/, '');
          if (seen[norm]) continue;
          seen[norm] = true;
          var txt = (a.textContent || '').replace(/\s+/g, ' ').trim();
          chapters.push({ title: txt, url: norm });
        }
        var synEl = document.querySelector('span.font-medium.text-sm, div.col-span-12 p, [class*="synopsis"], .summary__content');
        var synopsis = synEl ? (synEl.textContent || '').replace(/\s+/g, ' ').trim() : '';
        var imgEl = document.querySelector('img[alt*="poster"], img[src*="storage/media"], .summary_image img');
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
        var sels = '.wp-manga-chapter a, li.wp-manga-chapter a, .listing-chapters_wrap a, #chapterlist a, .eplister a, ul.chapters a, .chapter-list a, .chapters-list a, [class*="chapter-list"] a, [class*="chapter_list"] a, a[href*="chapter"], a[href*="/ch-"], a[href*="/ch_"], a[href*="/ep-"], a[href*="/episode"]';
        var els = document.querySelectorAll(sels);
        var seen = {};
        var count = 0;
        for (var i = 0; i < els.length; i++) {
          var a = els[i];
          if (a.closest && a.closest('header, nav, footer, aside, .sidebar, .related-manga, .widget')) continue;
          var h = (a.getAttribute('href') || '').split('?')[0].split('#')[0].replace(/\/+$/, '');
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
        var sels = '.wp-manga-chapter a, li.wp-manga-chapter a, .listing-chapters_wrap a, #chapterlist a, .eplister a, ul.chapters a, .chapter-list a, .chapters-list a, [class*="chapter-list"] a, [class*="chapter_list"] a, a[href*="chapter"], a[href*="/ch-"], a[href*="/ch_"], a[href*="/ep-"], a[href*="/episode"]';
        var els = document.querySelectorAll(sels);
        var seen = {};
        var count = 0;
        for (var i = 0; i < els.length; i++) {
          var a = els[i];
          if (a.closest && a.closest('header, nav, footer, aside, .sidebar, .related-manga, .widget')) continue;
          var h = (a.getAttribute('href') || '').split('?')[0].split('#')[0].replace(/\/+$/, '');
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
        var btns = document.querySelectorAll('.chapter-readmore, span.chapter-readmore, .c-chapter-readmore span, button, a[role="button"]');
        for (var i = 0; i < btns.length; i++) {
          var b = btns[i];
          var txt = (b.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
          if (b.classList && b.classList.contains('chapter-readmore') ||
              txt === 'show more' || txt === 'load more' || txt === 'show all' ||
              txt === 'show all chapters' || txt === 'view all chapters' || txt === 'load all chapters' ||
              txt === 'see more') {
            if (!b.__kuroClicked) {
              b.__kuroClicked = true;
              try { b.click(); } catch (err) {}
            }
          }
        }
        var currentList = document.querySelectorAll('.wp-manga-chapter a, #chapterlist a, .eplister a, .listing-chapters_wrap a');
        if (!window.__kuroMelonAjaxTried && currentList.length <= 2) {
          window.__kuroMelonAjaxTried = true;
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
            }).catch(function() {});
        }
        var scrollers = document.querySelectorAll('#chapterlist, .eplister, .listing-chapters_wrap, .chapter-list, .chapters-list, [class*="chapter-list"]');
        for (var s = 0; s < scrollers.length; s++) {
          if (scrollers[s].scrollHeight > scrollers[s].clientHeight) {
            scrollers[s].scrollTop = scrollers[s].scrollHeight;
          }
        }
        return 'ok';
      } catch (e) {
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
        var badHref = /\/(genre|tag|author|artist|login|register|account|dmca|privacy|terms|contact|bookmark|comment|comments|wp-admin|wp-login|feed|category)(\/|$|\?)/i;
        function addChapter(href, rawTitle) {
          if (!href || href === '#' || href.indexOf('javascript:') === 0 || badHref.test(href)) return;
          var abs = href.indexOf('http') === 0 ? href : (origin + (href.indexOf('/') === 0 ? href : '/' + href));
          var norm = abs.split('?')[0].split('#')[0].replace(/\/+$/, '');
          if (norm === origin || norm === (origin + pagePath) || seen[norm]) return;
          seen[norm] = true;
          var txt = (rawTitle || '').replace(/\s+/g, ' ').trim();
          chapters.push({ title: txt, url: norm });
        }
        function collectFromAnchors(nodeList, skipChrome) {
          for (var i = 0; i < nodeList.length; i++) {
            var a = nodeList[i];
            if (skipChrome && a.closest && a.closest('header, nav, footer, aside, .sidebar, .related-manga, .widget')) continue;
            var href = a.getAttribute('href') || '';
            var chEl = a.querySelector ? a.querySelector('.chapternum, .chapter-title, .ch-num') : null;
            var txt = chEl ? chEl.textContent : a.textContent;
            addChapter(href, txt);
          }
        }
        collectFromAnchors(document.querySelectorAll('.wp-manga-chapter a, li.wp-manga-chapter a, .listing-chapters_wrap a, #chapterlist a, .eplister a, ul.chapters a, .chapter-list a, .chapters-list a, [class*="chapter-list"] a, [class*="chapter_list"] a'), true);
        if (window.__kuroMelonAjaxHtml && typeof DOMParser !== 'undefined') {
          try {
            var ajaxDoc = new DOMParser().parseFromString(window.__kuroMelonAjaxHtml, 'text/html');
            collectFromAnchors(ajaxDoc.querySelectorAll('a[href]'), false);
          } catch (err) {}
        }
        collectFromAnchors(document.querySelectorAll('a[href*="chapter"], a[href*="/ch-"], a[href*="/ch_"], a[href*="/ep-"], a[href*="/episode"]'), true);
        if (chapters.length < 3 && pagePath.length > 2) {
          var allA = document.querySelectorAll('a[href]');
          for (var k = 0; k < allA.length; k++) {
            var el = allA[k];
            if (el.closest && el.closest('header, nav, footer, aside, .sidebar, .related-manga, .widget')) continue;
            var h = el.getAttribute('href') || '';
            var absH = h.indexOf('http') === 0 ? h : (origin + (h.indexOf('/') === 0 ? h : '/' + h));
            var normH = absH.split('?')[0].split('#')[0].replace(/\/+$/, '');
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
            var toggle = document.querySelector('button[aria-label*="search" i], a[aria-label*="search" i], .search-toggle, .btn-search');
            if (toggle) toggle.click();
            return toggle ? 'toggled' : 'not_found';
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

  fun catalogExtractorFor(source: OnlineSource): String = when (source) {
    OnlineSource.ASURA -> ASURA_CATALOG_EXTRACT_JS
    OnlineSource.MANGADEX -> MANGADEX_CATALOG_EXTRACT_JS
    OnlineSource.MANGAMELON,
    OnlineSource.WEEBCENTRAL,
    OnlineSource.MANGAPILL,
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
          val slug = seriesUrl.substringAfter("series/", seriesUrl.substringAfterLast('/')).trim('/')
          if (slug.isBlank()) return@mapNotNull null
          MangaEntity(
            id = "asura-${slug.replace(Regex("[^a-zA-Z0-9_-]"), "-")}",
            title = title,
            altTitle = "AsuraComic Live • Korean Manhwa",
            author = "Asura Scans",
            artist = "Asura Studio",
            coverDrawableName = "cover_shadow_hunter",
            coverUrl = cover,
            sourceName = "ASURA",
            sourceUrl = seriesUrl,
            synopsis = "Loaded live from AsuraComic. Chapters and pages stream directly inside KuroManga.",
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
        OnlineSource.MANGAPILL, OnlineSource.ALL -> null
      }
    }.distinctBy { it.id }
  }
}
