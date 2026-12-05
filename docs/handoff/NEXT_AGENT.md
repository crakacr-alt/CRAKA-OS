# Next-agent instructions

1. Start with root `HANDOFF.md`, `AGENTS.md`, this directory's `PROJECT_STATUS.md`, `TODO.md`, and `docs/CRAKA_TEST_RESULTS.md`. Full requirements are indexed by [FULL_SPECIFICATION.md](FULL_SPECIFICATION.md).
2. Source of truth: `https://github.com/crakacr-alt/CRAKA-OS`; use `develop` for Community and `develop-personal` for Personal. `main` is stable; never push directly to it. Before each task fetch and inspect branch/PR updates. Work in a separate branch and open a PR. Never force-push or overwrite an agent's edits.
3. Do not do another full repo audit. Read only task-relevant source/tests/docs. Preserve uncommitted changes. Stage named files. After a substantial verified step, commit, update HANDOFF/status/test docs, scan changes for secrets, and push.
4. Latest design requirement: Linux controls should be compact terminal commands, not glossy/rounded AI pills. Keep existing feature behavior and touch accessibility. Fix blank swipe navigation in the pager, not with a visual placeholder.
5. Run the smallest useful tests first, then full Linux CI. Record exact commands, counts, skipped tests, environment and failures. CI result must be observed in GitHub Actions before calling green. Do not claim S24 Ultra validation unless tested on that physical hardware.
6. Personal private profile belongs only in ignored local `craka-personal.properties`; keys/passwords/endpoints must not enter Git, Actions logs or docs. CI artifacts are debug-signed previews. Compatible release signing is owner-controlled.
7. The full project is not stable/complete: follow priorities in `docs/handoff/TODO.md`, update relevant evidence, and don't reduce functionality for speed.
