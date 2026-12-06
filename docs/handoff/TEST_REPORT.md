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

After correction, both editions passed local `:app:preFossDebugBuild :app:prePlayDebugBuild -Pcraka.prebuiltNative=true --configuration-cache` twice: cache stored, then reused. This validates the buildscript with local prebuilt libraries; it does not establish full CI or device acceptance. The initial failed runs did not produce preview APKs; the corrected remote runs are documented below.

## Remote CI verified — 2026-12-05

Both corrected preview runs completed successfully at the exact source revisions below. The build jobs report success for JVM/OWL tests, native sanitizers, FOSS debug assembly, FOSS and Play lint, and upload of reports and debug APKs.

| Edition | Tested source | CI run | Preview APK artifact | Reports artifact |
| --- | --- | --- | --- | --- |
| Community | `ca0283f11b7b0486a899831a79f75019e7ea47a3` | [47536120228](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536120228) | [15939719238](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536120228/artifacts/15939719238) | [15940137817](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536120228/artifacts/15940137817) |
| Personal | `fc400e002e9d268dbddf43473471a8cd4053dfcb` | [47536123788](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536123788) | [15940044151](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536123788/artifacts/15940044151) | [15939919660](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536123788/artifacts/15939919660) |

Job status and artifact metadata were inspected; individual test XML counts and APK contents were not independently inspected. These are debug previews with CI signing, not compatible release updates. Physical S24 Ultra acceptance, latest UI visuals, ARM64 inference and installation/update scenarios remain open. This evidence applies only to the listed source revisions, not later changes.

## Linux workspace refresh — candidate change

Project shortcuts now refresh when the launcher resumes and clear when Linux is stopped or the launcher pauses, rather than retaining stale directory names. Device regression: create, rename and delete a project in Git/Files, return to Linux Home without changing the Linux mode, and verify that the first four shortcuts reflect the current directories. Stop Linux and verify that no stale project shortcut is actionable; restart Linux and verify that the list repopulates. Repeat with portrait/landscape and background/foreground transitions. This candidate has not yet been built or tested on a device.

## Explicit widget navigation and compact Linux layout — candidate

Explicit OWL page actions, workspace intents and Super+1–9 now switch out of Linux Workspace before requesting a widget page; the ordinary repeat-Home path still retains the selected desktop mode. On narrow screens Linux services and AI are placed before project shortcuts. The Linux scroll state survives drawer/panel composition changes, and its bottom inset uses the actual measured prompt-bar height and IME padding. The candidate includes navigation state regression tests. Not yet verified by a completed CI run or physical device. Manual checks: open a widget page via each explicit route, return to Linux via the header, scroll/open/close drawer, check the last row with the keyboard open, and verify portrait/landscape with large fonts.

## Hidden widget isolation and navigation readiness — candidate

The hidden Home pager no longer supplies widget locks or fullscreen/status-bar state while Linux Workspace is visible. Desktop switches deactivate embedded input and clear hidden editing/carry state. Explicit page requests wait up to two seconds for their target slot to become available instead of dropping a request made before the widget pager is loaded. Added a HomeLock regression test. Manual checks: open a fullscreen or locking widget, switch to Linux and verify the status bar and controls, switch back and check the widget; request a page during startup. This code has not been validated by a successful CI run.

CI run [47545626802](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47545626802) failed before Kotlin compilation: Gradle could not resolve the pinned org.jetbrains.kotlin.plugin.compose 2.5.0 plugin in Google, Maven Central or Gradle Plugin Portal. The version catalog and repositories are identical to the previously successful base run. No dependency downgrade or test bypass was applied; the next run will retest resolution and the candidate.

## Native test portability candidate and verified speech recovery

Run [47547159163](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547159163) built the preview and passed both lint tasks, but both ordinary and sanitizer JVM test executions crashed in host-vt.so (SIGILL at compiler_rt.memcpy.memcpyFast). A host library compiled with native CPU features and restored on a different runner is a plausible cause, not yet proven. The host-only Ghostty build now specifies a baseline CPU; the Android ARM64 target and all tests remain unchanged. The script hash invalidates the existing native dependency cache. A fresh CI run must confirm the fix. PR #2 speech recovery passed all CI steps in [47547463454](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547463454) and merged into develop at `77a3b5b87909f449f61ee836e5f322ff634394a8`. Physical device testing remains pending.

## Windows Sherpa AAR symlink repair — 2026-12-07

`scripts/fetch-sherpa.sh` now materializes tracked Sherpa AAR symlinks when a Windows checkout leaves them as regular text files. It resolves each link from the pinned Sherpa commit and fails clearly if the target is missing. The change was syntax-checked with Bash and exercised by a complete ARM64 Sherpa AAR build using the local Android NDK and CMake/Ninja toolchain; the resulting AAR contains `libsherpa-onnx-jni.so` and `libonnxruntime.so`.

| Edition | Check | Result |
|---|---|---|
| Community | `:app:testFossDebugUnitTest --tests '*AssistantSystemPlanTest*'` | 8 tests passed; test XML reports 0 failures, 0 errors, 0 skipped (Windows, JDK 17) |
| Community | `:app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug` | `BUILD SUCCESSFUL` (Windows, JDK 17, local Android SDK/NDK) |
| Community | Sherpa AAR ARM64 native outputs | Build completed; both expected shared libraries are present |

The `fossDebug` merged native output now takes `libonnxruntime.so` and `libsherpa-onnx-jni.so` from the freshly built AAR; their hashes match the AAR entries (`33847ad4…` and `5335e366…`, respectively). The APK contains the Sherpa JNI library byte-for-byte and the ONNX Runtime library after Android Gradle Plugin strips native debug symbols (`7a2fb92e…`, from `stripped_native_libs`). This confirms the duplicate `jniLibs` copies are excluded from packaging. It does not establish ABI/runtime compatibility on a device or successful Sherpa model inference. Physical ARM64 device testing and inference remain open.

The full JVM and OWL suites were not rerun in this session; the previously recorded failures above remain applicable. GitHub Actions for this change and the physical Galaxy S24 Ultra checks remain unverified. These results do not establish 1.0 Stable acceptance.
