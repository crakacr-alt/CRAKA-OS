# Architecture and module relationships

This is the existing Omalauncher codebase extended as CRAKA OS; do not infer completion from module names. The upstream implementation reference remains [`docs/ARCHITECTURE.md`](../ARCHITECTURE.md).

- **Android shell:** `app/src/main/kotlin/dev/omalauncher/` contains launcher, Home/pager, UI, settings and Android service/activity entry points. Compose screens are wired through existing activity and workspace state.
- **Linux runtime:** `linux/` provides bootstrap, rootfs/update logic; `scripts/fetch-proot.sh` builds pinned native proot. `app/src/main/cpp` contains JNI/native bridge and terminal engines. User Linux data is persistent and must not be wiped by migration.
- **Widgets:** `owl/` implements the OWL language/compiler; widget assets/docs ship under `app/src/main/assets/widgets`. Language compatibility is governed by upstream `Compiler.LEVEL`.
- **CRAKA features:** `craka/` contains assistant, AI, projects, Git, business/CRM and workspace screens; `Core*` files in Personal currently represent in-progress AI Core. BuildConfig edition/profile fields select Community or Personal. Personal properties are intentionally ignored.
- **Resources:** localized strings live in `app/src/main/res/values*`; UI additions must be translated for ar,de,es,fa,fr,in,it,ja,pt,ru,tr,uk,vi,zh (plus default).
- **Build variants:** `foss` and `play` share app code with store-specific permission boundary. Both editions use separate package IDs and branches. See root Gradle config and `docs/RELEASING.md`.
- **Persistent data safety:** follow [`AGENTS.md`](../../AGENTS.md) and upstream architecture's update/migration policy. Add versioned migrations; don't delete old readers.

Community branch: `develop`, package `io.craka.os.community`. Personal branch: `develop-personal`, package `io.craka.os`.
