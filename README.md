
```markdown
# KuroManga

Android manga reader app built with Gradle, managed under [NewBank-Microservices-FullStack/KuroManga](https://github.com/NewBank-Microservices-FullStack/KuroManga).

## Project Layout

* `.github/` — GitHub Actions workflows (including APK release/build automation via `release-apk.yml`)
* `app/` — Main Android application module and themes
* `gradle/` — Gradle wrapper and version configuration
* `public/` — Static/public project assets
* `build.gradle.kts` & `settings.gradle.kts` — Kotlin DSL Gradle build configuration
* `gradle.properties` — Gradle build and JVM properties
* `metadata.json` — Project metadata

## Building Locally

Make sure you have a compatible JDK and Android SDK installed, then run a debug build from the project root:

```bash
./gradlew assembleDebug

```

On Windows, use `gradlew.bat assembleDebug`.

## CI / Releases

Pushes and release triggers run through GitHub Actions in `.github/workflows/release-apk.yml` using Gradle `9.3.1` to build the debug APK (`assembleDebug`) and handle release steps.

## Contributing

1. Branch off `main` for your feature or fix.
2. Make your changes and verify `./gradlew assembleDebug` passes locally.
3. Open a pull request against `main`.

```

A quick tip before you hit **Commit changes...**: fill in any project-specific notes (like minimum Android SDK, app features, or screenshots once you have them), and keep an eye on your `.github/workflows/release-apk.yml` action versions whenever you're ready to clear out those Node/Java warnings.

```
