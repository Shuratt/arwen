# Arwen

**Arwen** è un'applicazione Android nativa in Kotlin progettata per trasformare ebook in formato **EPUB 2**, **EPUB 3** e **PDF** in audiolibri in lingua italiana letti con voce neurale naturale, espressiva e continua, completamente **offline**.

---

## 1. Presentazione e Punti di Forza

- **100% Offline & Self-Contained:** L'intero motore di sintesi neurale (`sherpa-onnx` `arm64-v8a`) e il modello vocale **Kokoro Multi-Lang FP32** (`model.onnx`, `voices.bin`, `tokens.txt`, `espeak-ng-data/`) sono già incorporati dentro l'APK. Non è previsto alcun download al primo avvio.
- **Privacy Assoluta & Zero-Network:** Il permesso `android.permission.INTERNET` è tassativamente vietato e rimosso a livello di manifest fuso (`tools:node="remove"`). Nessun dato, testo o telemetria lascia mai il dispositivo.
- **Zero Costi & Nessun Abbonamento:** Nessuna API cloud a pagamento, nessun limite di caratteri o minuti.
- **Esclusivamente Massima Qualità Vocale:** Arwen utilizza solo la sintesi neurale locale con le voci italiane native **`Sara`** (`if_sara`) e **`Nicola`** (`im_nicola`) a 24 kHz, senza profili eco ridotti né fallback sul `TextToSpeech` robotico di Android.
- **Esperienza Audiolibro Completa:** Lettura sincronizzata con evidenziazione della frase attiva, *Tap-to-Read* su qualunque punto del capitolo, indice gerarchico capitoli/sottocapitoli, ascolto a schermo spento con controlli su Lock Screen e cuffie Bluetooth, segnalibri, *Sleep Timer*, *Smart Rewind* e salvataggio automatico continuo dell'avanzamento.

### Architettura (Clean Architecture a 5 Moduli)

```text
+-----------------------------------------------------------------------+
| :app (Jetpack Compose Material 3 + Hilt + Navigation)                 |
|  - DeviceCapabilityGate & IncompatibleDeviceScreen (bloccante)        |
|  - LibraryScreen & AudiobookPlayerScreen + ChaptersBottomSheet        |
+-------------------+------------------------+--------------------------+
                    |                        |
                    v                        v
+-------------------------------+  +------------------------------------+
| :core:ebook (Readium 3.4.0)   |  | :core:player (Jetpack Media3)      |
|  - readium-shared / streamer  |  |  - AudiobookPlaybackService        |
|  - readium-navigator          |  |  - Sliding-Window Pre-Fetcher      |
|  - readium-adapter-pdfium     |  |  - Cache LRU (cacheDir/tts_chunks) |
|  - SAF persistente + TOC      |  |  - Sleep Timer & Smart Rewind      |
+---------------+---------------+  +-----------------+------------------+
                |                                    |
                v                                    v
+-------------------------------+  +------------------------------------+
| :core:database (Room + DS)    |  | :core:tts (Sherpa-ONNX Kokoro)     |
|  - BookEntity                 |  |  - BundledKokoroAssetManager       |
|  - ReadingProgressEntity      |  |  - ItalianTextNormalizer           |
|  - BookmarkEntity             |  |  - ProsodicSentenceChunker         |
|  - PlayerPreferences          |  |  - KokoroTtsSynthesizer (24 kHz)   |
+-------------------------------+  +------------------------------------+
```

> **Nota tecnica sul modello Kokoro:** Arwen integra il modello **FP32 a precisione piena** `kokoro-multi-lang-v1_0` (`model.onnx`, 310 MB) per offrire la massima pulizia timbrica senza artefatti di quantizzazione sulle sibilanti, insieme alle voci italiane native `if_sara` (`sid = 35`) e `im_nicola` (`sid = 36`). Negli asset ufficiali `k2-fsa/sherpa-onnx`, la serie `v1_1` include esclusivamente voci cinesi e inglesi.

---

## 2. Requisiti Minimi di Sistema e Risorse (Bloccanti)

