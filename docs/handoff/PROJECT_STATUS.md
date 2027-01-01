# Factual project status — 2026-12-05

Status labels: **implemented** means code exists; **verified** means the named check passed; **partial** means important required behavior remains; **unverified** means no current end-to-end evidence; **not implemented** means no evidence/code located. This is a conservative handoff, not a release approval.

## Community (branch `develop`)
- Launcher/Home, OWL, AURA modes, Linux/proot, terminal, workspace cards, server/network/file/editor/Git features: implemented from inherited base; broad legacy smoke evidence is in `docs/CRAKA_TEST_RESULTS.md`; all feature and device-level criteria are not re-run on this snapshot.
- Linux UI refresh: implemented with flat compact terminal-style actions, monospace labels, neutral dark surfaces and muted green primary action; existing behavior retained. Responsive row layout and 48dp target from prior revision.
- Empty-page behavior: fixed for ordinary Home slots via add-action prompt; Linux screen no longer shifts with hidden Home pager and vertical drawer interception was removed. Pager regression test exists.
- Assistant/bootstrap resumability: code and regression test added. Community targeted unit suite: 15 tests passed after local safe-directory setting. Community FOSS debug assembly and FOSS/Play lint tasks succeeded in the recorded build.
- AI runtime, remote/server/business access, complete one-tap install and user-owned auth: partial/unverified.
- Galaxy S24 Ultra: physical device acceptance not performed.

## Personal (branch `develop-personal`)
- Separate application ID and property-driven private profile; private config is not included. Existing launcher features inherited; business docs/profile details are redacted in public copy.
- AI Core surfaces, model manager/inference integration, memory panel, orchestrator and setup exist in source; do not claim Qwen inference/OpenCode login/agent loop functional on device without runtime testing.
- Core policy tests, Pager tests and UI localization tests ran; the first 20-test run had a comment-baseline failure. The removed comments triggered stale baseline entries; baseline was lowered only for those reductions; re-run passed all 20 tests (0 failures).
- Personal FOSS debug build and both lint tasks completed; target-device installation/update, AI model generation and business login not verified.

## Release readiness
Neither branch is a stable release. CI artifacts/debug signing do not preserve the private compatible signing certificates. Only publish builds as Preview until CI is green and device/update acceptance is complete.

## Publication
Both branches are available remotely; full specs and preserved work were pushed. See [PUBLICATION.md](PUBLICATION.md) for exact source checkpoints, scan scope and observed CI.

## CI correction — 2026-12-05
Both initial preview runs failed (Community 47531055932; Personal 47532010951) during configuration-cache serialization of preBuild actions. The sherpa check captured a Gradle script property; it now captures a task-local boolean. Freshness checks and configuration caching remain enabled.

After correction, both editions passed local `:app:preFossDebugBuild :app:prePlayDebugBuild -Pcraka.prebuiltNative=true --configuration-cache` twice: cache stored, then reused. This validates the buildscript with local prebuilt libraries; it does not establish full CI or device acceptance. Full remote rerun is pending. No current preview APK is available from the failed runs.

## Offline Vision candidate (Personal)

Separate Android companion APK source, launcher entry, local detector import and camera/edge/detector paths are implemented as a candidate. Merged-manifest gate and JVM tests added. Android assembly, runtime, privacy and S24 Ultra device acceptance are pending; VLM question answering and speech are not implemented. See [Vision](CRAKA_VISION.md).
