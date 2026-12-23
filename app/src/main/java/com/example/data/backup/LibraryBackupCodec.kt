package com.example.data.backup

import com.example.data.local.ChapterEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.MangaEntity
import com.example.data.model.ComicType
import com.example.data.model.PageTransitionStyle
import com.example.data.model.ReaderBackground
import com.example.data.model.ReaderMode
import com.example.data.model.ReadingStatus
import com.example.data.model.TargetLanguage
import com.example.data.remote.AsuraChapterParser
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RestoreMode {
  MERGE,
  REPLACE
}

data class BackupOptions(
  val includeLibrary: Boolean = true,
  val includeProgress: Boolean = true,
  val includePreferences: Boolean = true
) {
  val hasAnySelection: Boolean
    get() = includeLibrary || includeProgress || includePreferences
}

data class BackupCounts(
  val mangaCount: Int = 0,
  val chapterCount: Int = 0,
  val historyCount: Int = 0
)

data class BackupPreferences(
  val readerMode: ReaderMode = ReaderMode.WEBTOON,
  val readerBackground: ReaderBackground = ReaderBackground.AMOLED_BLACK,
  val readerBrightness: Float = 1.0f,
  val pageTransitionStyle: PageTransitionStyle = PageTransitionStyle.PAGE_CURL_3D,
  val targetTranslationLang: TargetLanguage = TargetLanguage.ENGLISH,
  val amoledModeEnabled: Boolean = true,
  val isOfflineOnlyMode: Boolean = false
)

data class BackupPayload(
  val schemaVersion: Int = LibraryBackupCodec.BACKUP_SCHEMA_VERSION,
  val appName: String = LibraryBackupCodec.BACKUP_APP_NAME,
  val appVersion: String = "1.0",
  val exportedAt: Long = System.currentTimeMillis(),
  val includeLibrary: Boolean = true,
  val includeProgress: Boolean = true,
  val includePreferences: Boolean = true,
  val mangas: List<MangaEntity> = emptyList(),
  val chapters: List<ChapterEntity> = emptyList(),
  val history: List<HistoryEntity> = emptyList(),
  val preferences: BackupPreferences? = null
)

sealed class BackupParseResult {
  data class Success(
    val payload: BackupPayload,
    val skippedCount: Int = 0
  ) : BackupParseResult()

  data class Error(val message: String) : BackupParseResult()
}

data class RestoreResult(
  val restoredMangas: Int,
  val restoredChapters: Int,
  val restoredHistory: Int,
  val restoredPreferences: Boolean,
  val mode: RestoreMode
)

/**
 * Versioned JSON serializer, validator, and merge/replace helper for local KuroManga backups.
 *
 * Security invariants:
 * - Never exports or imports local download flags, cached chapter page URLs, or API secrets.
 * - Caps imported file size and collection lengths to prevent excessive memory use.
 * - Restricts URLs to public http/https schemes and rejects loopback/link-local hosts.
 */
object LibraryBackupCodec {
  const val BACKUP_SCHEMA_VERSION = 1
  const val BACKUP_APP_NAME = "KuroManga"
  const val MAX_BACKUP_BYTES = 10 * 1024 * 1024 // 10 MB
  const val MAX_MANGAS = 5_000
  const val MAX_CHAPTERS = 50_000
  const val MAX_HISTORY = 1_000

  private val allowedSources = setOf(
    "ASURA", "MANGAMELON", "ANIMEPLANET", "MANGAPILL", "WEEBCENTRAL", "MANGADEX", "BROWSER"
  )
  private val retiredSources = setOf("LOCAL", "COMICK")
  private val safeDrawableRegex = Regex("^[a-z0-9_]{1,64}$")
  private val controlCharRegex = Regex("[\\p{Cntrl}]")

