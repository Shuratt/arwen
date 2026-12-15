# Arwen — Contesto Architetturale

**Arwen** è un'applicazione Android nativa in Kotlin che trasforma ebook (`EPUB 2`, `EPUB 3`, `PDF`) in audiolibri in lingua italiana letti con voce neurale espressiva e naturale, con navigazione gerarchica tra capitoli/sezioni e salvataggio automatico continuo dell'avanzamento.

## Struttura a 5 Moduli Gradle (Clean Architecture)

- **`:app`**: UI Jetpack Compose Material 3, DI Hilt, `MainActivity` con gatekeeper bloccante all'avvio (`DeviceCapabilityGate` / `IncompatibleDeviceScreen`), `LibraryScreen` e `AudiobookPlayerScreen` con `ChaptersBottomSheet`.
- **`:core:database`**: Persistenza locale Room (`BookEntity`, `ReadingProgressEntity`, `BookmarkEntity`) e preferenze DataStore (`PlayerPreferencesRepository`).
- **`:core:ebook`**: Integrazione Readium Kotlin Toolkit `3.4.0` (`readium-shared`, `readium-streamer`, `readium-navigator`, `readium-adapter-pdfium`) per importazione SAF persistente, indice gerarchico (`tableOfContents`) ed estrazione ordinata di blocchi/paragrafi per capitolo.
- **`:core:tts`**: Pipeline vocale offline italiana: `BundledKokoroAssetManager`, `ItalianTextNormalizer`, `ProsodicSentenceChunker` e `KokoroTtsSynthesizer` basato sui wrapper ufficiali Sherpa-ONNX e modello neurale `kokoro-int8-multi-lang-v1_0` (l'unico pacchetto Kokoro INT8 ufficiale con le voci italiane native `if_sara` e `im_nicola`, poiché `v1_1` include solo cinese e inglese).
- **`:core:player`**: Riproduzione in background tramite Jetpack Media3 (`MediaSessionService` + `ExoPlayer`), Sliding-Window Pre-Fetcher (`N+1..N+3`) con cache LRU su disco, Sleep Timer e Smart Rewind.

## Vincoli Architetturali Non Negoziabili

1. **100% Offline & Self-Contained:** Tutti gli asset del modello `kokoro-int8-multi-lang-v1_1` (`model.int8.onnx`, `voices.bin`, `tokens.txt`, `espeak-ng-data/`) e le librerie native `sherpa-onnx` (`arm64-v8a`) sono incorporati nell'APK e tracciati via Git LFS. Nessun download al primo avvio, nessuna dipendenza cloud.
2. **Zero-Network Policy:** `android.permission.INTERNET` è vietato e rimosso dal merged manifest (`tools:node="remove"` se introdotto da dipendenze terze).
3. **Solo Profilo Neurale di Massima Qualità:** Nessun profilo eco/fallback e nessun utilizzo di `android.speech.tts.TextToSpeech`.
4. **Hardware Gatekeeper Bloccante:** I dispositivi privi di ABI `arm64-v8a`, Android 10+ (`API >= 29`), `>= 6 GB` RAM nominali (`>= 5_500_000_000L` byte reali), `>= 6` core CPU e `>= 500 MB` di spazio interno libero sono bloccati all'avvio su `IncompatibleDeviceScreen`.
