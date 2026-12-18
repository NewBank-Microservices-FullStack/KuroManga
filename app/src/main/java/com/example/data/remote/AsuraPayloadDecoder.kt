package com.example.data.remote

/**
 * Pure, Android-free decoders for hydrated frontend payloads embedded in Asura Scans HTML:
 * - Astro `<astro-island props="...">` typed-tuple JSON props
 * - Next.js App Router `self.__next_f.push([...])` RSC flight streams (including `$XX` refs)
 * - Balanced JSON container & JS string literal slicing
 */
internal object AsuraPayloadDecoder {

  private val nextFlightPushRegex = Regex("""__next_f\.push\(\s*\[\s*\d+\s*,\s*""")
  private val astroPropsDoubleRegex = Regex(
    """<astro-island\b[^>]*\bprops="([^"]+)"""",
    RegexOption.IGNORE_CASE
  )
  private val astroPropsSingleRegex = Regex(
    """<astro-island\b[^>]*\bprops='([^']+)'""",
    RegexOption.IGNORE_CASE
  )
  private val rscLineRegex = Regex("""(?m)^([0-9a-f]{1,8}):([^\n]+)""", RegexOption.IGNORE_CASE)
  private val pagesRefRegex = Regex(
    """"(?:pages|chapter_pages|chapterPages|images|page_list|chapterImages|media)"\s*:\s*"\$@?([0-9a-f]{1,8})"""",
    RegexOption.IGNORE_CASE
  )
  private val numericEntityRegex = Regex("""&#(x?[0-9a-fA-F]+);""")

  fun unescapeHtmlEntities(raw: String): String {
    if (!raw.contains('&')) return raw
    val basic = raw
      .replace("&quot;", "\"")
      .replace("&#34;", "\"")
      .replace("&#39;", "'")
      .replace("&apos;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")
    if (!basic.contains("&#")) return basic
    return numericEntityRegex.replace(basic) { m ->
      val body = m.groupValues[1]
      val code = if (body.startsWith("x", ignoreCase = true)) {
        body.substring(1).toIntOrNull(16)
      } else {
        body.toIntOrNull(10)
      }
      if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
    }
  }

  /**
   * Decodes every `<astro-island props="...">` attribute into plain [JsonNode.Obj] trees by
   * unwrapping Astro's tuple encoding (`[0, value]`, `[1, array]`, `[4, mapEntries]`, `[5, set]`, etc.).
   */
  fun extractAstroIslandProps(html: String): List<JsonNode.Obj> {
    if (!html.contains("astro-island", ignoreCase = true)) return emptyList()
    val results = mutableListOf<JsonNode.Obj>()
    val rawMatches = sequence {
      astroPropsDoubleRegex.findAll(html).forEach { yield(it.groupValues[1]) }
      astroPropsSingleRegex.findAll(html).forEach { yield(it.groupValues[1]) }
    }
    for (encoded in rawMatches) {
      val jsonText = unescapeHtmlEntities(encoded).trim()
      if (!jsonText.startsWith("{")) continue
      val parsed = SourceParsers.parseJson(jsonText) as? JsonNode.Obj ?: continue
      val decoded = decodeAstroObject(parsed)
      results.add(decoded)
    }
    return results
  }

  private fun decodeAstroObject(obj: JsonNode.Obj): JsonNode.Obj {
    val mapped = LinkedHashMap<String, JsonNode>(obj.fields.size)
    for ((k, v) in obj.fields) {
      mapped[k] = decodeAstroValue(v)
    }
    return JsonNode.Obj(mapped)
  }

  private fun decodeAstroValue(node: JsonNode): JsonNode {
    if (node is JsonNode.Arr && node.items.size == 2) {
      val tagNode = node.items[0]
      if (tagNode is JsonNode.Num) {
        val tag = tagNode.value.toInt()
        if (tagNode.value == tag.toDouble() && tag in 0..8) {
          val payload = node.items[1]
          return when (tag) {
            0 -> when (payload) {
              is JsonNode.Obj -> decodeAstroObject(payload)
              is JsonNode.Arr -> JsonNode.Arr(payload.items.map { decodeAstroValue(it) })
              else -> payload
            }
            1, 5 -> when (payload) {
              is JsonNode.Arr -> JsonNode.Arr(payload.items.map { decodeAstroValue(it) })
              else -> decodeAstroValue(payload)
            }
            4 -> {
              if (payload is JsonNode.Arr) {
                val map = LinkedHashMap<String, JsonNode>()
                for (entry in payload.items) {
                  val pair = entry as? JsonNode.Arr ?: continue
                  if (pair.items.size == 2) {
                    val key = (decodeAstroValue(pair.items[0]) as? JsonNode.Str)?.value ?: continue
                    map[key] = decodeAstroValue(pair.items[1])
                  }
                }
                JsonNode.Obj(map)
              } else {
                JsonNode.Null
              }
            }
            2, 3, 6, 7 -> payload
            else -> JsonNode.Null
          }
        }
      }
    }
    return when (node) {
      is JsonNode.Obj -> decodeAstroObject(node)
      is JsonNode.Arr -> JsonNode.Arr(node.items.map { decodeAstroValue(it) })
      else -> node
    }
  }

