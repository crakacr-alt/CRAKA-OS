# Linux integration

The base Android app runs ARM64 Linux under proot without requiring root. Entry points are `app/src/main/kotlin/dev/omalauncher/linux/`, `app/src/main/assets/craka/` and pinned build scripts under `scripts/`; native libraries are generated and gitignored. Workspace UI is under `ui/home/LinuxWorkspace.kt`.

Current changes preserve real terminal/setup, Files, Apps, Projects, Git, agent, server/SFTP, network and other existing actions. UI is compact terminal-command style. Home pager state no longer pushes the Linux dock/prompt offscreen; the parent drawer no longer captures vertical scroll. Bootstrap stages rootfs and contains recovery/checkpoint logic.

Acceptance still required: fresh Arch ARM64 setup, partial download/recovery, repeat install, terminal input/UTF-8, permissions, network, app process death and data-preserving upgrade on Galaxy S24 Ultra. No rootfs image or user data is part of Git; native dependencies are rebuilt from pinned scripts.

## Resuming the rootfs download

The installer checks the first byte, last byte and total in a partial response against the saved offset and the HTTP body length. An incompatible partial response clears that download checkpoint so the existing retry can start over. The installer uses a strong ETag or Last-Modified with If-Range. A replacement response starts a new partial file.

Ten targeted JVM checks and FOSS Debug assembly passed on Windows. On a clean Android 36.1 emulator, CRAKA OS retained a 779,437,288-byte partial archive after a force-stop and an in-place Debug APK update. The installer resumed, promoted the completed 829,367,415-byte archive and started extraction. A full guest boot and physical ARM64 testing are separate checks.
