# Linux integration

The base Android app runs ARM64 Linux under proot without requiring root. Entry points are `app/src/main/kotlin/dev/omalauncher/linux/`, `app/src/main/assets/craka/` and pinned build scripts under `scripts/`; native libraries are generated and gitignored. Workspace UI is under `ui/home/LinuxWorkspace.kt`.

Current changes preserve real terminal/setup, Files, Apps, Projects, Git, agent, server/SFTP, network and other existing actions. UI is compact terminal-command style. Home pager state no longer pushes the Linux dock/prompt offscreen; the parent drawer no longer captures vertical scroll. Bootstrap stages rootfs and contains recovery/checkpoint logic.

Acceptance still required: fresh Arch ARM64 setup, partial download/recovery, repeat install, terminal input/UTF-8, permissions, network, app process death and data-preserving upgrade on Galaxy S24 Ultra. No rootfs image or user data is part of Git; native dependencies are rebuilt from pinned scripts.
