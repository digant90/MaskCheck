#!/usr/bin/env python3
"""Export the mask classifier to TensorFlow Lite for the Android app.

Same checkpoint and preprocessing as export_mask_classifier.py (see that file):
input is a 224x224 RGB crop scaled to [-1, 1] (pixel / 127.5 - 1), output is a
2-way softmax with index 0 = mask and index 1 = no_mask.

Run with TF_USE_LEGACY_KERAS=1 (the checkpoint is Keras 2 HDF5).
"""

from __future__ import annotations

import shutil
from pathlib import Path

import tensorflow as tf

ROOT = Path(__file__).resolve().parents[1]
WEIGHTS = ROOT / "TrainingData" / "mask_detector.h5"
LICENSE = ROOT / "TrainingData" / "UPSTREAM_LICENSE"
ASSETS = ROOT / "MaskCheckAndroid" / "app" / "src" / "main" / "assets"
OUTPUT = ASSETS / "mask_classifier.tflite"


def main() -> None:
    keras_model = tf.keras.models.load_model(WEIGHTS, compile=False)
    converter = tf.lite.TFLiteConverter.from_keras_model(keras_model)
    # Float32 on purpose: avoids accuracy loss from quantization.
    tflite_model = converter.convert()

    ASSETS.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(tflite_model)
    shutil.copyfile(LICENSE, ASSETS / "mask_classifier_LICENSE.txt")
    print(f"Wrote {OUTPUT} ({OUTPUT.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
