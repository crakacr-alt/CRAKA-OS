# Known issues and unverified risks

- Physical Galaxy S24 Ultra / One UI / DeX / S Pen / 120 Hz acceptance is outstanding.
- Latest flat terminal UI is build-verified but has not had a visual device review; emulator was unavailable at final check.
- Empty-page regression has targeted code/test coverage, but full end-to-end behavior across every workspace and Personal edition needs verification.
- Current Personal AI Core compiles, but on-device model inference, download integrity, memory pressure, thermal behavior and OpenCode authorization are not verified.
- Full Personal targeted tests: initial run 19/20 passed; the lone failure was `CommentPolicyTest` reporting two source-comment counts below its stale baseline. The baseline was regenerated after the already-removed comments; the targeted re-run passed all 20 tests.
- Historical Windows full-test failures caused by POSIX-oriented harness behavior are described in `docs/CRAKA_TEST_RESULTS.md`; don't misrepresent them as a clean full suite.
- Debug/Preview CI artifacts use debug signing and cannot update a release signed by a different key. The compatible signing keys remain outside the repository.
- Business hostnames and credentials/config were purposefully omitted from public handoff sources; integration needs owner-supplied local config.

## CI correction — 2026-12-05
Both initial preview runs failed (Community 47531055932; Personal 47532010951) during configuration-cache serialization of preBuild actions. The sherpa check captured a Gradle script property; it now captures a task-local boolean. Freshness checks and configuration caching remain enabled.

After correction, both editions passed local `:app:preFossDebugBuild :app:prePlayDebugBuild -Pcraka.prebuiltNative=true --configuration-cache` twice: cache stored, then reused. This validates the buildscript with local prebuilt libraries; it does not establish full CI or device acceptance. Full remote rerun is pending. No current preview APK is available from the failed runs.
