---
name: bundle-kokoro-assets
description: Scarica e integra in :core:tts le librerie native Sherpa-ONNX arm64-v8a, i wrapper Kotlin ufficiali di Tts.kt e il modello vocale neurale kokoro-int8-multi-lang-v1_0 (unico pacchetto Kokoro INT8 ufficiale con if_sara e im_nicola).
---

# Skill: Bundle Kokoro Assets

## Scopo
Popolare in modo riproducibile gli asset vocali e i binari JNI dentro `:core:tts/src/main/` in fase di sviluppo, affinché vengano tracciati con Git LFS e compilati direttamente nell'APK.

## Procedura
1. Assicurarsi che `curl`, `tar`, `bzip2`, `unzip` e `git-lfs` siano disponibili sulla macchina di sviluppo.
2. Eseguire lo script dalla root del repository:
   ```bash
   ./scripts/fetch_bundled_assets.sh
   ```
3. Verificare la presenza dei file obbligatori:
   - `core/tts/src/main/jniLibs/arm64-v8a/libonnxruntime.so`
   - `core/tts/src/main/jniLibs/arm64-v8a/libsherpa-onnx-jni.so`
   - `core/tts/src/main/java/com/k2fsa/sherpa/onnx/OfflineTts.kt` (e classi `OfflineTtsKokoroModelConfig`, `Wave`, ecc.)
   - `core/tts/src/main/assets/kokoro/model.int8.onnx`
   - `core/tts/src/main/assets/kokoro/voices.bin`
   - `core/tts/src/main/assets/kokoro/tokens.txt`
   - `core/tts/src/main/assets/kokoro/espeak-ng-data/`
4. Verificare con `git lfs status` che i file binari (`.onnx`, `.bin`, `.so`) siano gestiti da Git LFS.