  /**
   * Decodes and concatenates every string payload pushed into Next.js App Router's `self.__next_f`
   * stream so arrays split across multiple `<script>` chunks are reassembled intact.
   */
  fun extractNextFlightPayloads(html: String): String {
    if (!html.contains("__next_f")) return ""
    val sb = StringBuilder()
    var searchFrom = 0
    while (searchFrom < html.length) {
      val match = nextFlightPushRegex.find(html, searchFrom) ?: break
      val quoteIdx = match.range.last + 1
      if (quoteIdx >= html.length) break
      val quoteChar = html[quoteIdx]
      if (quoteChar != '"' && quoteChar != '\'') {
        searchFrom = quoteIdx + 1
        continue
      }
      val (decoded, endIdx) = readJsStringLiteral(html, quoteIdx) ?: break
      sb.append(decoded)
      searchFrom = endIdx + 1
    }
    return sb.toString()
  }

  /**
   * Resolves RSC flight references such as `"pages":"$2a"` against `2a:[...]` lines inside the
   * decoded stream, returning synthetic `"pages":[...]` JSON snippets with nearby prefix context.
   */
  fun resolveReferencedPagesArrays(rscStream: String): List<Pair<String, String>> {
    if (rscStream.isBlank() || !rscStream.contains("\$")) return emptyList()
    val refMatches = pagesRefRegex.findAll(rscStream).toList()
    if (refMatches.isEmpty()) return emptyList()

    val linesById = HashMap<String, String>()
    for (lineMatch in rscLineRegex.findAll(rscStream)) {
      val id = lineMatch.groupValues[1].lowercase()
      val payload = lineMatch.groupValues[2].trimStart()
      if (payload.startsWith("[")) {
        linesById[id] = payload
      }
    }
    if (linesById.isEmpty()) return emptyList()

    val resolved = mutableListOf<Pair<String, String>>()
    for (ref in refMatches) {
      val id = ref.groupValues[1].lowercase()
      val payload = linesById[id] ?: continue
      val rawArray = extractBalancedContainer(payload, 0, '[', ']') ?: continue
      val prefixStart = (ref.range.first - 260).coerceAtLeast(0)
      val prefix = rscStream.substring(prefixStart, ref.range.first)
      resolved.add(prefix to rawArray)
    }
    return resolved
  }

  fun readJsStringLiteral(text: String, openQuoteIdx: Int): Pair<String, Int>? {
    val quote = text[openQuoteIdx]
    val out = StringBuilder()
    var i = openQuoteIdx + 1
    while (i < text.length) {
      val c = text[i]
      if (c == '\\' && i + 1 < text.length) {
        when (val next = text[i + 1]) {
          '"' -> { out.append('"'); i += 2 }
          '\'' -> { out.append('\''); i += 2 }
          '\\' -> { out.append('\\'); i += 2 }
          '/' -> { out.append('/'); i += 2 }
          'n' -> { out.append('\n'); i += 2 }
          'r' -> { out.append('\r'); i += 2 }
          't' -> { out.append('\t'); i += 2 }
          'b' -> { out.append('\b'); i += 2 }
          'f' -> { out.append('\u000C'); i += 2 }
          'u' -> {
            if (i + 5 < text.length) {
              val code = text.substring(i + 2, i + 6).toIntOrNull(16)
              if (code != null) {
                out.append(code.toChar())
                i += 6
                continue
              }
            }
            out.append("\\u")
            i += 2
          }
          else -> { out.append(next); i += 2 }
        }
      } else if (c == quote) {
        return out.toString() to i
      } else {
        out.append(c)
        i++
      }
    }
    return null
  }

  fun findEnclosingOpenBrace(text: String, pos: Int): Int? {
    var depth = 0
    val limit = (pos - 600).coerceAtLeast(0)
    for (i in pos - 1 downTo limit) {
      when (text[i]) {
        '}' -> depth++
        '{' -> {
          if (depth == 0) return i
          depth--
        }
      }
    }
    return null
  }

  fun extractBalancedContainer(text: String, openIdx: Int, openCh: Char, closeCh: Char): String? {
    if (openIdx !in text.indices || text[openIdx] != openCh) return null
    var depth = 0
    var inString = false
    var escaped = false
    val maxEnd = (openIdx + 500_000).coerceAtMost(text.length)
    for (i in openIdx until maxEnd) {
      val c = text[i]
      if (inString) {
        if (escaped) {
          escaped = false
        } else if (c == '\\') {
          escaped = true
        } else if (c == '"') {
          inString = false
        }
      } else {
        when (c) {
          '"' -> inString = true
          openCh -> depth++
          closeCh -> {
            depth--
            if (depth == 0) return text.substring(openIdx, i + 1)
          }
        }
      }
    }
    return null
  }
}
