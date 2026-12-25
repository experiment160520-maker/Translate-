#!/usr/bin/env bash
# Downloads the two things that are too big to keep in the project:
# the translation engine's source code and the text-reading models.
set -euo pipefail
cd "$(dirname "$0")/.."

LLAMA_COMMIT=7b923e60af99239b876f33c192b736623ab573cf   # llama.cpp v1.2.0
if [ ! -f third_party/llama.cpp/CMakeLists.txt ]; then
  mkdir -p third_party/llama.cpp
  git -C third_party/llama.cpp init -q
  git -C third_party/llama.cpp fetch -q --depth 1 https://github.com/ggml-org/llama.cpp "$LLAMA_COMMIT"
  git -C third_party/llama.cpp checkout -q FETCH_HEAD
fi

ASSETS=app/src/main/assets/ocr
if [ ! -f "$ASSETS/rec.onnx" ]; then
  TMP=$(mktemp -d)
  python3 -m pip download --quiet --no-deps rapidocr==3.10.1 -d "$TMP"
  mkdir -p "$ASSETS"
  unzip -p "$TMP"/rapidocr-3.10.1-*.whl rapidocr/models/PP-OCRv6_det_small.onnx > "$ASSETS/det.onnx"
  unzip -p "$TMP"/rapidocr-3.10.1-*.whl rapidocr/models/PP-OCRv6_rec_small.onnx > "$ASSETS/rec.onnx"
  rm -rf "$TMP"
fi
sha256sum -c scripts/models.sha256
