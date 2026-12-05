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
