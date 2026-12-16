# Comprehensive Fix Prompt for Manga Browser App

## Goal
Build a production-ready Android manga/comic reader app (**Cookie Manga Browser clone**) that aggregates content from multiple sources (MangaLesson, AsuraComics, MangaMelon, etc.) with features: filter recommendations, reading history, bookmarks, offline reading, ad-blocking, and customization.

---

## Current State
- **Architecture**: Kotlin MVVM + Room + Flow + Hilt (partial)
- **Modules**: Domain models, DAOs, Repository, UseCases, ViewModels, Activities exist but incomplete
- **Build**: Broken - syntax errors, missing dependencies

---

## ALL Issues to Fix (Single Pass)

### 1. Build System (BLOCKING)
**Root `build.gradle`**: Fix `mavenCentral()()` → `mavenCentral()`
**App `build.gradle`**: Replace `$room_version` etc. with `rootProject.ext.room_version` or move versions to `gradle.properties`
**Add Hilt/KSP**:
```gradle
// Root build.gradle dependencies
classpath "com.google.dagger:hilt-android-gradle-plugin:2.48"
classpath "com.google.devtools.ksp:symbol-processing-api:1.9.10-1.0.13"

// App build.gradle plugins
id 'com.google.dagger.hilt.android'
id 'com.google.devtools.ksp'

// App build.gradle dependencies
implementation "com.google.dagger:hilt-android:2.48"
ksp "com.google.dagger:hilt-compiler:2.48"
ksp "androidx.room:room-compiler:$room_version"
implementation "androidx.hilt:hilt-navigation-fragment:1.2.0"
implementation "androidx.hilt:hilt-navigation-compose:1.2.0"
```
**Add `Application` class** with `@HiltAndroidApp` annotation

### 2. Data Layer - Source Scrapers (CORE FEATURE)
Create `MangaSource` interface + implementations:
```kotlin
// domain/source/MangaSource.kt
interface MangaSource {
    val sourceId: String
    val sourceName: String
    suspend fun search(query: String, page: Int): Result<List<Manga>>
    suspend fun getMangaDetails(mangaId: String): Result<Manga>
    suspend fun getChapters(mangaId: String): Result<List<Chapter>>
    suspend fun getPageUrls(chapterUrl: String): Result<List<String>>
    fun supportsUrl(url: String): Boolean
}

// Implementations: MangaLessonSource, AsuraComicsSource, MangaMelonSource
// Use Retrofit + OkHttp with custom interceptors for each site's HTML/JSON parsing
```

**Network Layer**: Create Retrofit services per source, HTML parsers (Jsoup), rate limiting, error handling.

### 3. Repository Enhancement
- Add `searchMangas(query, sourceId?)` that delegates to appropriate scraper
- Add `refreshManga(mangaId)` to fetch latest chapters from source
- Implement caching strategy: Room for local, scrapers for remote
- Add `getSources(): List<MangaSource>`

### 4. UI Layer - Adapters & Activities
**MangaAdapter**: RecyclerView with Glide for thumbnails, click → MangaDetailActivity
**ChapterAdapter**: RecyclerView with chapter number/title, click → ReaderActivity
**MangaListActivity**: Connect ViewModel, observe Flow, handle search, filter chips
**MangaDetailActivity**: Display manga info, chapter list, bookmark toggle
**ReaderActivity**: WebView with AdBlockWebViewClient, swipe navigation, zoom, reading direction (RTL/LTR), double-page spread, progress saving

### 5. ViewModel Fixes
**MangaListViewModel**: Implement `search(query)` using repository.searchMangas()
**MangaDetailViewModel**: Observe chapters Flow, handle bookmark via ToggleBookmarkUseCase
**Add SettingsViewModel**: Theme, font, reading direction preferences

### 6. Offline/Download System
**DownloadManager**: WorkManager with constraints (unmetered, charging, storage)
- Queue downloads per chapter
- Store images in app-private storage
- Track progress in ChapterEntity (isDownloaded, downloadedPath)
- Auto-cleanup old downloads (configurable)

### 7. Ad Blocking
**AdBlockWebViewClient**: 
- Block known ad domains via `shouldInterceptRequest`
- Inject CSS/JS to hide ad elements
- Use `WebResourceRequest` filtering

### 8. Settings & Customization
**Preferences**: Theme (Light/Dark/Sepia/Black), Font size/type, Reading direction (Auto/LTR/RTL/TTB), Page transition, Grid vs Continuous
**Apply theme** in Application/Activity `onCreate`

### 9. Reading History & Progress
**Fix ReadingHistory.progressPercentage**: Calculate as `pagePosition / totalPages`
**Persist lastReadChapterId, lastReadPage** in MangaEntity
**Auto-save** progress in ReaderActivity on page change

### 10. Recommendations Engine
**Optimize GetRecommendationsUseCase**: Use DB query with genre filter instead of in-memory filtering of all mangas

### 11. Code Quality Fixes
- Remove `BookmarkEntity` or add to AppDatabase (currently unused)
- Add proper error handling with sealed `Result<T>` classes
- Add KotlinDoc for public APIs
- Fix any remaining import/fully-qualified issues

---

## Architectural Constraints
- **MVVM**: ViewModels only hold UI state, no Android framework deps
- **Repository Pattern**: Single source of truth, hides data sources
- **UseCase Pattern**: One class per business operation, testable
- **Flow/StateFlow**: Reactive UI, no LiveData
- **Hilt**: DI for all components
- **Room**: Local persistence, entities match domain models
- **Coroutines**: All IO on Dispatchers.IO, UI on Main

---

## Testing Requirements
- Unit tests: UseCases, Repository, Mappers
- Integration: DAO tests with Room test artifact
- UI: Robolectric for ViewModels, Espresso for critical flows

---

## Output
A **buildable, runnable Android app** that:
1. Compiles without errors (`./gradlew assembleDebug`)
2. Lists mangas from at least 2 sources
3. Opens manga detail with chapters
4. Reads chapters in WebView with ad-blocking
5. Supports bookmarks, history, offline download
6. Has working settings (theme, font, reading direction)

---

## Key Files to Modify/Create
| Category | Files |
|----------|-------|
| Build | `build.gradle`, `app/build.gradle`, `gradle.properties`, `settings.gradle` |
| DI | `MangaBrowserApplication.kt`, Hilt modules |
| Domain | `MangaSource.kt`, source implementations, `Result.kt` |
| Data | Retrofit services, parsers, RepositoryImpl updates |
| UI | Adapters, Activities, ViewModels, layouts |
| Features | DownloadManager, AdBlockWebViewClient, Settings |
| Config | `preferences.xml`, themes, styles |

---

## Success Criteria
- `./gradlew assembleDebug` → SUCCESS
- App installs and runs on API 21+
- Can search "One Piece" → shows results from multiple sources
- Can read chapter 1 → images load, no ads visible
- Can bookmark → appears in bookmarks tab
- Can download → works offline
- Settings persist across restarts