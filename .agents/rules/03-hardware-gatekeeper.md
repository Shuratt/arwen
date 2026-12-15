# Regola 03 — Hardware Gatekeeper Bloccante

1. **Valutazione Immediata all'Avvio:**
   - `MainActivity` esegue `DeviceCapabilityGate.evaluate()` prima di consentire l'accesso a `LibraryScreen` o al motore TTS.
2. **Soglie Obbligatorie (Build-Time e Runtime):**
   - **ABI:** esclusivamente `arm64-v8a` (`ndk { abiFilters += listOf("arm64-v8a") }`).
   - **OS:** Android 10+ (`minSdk = 29`, `Build.VERSION.SDK_INT >= 29`).
   - **RAM fisica:** `ActivityManager.MemoryInfo.totalMem >= 5_500_000_000L` (6 GB nominali).
   - **CPU:** `Runtime.getRuntime().availableProcessors() >= 6`.
   - **Storage libero interno:** `StatFs(filesDir.absolutePath).availableBytes >= 500L * 1024 * 1024` (500 MB).
3. **Comportamento su Dispositivo Non Compatibile:**
   - Mostrare esclusivamente la schermata bloccante `IncompatibleDeviceScreen` con tabella comparativa (Requisito Minimo vs Valore Rilevato, esito per ciascun controllo) e pulsante **Chiudi applicazione** (`finishAffinity()`).
   - Nessuna opzione di "continua comunque" o modalità degradata.
