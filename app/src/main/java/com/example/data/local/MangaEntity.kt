package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "mangas")
data class MangaEntity(
  @PrimaryKey val id: String,
  val title: String,
  val altTitle: String,
  val author: String,
  val artist: String,
  val coverDrawableName: String,
  val coverUrl: String? = null,
  val sourceName: String = "ASURA", // "ASURA", "MANGAMELON", "MANGAPILL", "WEEBCENTRAL", "MANGADEX", "BROWSER"
  val sourceUrl: String? = null,
  val synopsis: String,
  val genres: String, // comma separated
  val comicType: String = "MANGA", // "MANGA" (Japan), "MANHWA" (Korea), "MANHUA" (China/Donghua)
  val status: String, // "Ongoing" or "Completed"
  val rating: Float,
  val views: String,
  val isFavorite: Boolean = false,
  val readingStatus: String = "NONE",
  val lastReadChapterId: String? = null,
  val lastReadChapterNum: Float? = null,
  val lastReadPage: Int = 1,
  val totalChapters: Int = 0,
  val lastReadTimestamp: Long = 0L,
  val downloadedChaptersCount: Int = 0,
  val storageSizeBytes: Long = 0L
)
