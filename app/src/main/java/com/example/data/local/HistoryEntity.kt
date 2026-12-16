package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reading_history")
data class HistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val mangaId: String,
  val mangaTitle: String,
  val chapterId: String,
  val chapterNumber: Float,
  val page: Int,
  val readTimestamp: Long,
  val genres: String
)
