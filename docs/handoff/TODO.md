# Remaining work (priority order)

## P0 — finish remote validation
- Publication completed: remote refs verified, both edition snapshots and full specification/status documents pushed. See PUBLICATION.md.
- Personal focused tests completed: 20 passed; Community 15 passed. Secret scans completed with no findings; privacy substitutions applied.
- Inspect both running CI job results and fix actual failures before calling CI green or publishing stable APKs.
- Keep stable `main` untouched. Use PRs for subsequent changes.

## P1 — user-facing reliability
- Re-test Linux horizontal/vertical navigation and no empty reachable page on both editions; verify the newest terminal-like button style visually on Android emulator and physical Galaxy S24 Ultra.
- Exercise assistant install/resume/cancel/reboot/network failure/optional-component failure without losing Linux data.
- Run full `:owl:test`, `:app:testFossDebugUnitTest`, `:app:lintFossDebug`, `:app:lintPlayDebug`, sanitizers and edition builds on clean Linux CI.

## P1 — Personal AI Core
- Test selected Qwen model download/hash/space, native ARM64 inference and fallback; verify 0.8B and 4B on S24 Ultra within memory/thermal targets.
- Complete OpenCode through supported official authorization only; test bounded tool permissions, cancellation, logs and no credential extraction.
- Complete memory persistence/consent/forget/export, council cooperation, review/test/fix loop, offline/Hybrid/Auto mode and recovery.

## P2 — full technical specification
- Walk every Master §1–50, Addendum §51–60 and AI Core §1–23 acceptance criterion against implementation and evidence.
- Complete AURA visual/performance, themes/live wallpapers, DeX/S Pen/120Hz, notifications/search, secure networking/business integration, system API, Vault/backup/rollback.
- Verify fresh install, migration, update, package/signature continuity, battery/memory/thermal/performance and accessibility.
- Publish stable 1.0 only after all release blockers and device checks pass.
