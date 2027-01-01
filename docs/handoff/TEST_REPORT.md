# Test report — 2026-12-05

Evidence is limited to named runs from this development session; no claim of complete spec acceptance.

| Edition | Check | Result |
|---|---|---|
| Community | Targeted app JVM tests (BootstrapRecovery, Pager, HardcodedText, CommentPolicy) | 15 tests passed, Gradle success (Windows; safe.directory scoped to command) |
| Community | `assembleFossDebug`, `lintFossDebug`, `lintPlayDebug` | Tasks completed successfully in recorded build |
| Personal | `assembleFossDebug`, `lintFossDebug`, `lintPlayDebug` | Tasks completed successfully; FOSS debug build produced |
| Personal | CorePolicy, Pager, HardcodedText, CommentPolicy | 20 tests passed on final re-run (0 failures), after lowering stale comment baseline entries. Initial failure retained in local log |
| Personal | Physical device / model inference / profile auth | Not tested |
| Community | Earlier Linux direct JUnit snapshot | 547 passed, 4 assumption-skipped, 0 failed on earlier source snapshot; not identical to current final diff |
| Community | Earlier ASan/UBSan native direct JUnit | 9 passed, 3 assumption-skipped, 0 failed; earlier source snapshot |
| Community | Windows full suite | 28 failures / 34 skipped of 546 in POSIX-oriented harness; not a passing suite |

Build logs at generation time were local work files and are not test artifacts until the GitHub workflow uploads them. Check Actions on both development branches. CI artifact and device/runtime claims must be updated only after the new workflow run is inspected.

## CI correction — 2026-12-05
Both initial preview runs failed (Community 47531055932; Personal 47532010951) during configuration-cache serialization of preBuild actions. The sherpa check captured a Gradle script property; it now captures a task-local boolean. Freshness checks and configuration caching remain enabled.

After correction, both editions passed local `:app:preFossDebugBuild :app:prePlayDebugBuild -Pcraka.prebuiltNative=true --configuration-cache` twice: cache stored, then reused. This validates the buildscript with local prebuilt libraries; it does not establish full CI or device acceptance. Full remote rerun is pending. No current preview APK is available from the failed runs.

## AI Core model transfer cancellation — candidate (Personal)

Model transfers check cancellation immediately after a blocking read, including EOF, before appending bytes; they validate the initial offset and remaining size without overflow. Download publication checks the expected file size and SHA-256, then checks cancellation again before deleting a failed partial or publishing the model. Imported models check cancellation before atomic publication. Existing model paths, catalog and credentials are unchanged. Added four JVM regression tests for resume bounds, oversized input, invalid offsets and cancellation during a read. No completed CI or ARM64 runtime evidence yet for this candidate. On device, pause during transfer and during hash verification, restart and verify that the partial file is retained, no incomplete final GGUF is present and resuming reaches a verified model.

## Offline Vision candidate (2027-01-01)

- OpenJDK 21 source-file harness compiled and executed the actual pure Java `EdgeMap` and `ModelFormat` sources (package declaration stripped only for a combined temporary harness): 8 checks passed (flat scene, vertical boundary + source immutability, narrow image, invalid length, integer overflow/oversize, valid TFL3 header, malformed header, truncated read). This was not an Android Gradle/JUnit run. The available runtime did not support `--source 17`; default Java 21 was used for the successful check.
- Cloud environment lacks Android SDK, Gradle and adb; Android assembly, lint, dependency resolution, merged final manifest, actual camera/TFLite and device tests were NOT run. Run `:vision:testDebugUnitTest :vision:assembleDebug :vision:verifyDebugVisionPrivacy` and `:app:assembleFossDebug` before testing on S24 Ultra. No APK or stable release produced.
- Static source preflight (Python): XML parses, both companion resource locales complete, Java resource references resolve to the source catalog, launcher entry occurs once, no network APIs imported by activity, only CAMERA positive in source manifest and no shared UID/provider. This is not a merged APK check.

## Vision UI follow-up (2027-01-01)

- OpenJDK 21 temporary harness compiled the actual production `PermissionRecovery` source: 4 checks passed for first request, denied-with-rationale, permanently denied settings path and rationale when persisted marker is stale. Android permission callbacks, actual rendering/large fonts, camera state and accessibility announcements remain device acceptance items.

## Vision local visual Q&A candidate (2027-01-01)

- Production Java `QuestionPolicy` compiled and executed in a temporary OpenJDK 21 source harness: 24 individual assertions passed (container header, storage/model bounds and reserve, memory/battery/thermal policy, prompt length/default, transparent/dark sample rejection). This does not execute Android or native inference. Actual JUnit tests cover the same policy groups.
- Java compiler parse-only via JavacTask parsed the three changed production Java files without syntax errors; imports/types were not resolved. Android assembly, Kotlin compilation against the pinned Maven AAR, dependency/merged manifest check, physical camera and native LiteRT-LM visual Q&A have not run. No model was downloaded or trained; no APK/release produced.
- Static Python preflight: matching localized resources, all Java resource references, pinned SDK calls with actual image bytes and no text-only fallback, source manifest camera-only, process-wide imports lock and no external network APIs in the new Activity/wrapper passed. Merged APK is not implied by this check.
