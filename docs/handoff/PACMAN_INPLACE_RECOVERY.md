# Pacman in-place recovery (0.9.11-preview)

Preview CI is enabled for this branch. Its debug APK is a validation artifact, not proof of update compatibility: a fresh hosted runner can generate a different signing certificate. Before installing, compare the installed APK and candidate using scripts/check-apk-update.sh. Do not uninstall or clear app data if the package or signer differs. Use the original signing environment to produce the real update.

The recovery probe attempts ldconfig without replacing the existing rootfs. Missing ELF library binaries may still require further diagnosis and repair. New extraction resolves hard links before promotion. Unit tests are included; require actual CI and physical device evidence before calling this a verified update.