  fun suggestedFileName(timestampMs: Long = System.currentTimeMillis()): String {
    val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date(timestampMs))
    return "kuromanga-backup-$stamp.json"
  }

  fun sanitizeDisplayName(raw: String?): String {
    val cleaned = raw
      ?.replace(controlCharRegex, "")
      ?.replace('/', '_')
      ?.replace('\\', '_')
      ?.trim()
      ?.take(80)
      .orEmpty()
    return cleaned.ifBlank { "Selected backup" }
  }

  /**
   * Reads UTF-8 text from [inputStream], returning null if the stream exceeds [maxBytes].
   */
  fun readBoundedUtf8(inputStream: InputStream, maxBytes: Int = MAX_BACKUP_BYTES): String? {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    while (true) {
      val read = inputStream.read(buffer)
      if (read == -1) break
      total += read
      if (total > maxBytes) return null
      out.write(buffer, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
  }

  fun encode(payload: BackupPayload): String {
    val buffer = Buffer()
    val writer = JsonWriter.of(buffer)
    writer.indent = "  "
    writer.beginObject()
    writer.name("schemaVersion").value(BACKUP_SCHEMA_VERSION)
    writer.name("app").value(BACKUP_APP_NAME)
    writer.name("appVersion").value(payload.appVersion.take(32))
    writer.name("exportedAt").value(payload.exportedAt.coerceAtLeast(0L))
    writer.name("includeLibrary").value(payload.includeLibrary)
    writer.name("includeProgress").value(payload.includeProgress)
    writer.name("includePreferences").value(payload.includePreferences && payload.preferences != null)

    writer.name("mangas").beginArray()
    if (payload.includeLibrary || payload.includeProgress) {
      for (manga in payload.mangas) {
        if (manga.sourceName.uppercase(Locale.ROOT) in retiredSources) continue
        writeManga(writer, manga, payload.includeLibrary, payload.includeProgress)
      }
    }
    writer.endArray()

    writer.name("chapters").beginArray()
    if (payload.includeProgress) {
      for (chapter in payload.chapters) {
        writeChapter(writer, chapter)
      }
    }
    writer.endArray()

    writer.name("history").beginArray()
    if (payload.includeProgress) {
      for (entry in payload.history) {
        writeHistory(writer, entry)
      }
    }
    writer.endArray()

    if (payload.includePreferences && payload.preferences != null) {
      writer.name("preferences")
      writePreferences(writer, payload.preferences)
    }

    writer.endObject()
    writer.flush()
    return buffer.readUtf8()
  }

  private fun writeManga(
    writer: JsonWriter,
    manga: MangaEntity,
    includeLibrary: Boolean,
    includeProgress: Boolean
  ) {
    writer.beginObject()
    writer.name("id").value(manga.id)
    writer.name("title").value(manga.title)
    writer.name("altTitle").value(manga.altTitle)
    writer.name("author").value(manga.author)
    writer.name("artist").value(manga.artist)
    writer.name("coverDrawableName").value(manga.coverDrawableName)
    sanitizeHttpUrl(manga.coverUrl)?.let { writer.name("coverUrl").value(it) }
    writer.name("sourceName").value(manga.sourceName)
    sanitizeHttpUrl(manga.sourceUrl)?.let { writer.name("sourceUrl").value(it) }
    writer.name("synopsis").value(manga.synopsis)
    writer.name("genres").value(manga.genres)
    writer.name("comicType").value(manga.comicType)
    writer.name("status").value(manga.status)
    writer.name("rating").value(manga.rating.coerceIn(0f, 10f).toDouble())
    writer.name("views").value(manga.views)
    writer.name("totalChapters").value(manga.totalChapters.coerceAtLeast(0))
    if (includeLibrary) {
      writer.name("isFavorite").value(manga.isFavorite)
      writer.name("readingStatus").value(manga.readingStatus)
    } else {
      writer.name("isFavorite").value(false)
      writer.name("readingStatus").value(ReadingStatus.NONE.name)
    }
    if (includeProgress) {
      manga.lastReadChapterId?.let { writer.name("lastReadChapterId").value(it) }
      manga.lastReadChapterNum?.takeIf { it.isFinite() }?.let {
        writer.name("lastReadChapterNum").value(it.toDouble())
      }
      writer.name("lastReadPage").value(manga.lastReadPage.coerceAtLeast(1))
      writer.name("lastReadTimestamp").value(manga.lastReadTimestamp.coerceAtLeast(0L))
    } else {
      writer.name("lastReadPage").value(1)
      writer.name("lastReadTimestamp").value(0L)
    }
    writer.endObject()
  }

  private fun writeChapter(writer: JsonWriter, chapter: ChapterEntity) {
    writer.beginObject()
    writer.name("id").value(chapter.id)
    writer.name("mangaId").value(chapter.mangaId)
    writer.name("chapterNumber").value(chapter.chapterNumber.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
    writer.name("title").value(chapter.title)
    writer.name("pageCount").value(chapter.pageCount.coerceAtLeast(0))
    writer.name("releaseDate").value(chapter.releaseDate)
    sanitizeHttpUrl(chapter.sourceUrl)?.let { writer.name("sourceUrl").value(it) }
    writer.name("isRead").value(chapter.isRead)
    writer.name("readProgressPage").value(chapter.readProgressPage.coerceAtLeast(0))
    writer.endObject()
  }

  private fun writeHistory(writer: JsonWriter, entry: HistoryEntity) {
    writer.beginObject()
    writer.name("mangaId").value(entry.mangaId)
    writer.name("mangaTitle").value(entry.mangaTitle)
    writer.name("chapterId").value(entry.chapterId)
    writer.name("chapterNumber").value(entry.chapterNumber.takeIf { it.isFinite() }?.toDouble() ?: 0.0)
    writer.name("page").value(entry.page.coerceAtLeast(1))
    writer.name("readTimestamp").value(entry.readTimestamp.coerceAtLeast(0L))
    writer.name("genres").value(entry.genres)
    writer.endObject()
  }

  private fun writePreferences(writer: JsonWriter, prefs: BackupPreferences) {
    writer.beginObject()
    writer.name("readerMode").value(prefs.readerMode.name)
    writer.name("readerBackground").value(prefs.readerBackground.name)
    writer.name("readerBrightness").value(prefs.readerBrightness.coerceIn(0.1f, 1.0f).toDouble())
    writer.name("pageTransitionStyle").value(prefs.pageTransitionStyle.name)
    writer.name("targetTranslationLang").value(prefs.targetTranslationLang.name)
    writer.name("amoledModeEnabled").value(prefs.amoledModeEnabled)
    writer.name("isOfflineOnlyMode").value(prefs.isOfflineOnlyMode)
    writer.endObject()
  }

  fun decode(rawJson: String): BackupParseResult {
    if (rawJson.isBlank()) {
      return BackupParseResult.Error("The selected file is empty.")
    }
    if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) {
      return BackupParseResult.Error("Backup file exceeds the 10 MB size limit.")
    }
    return try {
      val reader = JsonReader.of(Buffer().writeUtf8(rawJson))
      reader.isLenient = false
      if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
        return BackupParseResult.Error("This file is not a valid KuroManga backup.")
      }

      var schemaVersion: Int? = null
      var appName: String? = null
      var appVersion = "1.0"
      var exportedAt = 0L
      var includeLibraryFlag: Boolean? = null
      var includeProgressFlag: Boolean? = null
      var includePreferencesFlag: Boolean? = null
      var hasKnownSection = false

      val mangas = ArrayList<MangaEntity>()
      val chapters = ArrayList<ChapterEntity>()
      val history = ArrayList<HistoryEntity>()
      var preferences: BackupPreferences? = null
      var skippedCount = 0

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "schemaVersion" -> schemaVersion = readIntOrNull(reader)
          "app" -> appName = readStringOrNull(reader)?.take(40)
          "appVersion" -> appVersion = readStringOrNull(reader)?.take(32)?.ifBlank { "1.0" } ?: "1.0"
          "exportedAt" -> exportedAt = (readLongOrNull(reader) ?: 0L).coerceAtLeast(0L)
          "includeLibrary" -> includeLibraryFlag = readBooleanOrNull(reader)
          "includeProgress" -> includeProgressFlag = readBooleanOrNull(reader)
          "includePreferences" -> includePreferencesFlag = readBooleanOrNull(reader)
          "mangas" -> {
            hasKnownSection = true
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                if (mangas.size >= MAX_MANGAS) {
                  reader.skipValue()
                  skippedCount++
                  continue
                }
                val parsed = readManga(reader)
                if (parsed != null) mangas.add(parsed) else skippedCount++
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          "chapters" -> {
            hasKnownSection = true
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                if (chapters.size >= MAX_CHAPTERS) {
                  reader.skipValue()
                  skippedCount++
                  continue
                }
                val parsed = readChapter(reader)
                if (parsed != null) chapters.add(parsed) else skippedCount++
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          "history" -> {
            hasKnownSection = true
            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
              reader.beginArray()
              while (reader.hasNext()) {
                if (history.size >= MAX_HISTORY) {
                  reader.skipValue()
                  skippedCount++
                  continue
                }
                val parsed = readHistory(reader)
                if (parsed != null) history.add(parsed) else skippedCount++
              }
              reader.endArray()
            } else {
              reader.skipValue()
            }
          }
          "preferences" -> {
            hasKnownSection = true
            preferences = if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
              readPreferences(reader)
            } else {
              reader.skipValue()
              null
            }
          }
          else -> reader.skipValue()
        }
      }
      reader.endObject()

      if (appName == null || !appName.equals(BACKUP_APP_NAME, ignoreCase = true)) {
        return BackupParseResult.Error("This file was not exported by KuroManga.")
      }
      if (schemaVersion == null || schemaVersion < 1) {
        return BackupParseResult.Error("Backup format version is missing or invalid.")
      }
      if (schemaVersion > BACKUP_SCHEMA_VERSION) {
        return BackupParseResult.Error(
          "This backup was created by a newer version of KuroManga (v$schemaVersion). Please update the app first."
        )
      }
      if (!hasKnownSection) {
        return BackupParseResult.Error("Backup file does not contain any recognizable data.")
      }

      // Deduplicate mangas by id (last wins) and normalize legacy Asura URLs on chapters
      val dedupedMangas = LinkedHashMap<String, MangaEntity>()
      for (m in mangas) {
        dedupedMangas[m.id] = m
      }
      val mangaList = dedupedMangas.values.toList()
      val seriesUrlByMangaId = mangaList.associate { it.id to it.sourceUrl.orEmpty() }

      val dedupedChapters = LinkedHashMap<String, ChapterEntity>()
      for (ch in chapters) {
        val normalizedCh = normalizeChapterAsuraUrl(ch, seriesUrlByMangaId[ch.mangaId].orEmpty())
        dedupedChapters[normalizedCh.id] = normalizedCh
      }

      val includeLibrary = includeLibraryFlag ?: mangaList.any { it.isFavorite || it.readingStatus != ReadingStatus.NONE.name }
      val includeProgress = includeProgressFlag ?: (dedupedChapters.isNotEmpty() || history.isNotEmpty() || mangaList.any { it.lastReadTimestamp > 0L })
      val includePreferences = (includePreferencesFlag ?: (preferences != null)) && preferences != null

      BackupParseResult.Success(
        payload = BackupPayload(
          schemaVersion = schemaVersion,
          appName = BACKUP_APP_NAME,
          appVersion = appVersion,
          exportedAt = exportedAt,
          includeLibrary = includeLibrary,
          includeProgress = includeProgress,
          includePreferences = includePreferences,
          mangas = mangaList,
          chapters = dedupedChapters.values.toList(),
          history = deduplicateHistory(history),
          preferences = if (includePreferences) preferences else null
        ),
        skippedCount = skippedCount
      )
    } catch (_: JsonEncodingException) {
      BackupParseResult.Error("Could not read backup. The JSON file appears corrupted.")
    } catch (_: JsonDataException) {
      BackupParseResult.Error("Could not read backup. Some fields have an unexpected format.")
    } catch (_: Exception) {
      BackupParseResult.Error("Could not read backup file. Please choose a valid KuroManga JSON backup.")
    }
  }

  private fun readManga(reader: JsonReader): MangaEntity? {
    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
      reader.skipValue()
      return null
    }
    var id = ""
    var title = ""
    var altTitle = ""
    var author = ""
    var artist = ""
    var coverDrawableName = ""
    var coverUrl: String? = null
    var sourceName = "ASURA"
    var sourceUrl: String? = null
    var synopsis = ""
    var genres = ""
    var comicType = "MANGA"
    var status = "Ongoing"
    var rating = 0f
    var views = ""
    var isFavorite = false
    var readingStatus = ReadingStatus.NONE.name
    var lastReadChapterId: String? = null
    var lastReadChapterNum: Float? = null
    var lastReadPage = 1
    var totalChapters = 0
    var lastReadTimestamp = 0L

    reader.beginObject()
    while (reader.hasNext()) {
      when (reader.nextName()) {
        "id" -> id = readStringOrNull(reader)?.replace(controlCharRegex, "")?.trim()?.take(180).orEmpty()
        "title" -> title = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(240).orEmpty()
        "altTitle" -> altTitle = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(400).orEmpty()
        "author" -> author = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(160).orEmpty()
        "artist" -> artist = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(160).orEmpty()
        "coverDrawableName" -> {
          val raw = readStringOrNull(reader)?.trim().orEmpty()
          coverDrawableName = if (safeDrawableRegex.matches(raw)) raw else ""
        }
        "coverUrl" -> coverUrl = sanitizeHttpUrl(readStringOrNull(reader))
        "sourceName" -> sourceName = readStringOrNull(reader)?.trim()?.uppercase(Locale.ROOT).orEmpty()
        "sourceUrl" -> sourceUrl = sanitizeHttpUrl(readStringOrNull(reader))
        "synopsis" -> synopsis = readStringOrNull(reader)?.trim()?.take(4000).orEmpty()
        "genres" -> genres = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(300).orEmpty()
        "comicType" -> {
          val parsed = ComicType.fromCode(readStringOrNull(reader).orEmpty())
          comicType = if (parsed == ComicType.ALL) ComicType.MANGA.code else parsed.code
        }
        "status" -> status = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(40)?.ifBlank { "Ongoing" } ?: "Ongoing"
        "rating" -> rating = (readFloatOrNull(reader) ?: 0f).coerceIn(0f, 10f)
        "views" -> views = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(40).orEmpty()
        "isFavorite" -> isFavorite = readBooleanOrNull(reader) ?: false
        "readingStatus" -> readingStatus = ReadingStatus.fromString(readStringOrNull(reader).orEmpty()).name
        "lastReadChapterId" -> lastReadChapterId = readStringOrNull(reader)?.replace(controlCharRegex, "")?.trim()?.take(200)?.ifBlank { null }
        "lastReadChapterNum" -> lastReadChapterNum = readFloatOrNull(reader)?.coerceIn(0f, 100_000f)
        "lastReadPage" -> lastReadPage = (readIntOrNull(reader) ?: 1).coerceIn(1, 10_000)
        "totalChapters" -> totalChapters = (readIntOrNull(reader) ?: 0).coerceIn(0, 50_000)
        "lastReadTimestamp" -> lastReadTimestamp = (readLongOrNull(reader) ?: 0L).coerceAtLeast(0L)
        else -> reader.skipValue()
      }
    }
    reader.endObject()

    if (id.isBlank() || title.isBlank()) return null
    if (sourceName in retiredSources) return null
    val normalizedSource = if (sourceName in allowedSources) sourceName else "BROWSER"
    val migratedSourceUrl = if (sourceUrl != null && (normalizedSource == "ASURA" || AsuraChapterParser.isAsuraUrl(sourceUrl))) {
      val migrated = AsuraChapterParser.migrateLegacySeriesUrl(sourceUrl)
      sanitizeHttpUrl(migrated) ?: sourceUrl
    } else {
      sourceUrl
    }

    return MangaEntity(
      id = id,
      title = title,
      altTitle = altTitle,
      author = author,
      artist = artist,
      coverDrawableName = coverDrawableName,
      coverUrl = coverUrl,
      sourceName = normalizedSource,
      sourceUrl = migratedSourceUrl,
      synopsis = synopsis,
      genres = genres,
      comicType = comicType,
      status = status,
      rating = rating,
      views = views,
      isFavorite = isFavorite,
      readingStatus = readingStatus,
      lastReadChapterId = lastReadChapterId,
      lastReadChapterNum = lastReadChapterNum,
      lastReadPage = lastReadPage,
      totalChapters = totalChapters,
      lastReadTimestamp = lastReadTimestamp,
      downloadedChaptersCount = 0,
      storageSizeBytes = 0L
    )
  }

  private fun readChapter(reader: JsonReader): ChapterEntity? {
    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
      reader.skipValue()
      return null
    }
    var id = ""
    var mangaId = ""
    var chapterNumber = 0f
    var title = ""
    var pageCount = 0
    var releaseDate = ""
    var sourceUrl: String? = null
    var isRead = false
    var readProgressPage = 0

    reader.beginObject()
    while (reader.hasNext()) {
      when (reader.nextName()) {
        "id" -> id = readStringOrNull(reader)?.replace(controlCharRegex, "")?.trim()?.take(200).orEmpty()
        "mangaId" -> mangaId = readStringOrNull(reader)?.replace(controlCharRegex, "")?.trim()?.take(180).orEmpty()
        "chapterNumber" -> chapterNumber = (readFloatOrNull(reader) ?: 0f).coerceIn(0f, 100_000f)
        "title" -> title = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(240).orEmpty()
        "pageCount" -> pageCount = (readIntOrNull(reader) ?: 0).coerceIn(0, 10_000)
        "releaseDate" -> releaseDate = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(60).orEmpty()
        "sourceUrl" -> sourceUrl = sanitizeHttpUrl(readStringOrNull(reader))
        "isRead" -> isRead = readBooleanOrNull(reader) ?: false
        "readProgressPage" -> readProgressPage = (readIntOrNull(reader) ?: 0).coerceIn(0, 10_000)
        else -> reader.skipValue()
      }
    }
    reader.endObject()

    if (id.isBlank() || mangaId.isBlank()) return null
    val fallbackTitle = if (title.isBlank()) {
      if (chapterNumber % 1f == 0f) "Chapter ${chapterNumber.toInt()}" else "Chapter $chapterNumber"
    } else title

    return ChapterEntity(
      id = id,
      mangaId = mangaId,
      chapterNumber = chapterNumber,
      title = fallbackTitle,
      pageCount = pageCount,
      releaseDate = releaseDate,
      sourceUrl = sourceUrl,
      pageUrlsJson = null,
      isRead = isRead,
      readProgressPage = readProgressPage,
      isDownloaded = false,
      downloadProgress = 0f,
      downloadSizeBytes = 0L,
      downloadTimestamp = 0L
    )
  }

  private fun readHistory(reader: JsonReader): HistoryEntity? {
    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
      reader.skipValue()
      return null
    }
    var mangaId = ""
    var mangaTitle = ""
    var chapterId = ""
    var chapterNumber = 0f
    var page = 1
    var readTimestamp = 0L
    var genres = ""

    reader.beginObject()
    while (reader.hasNext()) {
      when (reader.nextName()) {
        "mangaId" -> mangaId = readStringOrNull(reader)?.replace(controlCharRegex, "")?.trim()?.take(180).orEmpty()
        "mangaTitle" -> mangaTitle = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(240).orEmpty()
        "chapterId" -> chapterId = readStringOrNull(reader)?.replace(controlCharRegex, "")?.trim()?.take(200).orEmpty()
        "chapterNumber" -> chapterNumber = (readFloatOrNull(reader) ?: 0f).coerceIn(0f, 100_000f)
        "page" -> page = (readIntOrNull(reader) ?: 1).coerceIn(1, 10_000)
        "readTimestamp" -> readTimestamp = (readLongOrNull(reader) ?: 0L).coerceAtLeast(0L)
        "genres" -> genres = readStringOrNull(reader)?.replace(controlCharRegex, " ")?.trim()?.take(300).orEmpty()
        else -> reader.skipValue()
      }
    }
    reader.endObject()

    if (mangaId.isBlank() || chapterId.isBlank() || mangaTitle.isBlank()) return null
    return HistoryEntity(
      id = 0L,
      mangaId = mangaId,
      mangaTitle = mangaTitle,
      chapterId = chapterId,
      chapterNumber = chapterNumber,
      page = page,
      readTimestamp = readTimestamp,
      genres = genres
    )
  }

  private fun readPreferences(reader: JsonReader): BackupPreferences {
    var mode = ReaderMode.WEBTOON
    var background = ReaderBackground.AMOLED_BLACK
    var brightness = 1.0f
    var transition = PageTransitionStyle.PAGE_CURL_3D
    var language = TargetLanguage.ENGLISH
    var amoled = true
    var offlineOnly = false

    reader.beginObject()
    while (reader.hasNext()) {
      when (reader.nextName()) {
        "readerMode" -> {
          val raw = readStringOrNull(reader).orEmpty()
          mode = ReaderMode.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: mode
        }
        "readerBackground" -> {
          val raw = readStringOrNull(reader).orEmpty()
          background = ReaderBackground.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: background
        }
        "readerBrightness" -> {
          brightness = (readFloatOrNull(reader) ?: brightness).coerceIn(0.1f, 1.0f)
        }
        "pageTransitionStyle" -> {
          val raw = readStringOrNull(reader).orEmpty()
          transition = PageTransitionStyle.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: transition
        }
        "targetTranslationLang" -> {
          val raw = readStringOrNull(reader).orEmpty()
          language = TargetLanguage.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: language
        }
        "amoledModeEnabled" -> amoled = readBooleanOrNull(reader) ?: amoled
        "isOfflineOnlyMode" -> offlineOnly = readBooleanOrNull(reader) ?: offlineOnly
        else -> reader.skipValue()
      }
    }
    reader.endObject()

    return BackupPreferences(
      readerMode = mode,
      readerBackground = background,
      readerBrightness = brightness,
      pageTransitionStyle = transition,
      targetTranslationLang = language,
      amoledModeEnabled = amoled,
      isOfflineOnlyMode = offlineOnly
    )
  }

  private fun normalizeChapterAsuraUrl(chapter: ChapterEntity, seriesUrl: String): ChapterEntity {
    val rawUrl = chapter.sourceUrl ?: return chapter
    if (!AsuraChapterParser.isAsuraUrl(rawUrl)) return chapter
    val normalized = AsuraChapterParser.normalizeAsuraChapterUrl(rawUrl, seriesUrl)
    val safe = sanitizeHttpUrl(normalized) ?: rawUrl
    return if (safe != rawUrl) chapter.copy(sourceUrl = safe) else chapter
  }

  internal fun sanitizeHttpUrl(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotBlank() && it.length <= 1024 } ?: return null
    if (controlCharRegex.containsMatchIn(trimmed)) return null
    val uri = try {
      URI(trimmed)
    } catch (_: Exception) {
      return null
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "http" && scheme != "https") return null
    if (!uri.rawUserInfo.isNullOrEmpty()) return null
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
    if (host.isBlank() || isPrivateOrLoopbackHost(host)) return null
    return trimmed
  }

  private fun isPrivateOrLoopbackHost(host: String): Boolean {
    if (host == "localhost" || host.endsWith(".local") || host.endsWith(".localhost")) return true
    if (host == "::1" || host == "[::1]" || host.startsWith("fe80:") || host.startsWith("[fe80:")) return true
    if (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("[fc") || host.startsWith("[fd")) {
      if (host.contains(':')) return true
    }
    if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("0.") ||
      host.startsWith("169.254.") || host.startsWith("192.168.")
    ) {
      return true
    }
    if (host.startsWith("172.")) {
      val second = host.removePrefix("172.").substringBefore('.').toIntOrNull()
      if (second != null && second in 16..31) return true
    }
    return false
  }

  fun mergeManga(
    existing: MangaEntity?,
    incoming: MangaEntity,
    includeLibrary: Boolean,
    includeProgress: Boolean
  ): MangaEntity {
    if (existing == null) {
      return incoming.copy(
        isFavorite = if (includeLibrary) incoming.isFavorite else false,
        readingStatus = if (includeLibrary) incoming.readingStatus else ReadingStatus.NONE.name,
        lastReadChapterId = if (includeProgress) incoming.lastReadChapterId else null,
        lastReadChapterNum = if (includeProgress) incoming.lastReadChapterNum else null,
        lastReadPage = if (includeProgress) incoming.lastReadPage.coerceAtLeast(1) else 1,
        lastReadTimestamp = if (includeProgress) incoming.lastReadTimestamp.coerceAtLeast(0L) else 0L,
        downloadedChaptersCount = 0,
        storageSizeBytes = 0L
      )
    }
    val mergedFavorite = if (includeLibrary) existing.isFavorite || incoming.isFavorite else existing.isFavorite
    val mergedStatus = if (includeLibrary) {
      when {
        incoming.readingStatus == ReadingStatus.NONE.name -> existing.readingStatus
        existing.readingStatus == ReadingStatus.NONE.name -> incoming.readingStatus
        incoming.lastReadTimestamp > existing.lastReadTimestamp -> incoming.readingStatus
        else -> existing.readingStatus
      }
    } else {
      existing.readingStatus
    }
    val useIncomingProgress = includeProgress && isIncomingProgressNewer(existing, incoming)
    return existing.copy(
      title = existing.title.ifBlank { incoming.title },
      altTitle = existing.altTitle.ifBlank { incoming.altTitle },
      author = existing.author.ifBlank { incoming.author },
      artist = existing.artist.ifBlank { incoming.artist },
      coverUrl = existing.coverUrl?.takeIf { it.isNotBlank() } ?: incoming.coverUrl,
      sourceUrl = existing.sourceUrl?.takeIf { it.isNotBlank() } ?: incoming.sourceUrl,
      synopsis = existing.synopsis.ifBlank { incoming.synopsis },
      genres = existing.genres.ifBlank { incoming.genres },
      rating = maxOf(existing.rating, incoming.rating),
      totalChapters = maxOf(existing.totalChapters, incoming.totalChapters),
      isFavorite = mergedFavorite,
      readingStatus = mergedStatus,
      lastReadChapterId = if (useIncomingProgress) incoming.lastReadChapterId else existing.lastReadChapterId,
      lastReadChapterNum = if (useIncomingProgress) incoming.lastReadChapterNum else existing.lastReadChapterNum,
      lastReadPage = if (useIncomingProgress) incoming.lastReadPage.coerceAtLeast(1) else existing.lastReadPage,
      lastReadTimestamp = if (useIncomingProgress) incoming.lastReadTimestamp.coerceAtLeast(0L) else existing.lastReadTimestamp
    )
  }

  fun replaceManga(
    existing: MangaEntity?,
    incoming: MangaEntity,
    includeLibrary: Boolean,
    includeProgress: Boolean
  ): MangaEntity {
    if (existing == null) {
      return mergeManga(null, incoming, includeLibrary, includeProgress)
    }
    return existing.copy(
      title = existing.title.ifBlank { incoming.title },
      altTitle = existing.altTitle.ifBlank { incoming.altTitle },
      author = existing.author.ifBlank { incoming.author },
      artist = existing.artist.ifBlank { incoming.artist },
      coverUrl = existing.coverUrl?.takeIf { it.isNotBlank() } ?: incoming.coverUrl,
      sourceUrl = existing.sourceUrl?.takeIf { it.isNotBlank() } ?: incoming.sourceUrl,
      synopsis = existing.synopsis.ifBlank { incoming.synopsis },
      genres = existing.genres.ifBlank { incoming.genres },
      rating = maxOf(existing.rating, incoming.rating),
      totalChapters = maxOf(existing.totalChapters, incoming.totalChapters),
      isFavorite = if (includeLibrary) incoming.isFavorite else existing.isFavorite,
      readingStatus = if (includeLibrary) incoming.readingStatus else existing.readingStatus,
      lastReadChapterId = if (includeProgress) incoming.lastReadChapterId else existing.lastReadChapterId,
      lastReadChapterNum = if (includeProgress) incoming.lastReadChapterNum else existing.lastReadChapterNum,
      lastReadPage = if (includeProgress) incoming.lastReadPage.coerceAtLeast(1) else existing.lastReadPage,
      lastReadTimestamp = if (includeProgress) incoming.lastReadTimestamp.coerceAtLeast(0L) else existing.lastReadTimestamp
    )
  }

  fun mergeChapter(
    existing: ChapterEntity?,
    incoming: ChapterEntity,
    replace: Boolean
  ): ChapterEntity {
    if (existing == null) {
      return incoming.copy(
        pageUrlsJson = null,
        isDownloaded = false,
        downloadProgress = 0f,
        downloadSizeBytes = 0L,
        downloadTimestamp = 0L
      )
    }
    return existing.copy(
      title = existing.title.ifBlank { incoming.title },
      pageCount = maxOf(existing.pageCount, incoming.pageCount),
      releaseDate = existing.releaseDate.ifBlank { incoming.releaseDate },
      sourceUrl = existing.sourceUrl?.takeIf { it.isNotBlank() } ?: incoming.sourceUrl,
      isRead = if (replace) incoming.isRead else (existing.isRead || incoming.isRead),
      readProgressPage = if (replace) {
        incoming.readProgressPage.coerceAtLeast(0)
      } else {
        maxOf(existing.readProgressPage, incoming.readProgressPage)
      }
    )
  }

  fun deduplicateHistory(entries: List<HistoryEntity>): List<HistoryEntity> {
    val bestByKey = LinkedHashMap<Pair<String, String>, HistoryEntity>()
    for (entry in entries) {
      val key = entry.mangaId to entry.chapterId
      val prev = bestByKey[key]
      if (prev == null ||
        entry.readTimestamp > prev.readTimestamp ||
        (entry.readTimestamp == prev.readTimestamp && entry.page > prev.page)
      ) {
        bestByKey[key] = entry.copy(id = 0L)
      }
    }
    return bestByKey.values.sortedByDescending { it.readTimestamp }.take(MAX_HISTORY)
  }

  private fun isIncomingProgressNewer(existing: MangaEntity, incoming: MangaEntity): Boolean {
    if (incoming.lastReadChapterId.isNullOrBlank() && incoming.lastReadTimestamp <= 0L) return false
    if (incoming.lastReadTimestamp != existing.lastReadTimestamp) {
      return incoming.lastReadTimestamp > existing.lastReadTimestamp
    }
    val inNum = incoming.lastReadChapterNum ?: -1f
    val exNum = existing.lastReadChapterNum ?: -1f
    if (inNum != exNum) return inNum > exNum
    return incoming.lastReadPage > existing.lastReadPage
  }

  private fun readStringOrNull(reader: JsonReader): String? {
    return when (reader.peek()) {
      JsonReader.Token.STRING -> reader.nextString()
      JsonReader.Token.NULL -> {
        reader.nextNull<Unit>()
        null
      }
      else -> {
        reader.skipValue()
        null
      }
    }
  }

  private fun readBooleanOrNull(reader: JsonReader): Boolean? {
    return when (reader.peek()) {
      JsonReader.Token.BOOLEAN -> reader.nextBoolean()
      JsonReader.Token.NULL -> {
        reader.nextNull<Unit>()
        null
      }
      else -> {
        reader.skipValue()
        null
      }
    }
  }

  private fun readIntOrNull(reader: JsonReader): Int? {
    return when (reader.peek()) {
      JsonReader.Token.NUMBER -> {
        val d = reader.nextDouble()
        if (d.isFinite()) d.toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt() else null
      }
      JsonReader.Token.NULL -> {
        reader.nextNull<Unit>()
        null
      }
      else -> {
        reader.skipValue()
        null
      }
    }
  }

  private fun readLongOrNull(reader: JsonReader): Long? {
    return when (reader.peek()) {
      JsonReader.Token.NUMBER -> {
        val d = reader.nextDouble()
        if (d.isFinite()) d.toLong() else null
      }
      JsonReader.Token.NULL -> {
        reader.nextNull<Unit>()
        null
      }
      else -> {
        reader.skipValue()
        null
      }
    }
  }

  private fun readFloatOrNull(reader: JsonReader): Float? {
    return when (reader.peek()) {
      JsonReader.Token.NUMBER -> {
        val d = reader.nextDouble()
        if (d.isFinite()) d.toFloat() else null
      }
      JsonReader.Token.NULL -> {
        reader.nextNull<Unit>()
        null
      }
      else -> {
        reader.skipValue()
        null
      }
    }
  }
}
