package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    MangaEntity::class,
    ChapterEntity::class,
    HistoryEntity::class
  ],
  version = 4,
  exportSchema = false
)
abstract class CookieMangaDatabase : RoomDatabase() {

  abstract fun mangaDao(): MangaDao

  companion object {
    @Volatile
    private var INSTANCE: CookieMangaDatabase? = null

    fun getDatabase(context: Context): CookieMangaDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance = Room.databaseBuilder(
          context.applicationContext,
          CookieMangaDatabase::class.java,
          "kuromanga.db"
        )
          .fallbackToDestructiveMigration()
          .build()
        INSTANCE = instance
        instance
      }
    }
  }
}
