# Publication checkpoint — 2026-12-05

Both edition branches were pushed and their remote SHAs verified:

| Edition | Branch | Source checkpoint | Version |
| --- | --- | --- | --- |
| Community | develop | 7d484d427cbad59d7421c48f9548408bb2f9888c | 0.6.1-community (10) |
| Personal | develop-personal | 1cac9f28d2d124904c770a8673522353c95fc733 | 0.5.0-personal (9) |

Stable main remained 1d5a8707fec793ad68d8b6da4d7a262fd4137ee7. No force push or remote history rewrite was used. Later documentation commits may advance these branches.

Full Community history (18 commits) and staged source trees were scanned with gitleaks 8.30.1 with no findings. Personal outgoing history (7 commits relative to main, including sanitized archive patch) was scanned with no findings. Manual privacy review replaced personal business addresses and identity in the public Personal snapshot and full specification copies. Old private Personal history is preserved locally and deliberately not pushed. Private properties and signing keys are excluded. A clean scanner result does not prove the absence of every possible sensitive datum.

Older unfinished eight-file Personal changes are retained as `docs/handoff/archive/older-personal-work.patch` in develop-personal. The active source is the newer Personal candidate; compare the patch before selectively porting anything.

Observed CI on source checkpoints:
- [Community run](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47531055932): failed: Gradle configuration-cache serialization; native setup succeeded.
- [Personal run](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47532010951): failed: Gradle configuration-cache serialization.

Neither initial run passed. No current release APK has been published at this checkpoint; CI uploads preview APKs only after success. Do not substitute older UI builds as acceptance of the new terminal style.

Local focused tests: Community 15/15 and Personal 20/20 passed. FOSS debug assembly and both flavor lint tasks completed locally. Physical S24 Ultra, latest visual acceptance, Qwen ARM64 generation, OpenCode agent loop, business authentication and stable release remain unverified. See TEST_REPORT.md for scope and prior full-suite limitations.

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
