# Regola 01 — Stack Architetturale di Arwen

1. **Linguaggio e Toolchain:**
   - Kotlin `2.1+` con KSP e Jetpack Compose Compiler Plugin (`org.jetbrains.kotlin.plugin.compose`).
   - Version Catalog centralizzato in `gradle/libs.versions.toml`.
   - `compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`.
   - `isCoreLibraryDesugaringEnabled = true` abilitato ovunque siano usati i moduli Readium (`:core:ebook`, `:app`) con `com.android.tools:desugar_jdk_libs`.
2. **UI & DI:**
   - Jetpack Compose Material 3 con supporto edge-to-edge e tema adattivo.
   - Hilt (`dagger.hilt.android`) per l'iniezione delle dipendenze tra moduli.
   - Coroutines & Kotlin Flow per flussi reattivi di stato, DB e sintesi.
3. **Persistenza:**
   - Room (`AppDatabase`) per libri, avanzamento lettura (`ReadingProgressEntity` con `Locator` JSON di Readium) e segnalibri (`BookmarkEntity`).
   - Preferences DataStore per impostazioni utente (voce attiva `if_sara`/`im_nicola`, velocità, auto-scroll).
4. **Media & Ebook:**
   - Jetpack Media3 (`media3-exoplayer`, `media3-session`) per `AudiobookPlaybackService` (`MediaSessionService`).
   - Readium Kotlin Toolkit `3.4.0`: `readium-shared`, `readium-streamer`, `readium-navigator`, `readium-adapter-pdfium`.
