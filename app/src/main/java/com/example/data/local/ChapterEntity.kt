package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "chapters",
  indices = [Index(value = ["mangaId"])]
)
data class ChapterEntity(
  @PrimaryKey val id: String,
  val mangaId: String,
  val chapterNumber: Float,
  val title: String,
  val pageCount: Int,
  val releaseDate: String,
  val sourceUrl: String? = null,
  val pageUrlsJson: String? = null,
  val isRead: Boolean = false,
  val readProgressPage: Int = 0,
  val isDownloaded: Boolean = false,
  val downloadProgress: Float = 0f,
  val downloadSizeBytes: Long = 0L,
  val downloadTimestamp: Long = 0L
)
