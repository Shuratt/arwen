---
name: build-and-audit
description: Esegue unit test, compilazione APK debug e audit automatico su manifest e contenuto APK per garantire assenza di permessi INTERNET e presenza di Kokoro + jniLibs.
---

# Skill: Build and Audit

## Procedura
1. Eseguire unit test e build debug:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
2. Eseguire lo script di audit sull'APK e sul merged manifest:
   ```bash
   ./scripts/audit_apk.sh
   ```
3. Verifiche obbligatorie che devono passare a zero errori:
   - Il merged `AndroidManifest.xml` (`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml` o equivalente) **NON** contiene `android.permission.INTERNET`.
   - L'APK `app/build/outputs/apk/debug/app-debug.apk` contiene:
     - `assets/kokoro/model.int8.onnx`
     - `assets/kokoro/voices.bin`
     - `assets/kokoro/tokens.txt`
     - `assets/kokoro/espeak-ng-data/`
     - `lib/arm64-v8a/libonnxruntime.so`
     - `lib/arm64-v8a/libsherpa-onnx-jni.so`
   - Nessuna architettura ABI diversa da `arm64-v8a` è inclusa in `lib/` (salvo verificare librerie terze se filtrate da `abiFilters`).
