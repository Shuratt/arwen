#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TTS_MAIN_DIR="$ROOT_DIR/core/tts/src/main"
JNI_ARM64_DIR="$TTS_MAIN_DIR/jniLibs/arm64-v8a"
KOTLIN_API_DIR="$TTS_MAIN_DIR/java/com/k2fsa/sherpa/onnx"
KOKORO_ASSETS_DIR="$TTS_MAIN_DIR/assets/kokoro"

SHERPA_VERSION="${SHERPA_VERSION:-v1.13.8}"
ANDROID_ARCHIVE="sherpa-onnx-${SHERPA_VERSION}-android.tar.bz2"
ANDROID_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/${SHERPA_VERSION}/${ANDROID_ARCHIVE}"
TTS_KT_URL="https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/${SHERPA_VERSION}/sherpa-onnx/kotlin-api/Tts.kt"

KOKORO_MODEL_NAME="kokoro-int8-multi-lang-v1_0"
KOKORO_ARCHIVE="${KOKORO_MODEL_NAME}.tar.bz2"
KOKORO_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/${KOKORO_ARCHIVE}"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo "==> [1/4] Preparazione directory in $TTS_MAIN_DIR"
mkdir -p "$JNI_ARM64_DIR" "$KOTLIN_API_DIR" "$KOKORO_ASSETS_DIR"

echo "==> [2/4] Download wrapper Kotlin ufficiale Sherpa-ONNX (${SHERPA_VERSION})..."
curl -fL --retry 3 "$TTS_KT_URL" -o "$KOTLIN_API_DIR/Tts.kt"

echo "==> [3/4] Download librerie native arm64-v8a (${ANDROID_ARCHIVE})..."
curl -fL --retry 3 "$ANDROID_URL" -o "$TMP_DIR/$ANDROID_ARCHIVE"
tar -xjf "$TMP_DIR/$ANDROID_ARCHIVE" -C "$TMP_DIR"

ARM64_SRC="$(find "$TMP_DIR" -type d -name "arm64-v8a" | head -n 1)"
if [[ -z "$ARM64_SRC" ]]; then
  echo "ERRORE: Directory arm64-v8a non trovata nell'archivio $ANDROID_ARCHIVE" >&2
  exit 1
fi

rm -f "$JNI_ARM64_DIR"/*.so
cp -f "$ARM64_SRC"/*.so "$JNI_ARM64_DIR/"

if [[ ! -f "$JNI_ARM64_DIR/libsherpa-onnx-jni.so" || ! -f "$JNI_ARM64_DIR/libonnxruntime.so" ]]; then
  echo "ERRORE: Librerie .so richieste mancanti in $JNI_ARM64_DIR" >&2
  ls -la "$JNI_ARM64_DIR"
  exit 1
fi

echo "==> [4/4] Download modello neurale Kokoro (${KOKORO_ARCHIVE})..."
curl -fL --retry 3 "$KOKORO_URL" -o "$TMP_DIR/$KOKORO_ARCHIVE"
tar -xjf "$TMP_DIR/$KOKORO_ARCHIVE" -C "$TMP_DIR"

KOKORO_SRC="$TMP_DIR/$KOKORO_MODEL_NAME"
if [[ ! -d "$KOKORO_SRC" ]]; then
  KOKORO_SRC="$(find "$TMP_DIR" -maxdepth 2 -type f -name "model.int8.onnx" -exec dirname {} \; | head -n 1)"
fi

if [[ -z "$KOKORO_SRC" || ! -f "$KOKORO_SRC/model.int8.onnx" ]]; then
  echo "ERRORE: File model.int8.onnx non trovato nell'archivio $KOKORO_ARCHIVE" >&2
  exit 1
fi

rm -rf "$KOKORO_ASSETS_DIR"
mkdir -p "$KOKORO_ASSETS_DIR"

cp -f "$KOKORO_SRC/model.int8.onnx" "$KOKORO_ASSETS_DIR/"
cp -f "$KOKORO_SRC/voices.bin" "$KOKORO_ASSETS_DIR/"
cp -f "$KOKORO_SRC/tokens.txt" "$KOKORO_ASSETS_DIR/"
cp -R "$KOKORO_SRC/espeak-ng-data" "$KOKORO_ASSETS_DIR/"

echo "v1.0-int8-it" > "$KOKORO_ASSETS_DIR/.kokoro_asset_version"

echo ""
echo "✅ Asset incorporati con successo:"
ls -lh "$JNI_ARM64_DIR"
ls -lh "$KOKORO_ASSETS_DIR"
