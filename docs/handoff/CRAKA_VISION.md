# CRAKA Vision — offline candidate

This is the Personal-branch first vertical slice, not a released APK or a verified S24 Ultra feature. It adds a fixed Vision entry to the existing CRAKA Home work cards. The companion module is a separate Android application (`io.craka.os.vision`), not a process sharing the network-enabled launcher UID. The launcher sends an explicit start intent with no media, prompt or extras. If the companion is missing, the launcher explains that it must be installed. The existing AI Core, VanyaAI, Linux endpoint and external providers are not used.

## Build and installation

Prepare the repository's existing Gradle/JDK/Android SDK 37.1 environment (see BUILD_GUIDE). Build the preview and run targeted tests without changing a release branch:

```sh
./gradlew :vision:testDebugUnitTest :vision:assembleDebug :vision:verifyDebugVisionPrivacy
./gradlew :app:assembleFossDebug
```

Install the companion preview on your own test device alongside the matching launcher build. Android signing must remain compatible for updating the launcher; do not uninstall its existing data or substitute a debug-signed APK for an installed production build. APKs are not committed. To inspect the merged package before installing, run SDK `apkanalyzer manifest permissions vision/build/outputs/apk/debug/vision-debug.apk` and ensure it contains CAMERA but no INTERNET, ACCESS_NETWORK_STATE, ACCESS_LOCAL_NETWORK or RECORD_AUDIO. The build's merged-manifest check must pass, not just the source manifest. Verify the app does not share a UID or expose a content provider.

## Model preparation (one-time, no in-app download)

Use an official compatible TFLite object detector with embedded task metadata, e.g. EfficientDet-Lite0 from the [MediaPipe object detector model catalog](https://developers.google.com/edge/mediapipe/solutions/vision/object_detector). Download it outside Vision and select the local file through the Import model button. No network or provider-based download code exists in Vision; the file chooser requests local files only. A document provider can still disregard Android's local-only hint, so select from the device's internal storage, not a cloud provider.

Import is capped at 128 MiB, checks the TFL3 identifier, initializes the MediaPipe CPU object detector before atomically replacing a previous model and copies only the chosen model into the private application directory. This is format/inference initialization validation, not a provenance signature; only import models from a trusted source. MediaPipe SDK 0.10.32 and CameraX 1.5.2 are pinned; model assets are not redistributed.

## Implemented code and limits

- Scan: CameraX rear-camera preview, snapshots from the displayed preview (not saved), bounded downscale at 640 pixels maximum dimension, real MediaPipe CPU inference, boxes and available class labels. Russian labels are local translations for common COCO classes. The confidence filter is 0.55; no supported objects appears explicitly. The standard detector covers a limited class catalog, not arbitrary electronic components.
- Edges: actual 2D luminance Sobel gradients on the sampled image; no model required. Transparent tape, highlights and textured backgrounds can be ambiguous. It does not identify a tape end or estimate surface height or micrometers. This is not a 3D AR anchor or calibrated measuring instrument.
- Both modes use a single worker, bounded sampling (no frame queue), clear old results, stop on severe thermal state, lower sampling frequency on power saver/moderate thermal state, stop the camera on leaving the screen and do not save or send frames. Preview bitmap sampling and CPU runtime latency, heat and dropped results need physical measurement. Screenshots are disabled by FLAG_SECURE in the companion.
- The APK declares no INTERNET or recording permission after manifest merge. No cloud fallback, HTTP, microphone, shared UID, on-disk frame or prompt storage, background service or telemetry code was added. This claim must be verified against the built APK and device. The installed launcher retains its independently existing network functionality.
- Qwen3-VL/llama.cpp multimodal, question answering, speech recognition/synthesis, true contour tracking and AR measurements are not yet implemented. Existing CoreInference is text-only and can connect to private LAN endpoints; do not reuse it for the strict offline requirement without a separate no-network native runtime. A possible future design is Qwen3-VL 2B Q4 + a matched mmproj in the same no-network companion UID, user-initiated local model import, and local STT/TTS.

## Test matrix (physical acceptance still pending)

1. Launch via CRAKA Home Vision button; test missing companion, install companion, launch again. Verify launcher and Vision have distinct app UIDs and no camera permission is required for launcher.
2. First use: deny camera; idle and denied message must appear; grant only in companion. Press Scan without weights; explicit model-needed state. Press Edges, see live contours, then Stop; camera privacy indicator should stop.
3. Import trusted compatible model. In airplane mode detect a bottle, chair and phone; no fake text when no supported item is present. Try a corrupt/oversize file; previous model remains intact. Compare stable boxes to objects in both portrait and landscape (reopen Scan after rotation).
4. Move quickly; old overlay clears; no old frame is displayed after Stop/back/rotation. Test repeated launch and close, lock screen, permission revocation, power saver, thermal state, and fold/resized DeX window. Measure cadence, latency, memory, heat and battery on S24 Ultra (none measured so far).
5. Inspect manifest, permission dump and airplane-mode operation; run UID-level network monitoring while camera is active. There must be no DNS/socket requests from the Vision UID, including model import from a local file.
6. Targeted pure Java tests cover flat images, vertical boundaries, immutability, narrow images, incorrect buffer sizes, overflow/oversize frames and malformed TFLite header. Android build/unit suite and physical acceptance remain required before release.

Sources: [CameraX PreviewView](https://developer.android.com/reference/androidx/camera/view/PreviewView), [MediaPipe object detector](https://developers.google.com/edge/mediapipe/solutions/vision/object_detector), [MediaPipe BaseOptions](https://developers.google.com/edge/api/mediapipe/java/com/google/mediapipe/tasks/core/BaseOptions.Builder).

## UI/privacy follow-up

Added a rationale and explicit settings recovery action for camera denial. First permission request remains explicit; hard denial no longer loops a permission dialog. Opening settings never starts the camera automatically. Controls wrap/stack for large font, use a separately scrolling right-side panel on wider landscape and a scrolling lower panel in portrait, and preserve 48dp minimum targets. Latest visible result can be explicitly announced via accessibility; unchanged results do not continually update the live region. Stop hides the camera preview, no retained frame displayed. Model picker cancellation preserves the current model, and interrupted temporary model imports are cleaned on startup. These are source changes pending Android/device verification.
