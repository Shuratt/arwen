#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK_PATH="${1:-$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk}"
MERGED_MANIFEST="$ROOT_DIR/app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml"

if [[ ! -f "$APK_PATH" ]]; then
  echo "ERRORE: APK non trovato in $APK_PATH" >&2
  exit 1
fi

if [[ ! -f "$MERGED_MANIFEST" ]]; then
  echo "ERRORE: Merged AndroidManifest.xml non trovato in $MERGED_MANIFEST" >&2
  exit 1
fi

echo "==> [1/3] Audit Merged AndroidManifest.xml (zero-network policy)..."
if grep -q "android.permission.INTERNET" "$MERGED_MANIFEST"; then
  echo "❌ FALLITO: Trovato permesso android.permission.INTERNET nel merged manifest!" >&2
  grep -n "INTERNET" "$MERGED_MANIFEST" >&2
  exit 1
fi
echo "✅ OK: Nessun permesso android.permission.INTERNET presente nel merged manifest."

echo "==> [2/3] Audit contenuti APK ($APK_PATH)..."
APK_LISTING="$(unzip -l "$APK_PATH")"

REQUIRED_ENTRIES=(
  "assets/kokoro/model.int8.onnx"
  "assets/kokoro/voices.bin"
  "assets/kokoro/tokens.txt"
  "assets/kokoro/espeak-ng-data/"
  "lib/arm64-v8a/libonnxruntime.so"
  "lib/arm64-v8a/libsherpa-onnx-jni.so"
)

for entry in "${REQUIRED_ENTRIES[@]}"; do
  if ! grep -q "$entry" <<< "$APK_LISTING"; then
    echo "❌ FALLITO: Risorsa obbligatoria mancante nell'APK: $entry" >&2
    exit 1
  fi
  echo "  ✔ $entry"
done

echo "==> [3/3] Verifica ABI esclusivamente arm64-v8a..."
NON_ARM64="$(echo "$APK_LISTING" | awk '{print $4}' | grep '^lib/' | grep -v '^lib/arm64-v8a/' || true)"
if [[ -n "$NON_ARM64" ]]; then
  echo "❌ FALLITO: Trovate librerie native non arm64-v8a nell'APK:" >&2
  echo "$NON_ARM64" >&2
  exit 1
fi
echo "✅ OK: Solo arm64-v8a presente in lib/."
echo ""
echo "🎉 Audit offline completato con successo!"
