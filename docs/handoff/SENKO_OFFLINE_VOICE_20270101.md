# Senko offline neural voice candidate (0.9.10 preview source)

Base: `3ff55e9fe156945d7da36928d5758d41c66253dc` (`chatgpt/isolated-test-20261208`), application ID `io.craka.os.community.test20261208`, versionCode 27. This matches the screenshot's Senko popup implementation and quoted generic action/model error. This commit intentionally does **not** change package/version/signing, ship an APK, modify stable, or claim a compatible update. An integrated release must keep the actual installed application ID and its signing certificate, use a greater versionCode, and retain all current application data and model files.

## Implementation
- Existing Sherpa-ONNX Supertonic 3 INT8 neural TTS supports Russian and English, five female voice styles F1–F5. Senko defaults to F1 and a modestly softer rate (.864x); preferences that explicitly request clear tone remain intact. Users can preview and cycle the five styles. This is a general synthetic voice, not an imitation of a particular actor.
- Senko profile uses only `Speaker.speakLocally` from full AssistantActivity and system VoiceInteractionSession. No automatic Android TTS or network service fallback on missing/disabled model, unsupported language/device, power/thermal guard, busy playback, timeout or synthesis error. Text remains visible; select the local model in settings. Other explicitly selected profiles retain their existing behavior. STT unchanged.
- Setup can explicitly download the existing model once or import a local, SHA-256-verified ZIP via the Android file picker (only standard local storage/documents authorities are accepted). No inference triggers an installation or network request. Files are staged in the app-private model directory, all verified before installation, and moved individually using same-volume atomic replacement. Existing settings and other model data are not wiped. Download/delete arbitration remains serialized.
- `VerifiedModelZip` rejects extra, duplicate, traversal, missing, oversized, wrong-sized and wrong-hash entries. No model file contents are logged. The existing pinned catalog of expected hashes and sizes is used. Importing an incorrect ZIP preserves previously installed files.

## Preparing the archive
Use the trusted Sherpa conversion [model files](https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/tree/main) (see the [model description](https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11)). Create a ZIP containing precisely these seven files at the root, or under the single `supertonic-3-tts-int8/` directory, with no extras:

- duration_predictor.int8.onnx
- text_encoder.int8.onnx
- vector_estimator.int8.onnx
- vocoder.int8.onnx
- tts.json
- unicode_indexer.bin
- voice.bin

Save it to device internal storage or Downloads, open Senko settings, choose "Import local voice ZIP", select the ZIP, preview each female style in Russian and keep the preferred one. 145,295,768 bytes of weights; staging requires spare storage. Explicit download in assistant settings is also possible. Weights remain outside source/APK; Supertonic weights are described by their publisher as OpenRAIL-M, code MIT; Sherpa-ONNX code Apache 2.0. Respect model terms. The integrated app already has network-enabled features; this code only establishes the local TTS route, not a network-denied launcher UID.

## Checks completed
- OpenJDK 21.0.13.1 in a source-mode in-memory harness ran the actual Java archive validation code and test bodies: four groups / 12 archive scenarios passed. This is not the Android Gradle/JVM suite. All 15 locale XML files parsed with 11 matching resource keys and every new Kotlin resource reference resolved statically. Kotlin/Android build, model inference, and device audio remain unverified.

## Acceptance
- JVM tests: `./gradlew :app:testFossDebugUnitTest --tests '*VerifiedModelZipTest*' --tests '*SenkoVoicePolicyTest*'`
- Compile/lint `./gradlew :app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug` with the repo's pinned Sherpa build and Android SDK.
- On actual S24 Ultra: import or install model; preview five voices, test Russian/English and both full assistant / compact popup in airplane mode; test missing file, disabled model, battery saver, heat, busy playback, cancellation, incoming call, rotation and closing. Verify no packet transmission from the TTS interaction, that text remains visible on failures, and that no stale speech plays after closing. Character quality, prosody, latency and resource usage require listening/measurement on the device; no claim of training a new voice.