| Componente | Requisito Minimo Obbligatorio | Verifica Applicata |
|---|---|---|
| **Architettura CPU (ABI)** | Esclusivamente **`arm64-v8a`** | Build (`ndk.abiFilters`) + Runtime (`Build.SUPPORTED_ABIS`) |
| **Sistema Operativo** | **Android 10** o superiore (`API 29+`) | Build (`minSdk = 29`, `targetSdk = 36`) + Runtime |
| **Memoria RAM Fisica** | Almeno **6 GB nominali** (`>= 5.500.000.000` byte reali rilevati) | Runtime (`ActivityManager.MemoryInfo.totalMem`) |
| **Processore (CPU)** | Almeno **6 core** disponibili | Runtime (`Runtime.getRuntime().availableProcessors()`) |
| **Storage Interno Libero** | Almeno **500 MB** liberi (+ ~220 MB per l'APK installato) | Runtime (`StatFs(filesDir).availableBytes`) |

> **Scelta Progettuale Non Negoziabile:** Arwen offre esclusivamente il profilo vocale neurale di massima qualità. Per evitare sintesi lente, interruzioni audio o crash da esaurimento memoria, all'avvio viene eseguito `DeviceCapabilityGate`: se lo smartphone o tablet non soddisfa anche un solo requisito minimo, l'accesso viene bloccato mostrando la schermata diagnostica `IncompatibleDeviceScreen` con il confronto tra requisiti richiesti e valori rilevati.

---

## 3. Istruzioni di Compilazione e Setup su Dispositivo Android

### A. Compilazione da Sorgente

#### Prerequisiti sulla macchina di sviluppo
- **JDK 17** o superiore
- **Android SDK 36** (`platforms;android-36`, `build-tools;36.0.0`, `platform-tools`)
- **Git** e **Git LFS** (`git-lfs`)

#### Passaggi
1. Clona il repository e scarica i file binari LFS (modello ONNX, `voices.bin` e librerie `.so`):
   ```bash
   git clone git@github.com:Shuratt/arwen.git
   cd arwen
   git lfs install
   git lfs pull
   ```
2. Verifica che `local.properties` punti al tuo Android SDK:
   ```properties
   sdk.dir=/percorso/al/tuo/Android/sdk
   ```
3. *(Opzionale, se desideri rigenerare gli asset da upstream)* esegui:
   ```bash
   ./scripts/fetch_bundled_assets.sh
   ```
4. Esegui i test unitari e genera l'APK Debug:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   L'APK sarà generato in `app/build/outputs/apk/debug/app-debug.apk`.
   Per una build Release firmata:
   ```bash
   ./gradlew assembleRelease
   ```
5. Verifica l'integrità offline (assenza permesso `INTERNET` e presenza asset Kokoro/`arm64-v8a`):
   ```bash
   ./scripts/audit_apk.sh
   ```

---

### B. Metodo A — Installazione tramite USB (ADB)

1. Sullo smartphone Android apri **Impostazioni → Informazioni sul telefono** e tocca **7 volte** su **Numero build** fino ad attivare le *Opzioni sviluppatore*.
2. Apri **Impostazioni → Sistema → Opzioni sviluppatore** e attiva **Debug USB**.
3. Collega il telefono al computer tramite cavo USB e autorizza il prompt *"Consenti debug USB?"* sullo schermo del telefono.
4. Verifica che il dispositivo sia riconosciuto:
   ```bash
   adb devices
   ```
5. Installa l'APK compilato:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

---

### C. Metodo B — Installazione Diretta File APK sullo Smartphone

1. Copia il file `app/build/outputs/apk/debug/app-debug.apk` nella memoria interna del telefono (es. cartella `Download`) tramite USB, scheda SD o trasferimento locale.
2. Apri il **File Manager** (es. *Files di Google* o *Archivio*) sullo smartphone e tocca `app-debug.apk`.
3. Se richiesto da Android, entra in **Impostazioni** dal popup e attiva **"Consenti da questa origine"** (*Installa app sconosciute*) per l'app File Manager utilizzata.
4. Conferma **Installa** e avvia **Arwen** in modalità completamente offline (anche in Modalità Aereo).

---

## 4. Guida Minima di Utilizzo

1. **Importazione di un Ebook (EPUB o PDF):**
   - Nella schermata **Libreria**, tocca il pulsante **`+ Importa Ebook (EPUB/PDF)`**.
   - Seleziona un file `.epub` (EPUB 2 o EPUB 3) o `.pdf` dalla memoria del dispositivo. Arwen conserva l'accesso persistente al file locale e ne estrae copertina, metadati e indice dei capitoli.
2. **Avvio della Lettura e Scelta Voce/Velocità:**
   - Tocca il libro importato (oppure usa la scheda evidenziata **Riprendi ascolto** per l'ultimo libro aperto).
   - Premi il pulsante centrale **Play** nei controlli in basso.
   - Usa i chip in basso per scegliere la voce italiana (**`Sara`** femminile o **`Nicola`** maschile) e regolare la velocità di narrazione tra **`0.75x`** e **`2.00x`**.
3. **Navigazione tra Capitoli/Sottocapitoli e Tap-to-Read:**
   - Tocca l'icona **Indice** (elenco puntato in alto a destra) per aprire il pannello gerarchico di **capitoli e sottocapitoli** e saltare direttamente a qualsiasi sezione.
   - Nella vista testo sincronizzata, **tocca qualsiasi frase o paragrafo** per avviare immediatamente la lettura vocale da quel punto.
   - L'icona **Auto-scorrimento** nella barra superiore abilita o disabilita lo scorrimento automatico del testo mentre ascolti.
4. **Ascolto in Background, Segnalibri, Sleep Timer e Salvataggio Automatico:**
   - Arwen continua la lettura anche a **schermo spento**, con controlli multimediali completi su **Lock Screen**, barra notifiche e pulsanti di **cuffie Bluetooth** (incluso *Smart Rewind* automatico di 2 secondi se riprendi dopo più di 5 minuti di pausa).
   - Usa i pulsanti **`-15s`** e **`+30s`** per salti rapidi.
   - Tocca **`Segnalibro`** per salvare la posizione corrente con una nota opzionale e l'icona **Segnalibri** in alto per rivederli o raggiungerli al volo.
   - Tocca **`Sleep`** per impostare lo spegnimento automatico dopo **15**, **30**, **60 minuti** oppure a **Fine capitolo corrente**.
   - L'avanzamento viene salvato automaticamente ogni **5 secondi** e al cambio di stato dell'app (`onPause`/`onStop`).
