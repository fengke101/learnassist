#!/usr/bin/env bash
# 拉取浏览器端本地模型运行所需的几类文件（都不进 git，跑一次就够）：
#   1. onnxruntime 的 wasm + 胶水 mjs —— 从 node_modules 复制
#   2. embedding / whisper 模型权重 —— 从 hf-mirror 下载
#   3. Tesseract OCR 的 worker / core / 中文语言包 —— 从 node_modules 复制
#
# 为什么不用 CDN：hf-mirror 的 307 只允许 huggingface.co 这个源，浏览器直连会被 CORS 拦；
# jsdelivr 在部分网络下不通。放到同源 public/ 下之后离线也能用。
set -euo pipefail
cd "$(dirname "$0")/../frontend"

echo "[1/4] 复制 onnxruntime 的 wasm 与 mjs"
mkdir -p public/ort src/ort
cp node_modules/onnxruntime-web/dist/*.wasm public/ort/
cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.mjs public/ort/
cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.asyncify.mjs src/ort/
cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.mjs src/ort/

echo "[2/4] 下载 embedding 模型 Xenova/all-MiniLM-L6-v2（约 23MB）"
BASE="https://hf-mirror.com/Xenova/all-MiniLM-L6-v2/resolve/main"
# 模型权重放后端 data/models（运行时由 Spring Boot 的 /models/** 提供，单机单端口）
D="../backend/data/models/Xenova/all-MiniLM-L6-v2"
mkdir -p "$D/onnx"
for f in config.json tokenizer.json tokenizer_config.json; do
  curl -sL -o "$D/$f" "$BASE/$f"
  echo "  $f  $(wc -c < "$D/$f") 字节"
done
curl -sL -o "$D/onnx/model_quantized.onnx" "$BASE/onnx/model_quantized.onnx"
echo "  model_quantized.onnx  $(wc -c < "$D/onnx/model_quantized.onnx") 字节"

echo "[3/4] 下载语音识别模型 Xenova/whisper-tiny（约 40MB）"
WBASE="https://hf-mirror.com/Xenova/whisper-tiny/resolve/main"
WD="../backend/data/models/Xenova/whisper-tiny"
mkdir -p "$WD/onnx"
for f in config.json tokenizer.json tokenizer_config.json generation_config.json preprocessor_config.json; do
  curl -sL -o "$WD/$f" "$WBASE/$f"
  echo "  $f  $(wc -c < "$WD/$f") 字节"
done
for f in encoder_model_quantized.onnx decoder_model_merged_quantized.onnx; do
  curl -sL -o "$WD/onnx/$f" "$WBASE/onnx/$f"
  echo "  onnx/$f  $(wc -c < "$WD/onnx/$f") 字节"
done

echo "[4/4] 复制 Tesseract OCR 运行时与中文语言包"
mkdir -p public/tesseract/core public/tesseract/lang
cp node_modules/tesseract.js/dist/worker.min.js public/tesseract/
for f in tesseract-core-relaxedsimd-lstm tesseract-core-simd-lstm tesseract-core-lstm; do
  cp "node_modules/tesseract.js-core/${f}.wasm.js" public/tesseract/core/
  cp "node_modules/tesseract.js-core/${f}.wasm" public/tesseract/core/
done
cp node_modules/@tesseract.js-data/chi_sim/4.0.0_best_int/chi_sim.traineddata.gz public/tesseract/lang/

echo "完成。"
