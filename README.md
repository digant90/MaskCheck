# MaskCheck

MaskCheck uses the front camera to show whether the people in view are wearing a face mask. Each detected face gets a box labeled **Mask**, **No mask**, or **Unsure**, with a confidence score.

It is available as:
- an **iOS** app (SwiftUI, Vision, Core ML; iOS 17+)
- an **Android** app (Jetpack Compose, CameraX, ML Kit, TensorFlow Lite; Android 8.0+)

Both apps use the same MobileNetV2 classifier, so results should match between platforms.

## Privacy

Video is processed on the device and is never uploaded. The Android app does not request the internet permission, and the iOS app makes no network calls.

## How it works

1. The camera streams frames at 720p (iOS) or 4:3 (Android).
2. A face detector finds faces in each frame (Vision on iOS, ML Kit on Android).
3. Each face box is padded by 25% so the cheeks and chin are included, then stretched to 224×224.
4. The classifier returns a mask / no-mask probability. Below 60% confidence the result is **Unsure**.

## Requirements

- **iOS:** Xcode 26 or later, an iPhone or iPad running iOS 17+. The simulator has no camera, so use a real device.
- **Android:** Android 8.0 (API 26) or later with a front camera. Android Studio or the command-line SDK, and JDK 17.

## Build the iOS app

1. Open `MaskCheck.xcodeproj`.
2. In **Signing & Capabilities**, select your development team. For a free Apple ID, change the bundle identifier to something unique.
3. Select your iPhone and press Run.

The Core ML model (`MaskCheck/MaskClassifier.mlpackage`) is included in the repo. To regenerate it, see the export section below.

## Build the Android app

```bash
cd MaskCheckAndroid
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it on a phone with USB debugging enabled:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The TensorFlow Lite model is included in `app/src/main/assets/`.

## Model and export

The classifier is a MobileNetV2 face-mask model from [chandrikadeb7/Face-Mask-Detection](https://github.com/chandrikadeb7/Face-Mask-Detection) (MIT License). The export scripts convert it to:
- Core ML for iOS (`Scripts/export_mask_classifier.py`)
- TensorFlow Lite for Android (`Scripts/export_mask_tflite.py`)

Both scripts need the original weights in `TrainingData/`. The Core ML script downloads them automatically if they're missing. Since the checkpoint is Keras 2 HDF5, the scripts must run with the legacy Keras flag and the packages below:

```bash
python3 -m venv .venv
.venv/bin/pip install tensorflow coremltools tf-keras pillow
TF_USE_LEGACY_KERAS=1 .venv/bin/python Scripts/export_mask_classifier.py
TF_USE_LEGACY_KERAS=1 .venv/bin/python Scripts/export_mask_tflite.py
```

## Project layout

```
MaskCheck/                 iOS app (SwiftUI, Vision, Core ML)
MaskCheckAndroid/          Android app (Compose, CameraX, ML Kit, TFLite)
Scripts/                   Model export scripts
ThirdParty/                Upstream license for the model
TrainingData/              Original weights (not committed; see above)
```

## Limitations

- Accuracy depends on lighting, camera angle, and face size. Masks worn incorrectly or partly covered faces may be classified wrongly.
- The model is trained on a limited dataset and has not been independently validated.
- Not for medical, security, or access-control decisions.
- There are no automated tests yet. Changes should be checked on a real device.

## License

No license has been chosen for the app code yet, so all rights are reserved by the author until one is added. The classifier weights are MIT licensed; see `ThirdParty/FaceMaskDetection-LICENSE.txt` and `MaskCheckAndroid/app/src/main/assets/mask_classifier_LICENSE.txt`.
