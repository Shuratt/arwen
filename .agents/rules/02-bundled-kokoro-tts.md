# Regola 02 — Kokoro TTS Incorporato e Pipeline Italiana

1. **Asset e Packaging Obbligatori in `:core:tts`:**
   - Modello `kokoro-int8-multi-lang-v1_0` (modello Kokoro INT8 multilingua che include le voci italiane native `if_sara` e `im_nicola`; `v1_1` upstream è solo cinese/inglese) in `core/tts/src/main/assets/kokoro/`:
     - `model.int8.onnx`
     - `voices.bin`
     - `tokens.txt`
     - `espeak-ng-data/`
   - Librerie native `arm64-v8a` in `core/tts/src/main/jniLibs/arm64-v8a/` (`libonnxruntime.so`, `libsherpa-onnx-jni.so`).
   - In `core/tts/build.gradle.kts`:
     - `androidResources { noCompress += listOf("onnx", "bin") }`
     - `packaging { jniLibs { useLegacyPackaging = false } }` (compatibilità 16 KB page size su Android 15/16).
2. **Voci e Profilo Unico:**
   - Solo voci italiane native Kokoro: `if_sara` (femminile, `sid = 35`) e `im_nicola` (maschile, `sid = 36`), `lang = "it"`.
   - Vietato qualsiasi fallback su `android.speech.tts.TextToSpeech` o motori ridotti.
3. **Normalizzazione e Chunking Prosodico:**
   - `ItalianTextNormalizer`: rimozione numeri di pagina isolati, intestazioni ripetute, URL e note (`[1]`, `*`); gestione dialoghi (`«...»`, `—`); espansione abbreviazioni (`Cap.`, `pag.`, `ecc.`, `es.`, `prof.`, `dott.`, `sig.`, `nr.`) e numeri romani nei titoli (`Cap. IV` -> `Capitolo quarto`).
   - `ProsodicSentenceChunker`: segmentazione esclusiva su confini naturali di frase (target 120–320 caratteri, mai spezzare sintagmi a metà) con pause prosodiche (`350ms` fine frase, `700ms` cambio paragrafo, `1200ms` dopo titolo capitolo).
4. **Divieto Assoluto di Rete:**
   - Vietato dichiarare `android.permission.INTERNET` in qualsiasi manifest.
   - In `:app/src/main/AndroidManifest.xml`, rimuovere preventivamente eventuali iniezioni da librerie terze tramite `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />`.
