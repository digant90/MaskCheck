# MaskCheck — project notes for Claude

Live front-camera mask detector with two native apps that share one model:
- `MaskCheck/` — iOS 17+ SwiftUI app (Xcode project `MaskCheck.xcodeproj`, bundle id `com.maskcheck.app`).
- `MaskCheckAndroid/` — Android app (Kotlin, Jetpack Compose, CameraX, ML Kit face detection, TFLite). minSdk 26, compileSdk 35.
- `Scripts/` — model export. Both scripts read the same checkpoint.

No network use by design: the app declares no INTERNET permission and video never leaves the device. Keep it that way.

## Model pipeline (read before touching detection)

Source: MIT MobileNetV2 checkpoint from chandrikadeb7/Face-Mask-Detection, stored locally as `TrainingData/mask_detector.h5`. `TrainingData/` is gitignored, so it must be copied in on a fresh clone.

- Input: 224×224 RGB face crop, stretched (not letterboxed), scaled with `pixel / 127.5 - 1`.
- Output: 2-way softmax. Index 0 = mask, 1 = no_mask. Same order in both platforms.
- Decision rule (both platforms): confidence < 0.6 → "Unsure"; otherwise the top class.
- Face box is padded by 25% before classification (`paddedFaceBox`).

Regenerate artifacts (run from repo root; the checkpoint is Keras 2, so the legacy flag is required):

```
TF_USE_LEGACY_KERAS=1 .venv/bin/python Scripts/export_mask_classifier.py   # -> MaskCheck/MaskClassifier.mlpackage
TF_USE_LEGACY_KERAS=1 .venv/bin/python Scripts/export_mask_tflite.py       # -> MaskCheckAndroid/app/src/main/assets/mask_classifier.tflite
```

- The Core ML export is an ML Program, so the output is `.mlpackage`, not `.mlmodel`. Don't change it back to neuralnetwork: coremltools rejects that for an iOS 17 target.
- `.venv` needs `tf-keras` and `pillow` in addition to TensorFlow and coremltools.
- The `.h5` path is intentional. Keras 3 won't load the upstream `.model` filename.

## Build and run

iOS:
- Build without signing: `xcodebuild -project MaskCheck.xcodeproj -scheme MaskCheck -destination 'generic/platform=iOS' CODE_SIGNING_ALLOWED=NO build`
- Device runs need a development team and a unique bundle id. `com.maskcheck.app` may already be taken.
- The simulator has no camera, so detection can only be tested on a device.

Android:
- JDK 17 is required. Here it's at `/opt/homebrew/Cellar/openjdk@17/17.0.21.1/libexec/openjdk.jdk/Contents/Home`. Export `JAVA_HOME` before using Gradle.
- Debug APK: `cd MaskCheckAndroid && ./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
- SDK: `/opt/homebrew/share/android-commandlinetools` (platform 35, build-tools 35.0.0). `local.properties` points there and is gitignored.
- adb: `/opt/homebrew/share/android-commandlinetools/platform-tools/adb`. Phone must have USB debugging on and be authorized before it appears in `adb devices`.
- Gradle wrapper is 8.10.2, AGP 8.7.3, Kotlin 2.0.21.

## Code map

iOS:
- `Camera/CameraSession.swift` — capture session (720p, BGRA), frame delegate, lazy detector load. Caches a failed load so it isn't retried every frame.
- `Detection/MaskDetector.swift` — Vision face rectangles, then the Core ML classify request on each face.
- `Detection/FaceMaskResult.swift` — result model, decision colors, and `MaskGeometry` (padding, Vision→preview coordinate mapping, mirroring).
- `ContentView.swift` — camera preview, face overlay, status banner.

Android:
- `camera/MaskAnalyzer.kt` — per-frame pipeline: rotate to upright, ML Kit face detection, classify each padded crop.
- `detection/MaskClassifier.kt` — TFLite interpreter, preprocessing, `Prediction` type.
- `detection/MaskGeometry.kt` — same geometry as iOS, but with the origin already top-left. Android uses a normalized RectF.
- `MaskCheckViewModel.kt` — UI state (permission, results, failures), analysis executor.
- `ui/MaskCheckScreen.kt` — permission flow, CameraX binding, overlay, banner text.

The two platforms should stay in step. A change to geometry, thresholds, label text or the status-banner logic has to be made in both.

## Conventions and gotchas

- Coordinates: iOS Vision boxes are bottom-left origin. The Android boxes are top-left origin. `MaskGeometry` on each side handles this, so don't flip again.
- The front-camera preview is mirrored on both platforms, and the overlay X is mirrored to match.
- `TrainingData/`, `.venv/`, `build/`, `.gradle/`, `local.properties` and Xcode user state are gitignored. Never commit weights or keystores.
- Release signing: the keystore is not in the repo. Don't commit `.jks`/`.keystore` files.
- Commits use the repo identity `digant90 <digantp90@gmail.com>`.

## Known gaps

- No automated tests on either platform. Verify detection changes on a device.
- The Android app and the Android build have not been run on a phone yet.
- No app icon on Android (uses the default).
- Debug APK is about 73 MB because ML Kit and TFLite ship native libraries for all ABIs. Limiting to `arm64-v8a` is a planned fix.
