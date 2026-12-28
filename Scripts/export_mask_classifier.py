#!/usr/bin/env python3
"""Export MaskClassifier.mlpackage from the MIT MobileNetV2 mask checkpoint.

Run with TF_USE_LEGACY_KERAS=1: the checkpoint is Keras 2 HDF5 and needs tf-keras.

Source weights: https://github.com/chandrikadeb7/Face-Mask-Detection
License: MIT (Copyright (c) 2021 chandrikadeb7). Redistribution keeps that notice.

The Keras head is a 2-way softmax. Index 0 is mask, index 1 is no mask
(see detect_mask_image.py: `(mask, withoutMask) = model.predict(face)[0]`).
Training resized each face to 224×224 and applied MobileNetV2 preprocess_input,
which is `pixel / 127.5 - 1`.
"""

from __future__ import annotations

import sys
import urllib.request
from pathlib import Path

import coremltools as ct
import tensorflow as tf

ROOT = Path(__file__).resolve().parents[1]
VENDOR = ROOT / "TrainingData"
# Upstream ships this HDF5 file as `mask_detector.model`; Keras 3 only loads HDF5 with an .h5 extension.
WEIGHTS = VENDOR / "mask_detector.h5"
LICENSE = VENDOR / "UPSTREAM_LICENSE"
OUTPUT = ROOT / "MaskCheck" / "MaskClassifier.mlpackage"

WEIGHTS_URL = (
    "https://github.com/chandrikadeb7/Face-Mask-Detection/raw/master/mask_detector.model"
)
LICENSE_URL = (
    "https://raw.githubusercontent.com/chandrikadeb7/Face-Mask-Detection/master/LICENSE"
)


def download(url: str, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    if destination.exists() and destination.stat().st_size > 0:
        return
    print(f"Downloading {url}")
    urllib.request.urlretrieve(url, destination)


def require_mit_license(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "MIT License" not in text or "chandrikadeb7" not in text:
        raise SystemExit(f"Refusing to export: {path} is not the expected MIT license")


def main() -> None:
    download(WEIGHTS_URL, WEIGHTS)
    download(LICENSE_URL, LICENSE)
    require_mit_license(LICENSE)

    keras_model = tf.keras.models.load_model(WEIGHTS, compile=False)
    input_name = keras_model.inputs[0].name.split(":")[0]
    print(f"Keras input: {input_name} {keras_model.inputs[0].shape}")

    image_input = ct.ImageType(
        name=input_name,
        shape=(1, 224, 224, 3),
        scale=1 / 127.5,
        bias=[-1, -1, -1],
        color_layout=ct.colorlayout.RGB,
    )
    classifier = ct.ClassifierConfig(
        class_labels=["mask", "no_mask"],
        predicted_feature_name="classLabel",
    )

    mlmodel = ct.convert(
        keras_model,
        convert_to="mlprogram",
        inputs=[image_input],
        classifier_config=classifier,
        minimum_deployment_target=ct.target.iOS17,
    )
    spec = mlmodel.get_spec()
    spec.description.metadata.shortDescription = (
        "Classifies a face crop as mask or no_mask"
    )
    spec.description.metadata.author = (
        "Converted from chandrikadeb7/Face-Mask-Detection (MIT)"
    )
    spec.description.metadata.license = "MIT"
    spec.description.metadata.versionString = "1.0"
    mlmodel = ct.models.MLModel(spec, weights_dir=mlmodel.weights_dir)

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    mlmodel.save(str(OUTPUT))
    print(f"Wrote {OUTPUT}")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"Export failed: {exc}", file=sys.stderr)
        raise
