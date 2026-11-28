#!/usr/bin/env bash
# Downloads the small picture models ZT Camera bundles, all run on the phone:
# - MediaPipe's EfficientNet-Lite0 image classifier (int8, Apache 2.0), trained on ImageNet's
#   1,000 kinds of things, for searching the Private vault by what is in a photo. Its label
#   list is packed inside the model file and copied out next to it.
# - MediaPipe's BlazeFace short-range face detector (float16, Apache 2.0), for blurring faces
#   before a photo is shared.
# - MediaPipe's palm detector (lite, Apache 2.0), for the hands-free shutter.
# Each file must match its SHA-256 in tool/vision_model.sha256.
set -euo pipefail
cd "$(dirname "$0")/.."
URL=https://storage.googleapis.com/mediapipe-models/image_classifier/efficientnet_lite0/int8/1/efficientnet_lite0.tflite
OUT=android/capture/src/main/assets/vision
MODEL="$OUT/efficientnet_lite0.tflite"
mkdir -p "$OUT"
if [ ! -s "$MODEL" ]; then
  curl -fsSL --retry 4 -o "$MODEL.part" "$URL"
  mv "$MODEL.part" "$MODEL"
fi
sum=$(sha256sum "$MODEL" | cut -d' ' -f1)
want=$(grep -E ' efficientnet_lite0.tflite$' tool/vision_model.sha256 | cut -d' ' -f1)
if [ "$want" != "$sum" ]; then
  echo "::error::efficientnet_lite0.tflite hash $sum does not match the pinned $want"
  rm -f "$MODEL"
  exit 1
fi
# The labels, one per line, in the order of the model's 1,000 outputs.
unzip -p "$MODEL" labels_without_background.txt > "$OUT/labels.txt"
lines=$(wc -l < "$OUT/labels.txt")
if [ "$lines" -ne 1000 ]; then
  echo "::error::expected 1000 labels in the model, found $lines"
  exit 1
fi
echo "efficientnet_lite0.tflite $(stat -c %s "$MODEL") bytes, sha256 $sum, $lines labels"

FACE_URL=https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite
FACE="$OUT/blaze_face_short_range.tflite"
if [ ! -s "$FACE" ]; then
  curl -fsSL --retry 4 -o "$FACE.part" "$FACE_URL"
  mv "$FACE.part" "$FACE"
fi
sum=$(sha256sum "$FACE" | cut -d' ' -f1)
want=$(grep -E ' blaze_face_short_range.tflite$' tool/vision_model.sha256 | cut -d' ' -f1)
if [ "$want" != "$sum" ]; then
  echo "::error::blaze_face_short_range.tflite hash $sum does not match the pinned $want"
  rm -f "$FACE"
  exit 1
fi
echo "blaze_face_short_range.tflite $(stat -c %s "$FACE") bytes, sha256 $sum"

# MediaPipe's palm detector (lite, Apache 2.0), for the hands-free shutter: hold up a hand and a
# photo is taken after a short countdown.
PALM_URL=https://storage.googleapis.com/mediapipe-assets/palm_detection_lite.tflite
PALM="$OUT/palm_detection_lite.tflite"
if [ ! -s "$PALM" ]; then
  curl -fsSL --retry 4 -o "$PALM.part" "$PALM_URL"
  mv "$PALM.part" "$PALM"
fi
sum=$(sha256sum "$PALM" | cut -d' ' -f1)
want=$(grep -E ' palm_detection_lite.tflite$' tool/vision_model.sha256 | cut -d' ' -f1)
if [ "$want" != "$sum" ]; then
  echo "::error::palm_detection_lite.tflite hash $sum does not match the pinned $want"
  rm -f "$PALM"
  exit 1
fi
echo "palm_detection_lite.tflite $(stat -c %s "$PALM") bytes, sha256 $sum"
