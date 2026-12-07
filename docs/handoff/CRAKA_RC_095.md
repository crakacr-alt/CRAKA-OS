# CRAKA OS 0.9.5 Preview / Release Candidate

This is an isolated debug preview, not 1.0 Stable. Package: io.craka.os.community.preview; versionCode 22. The original Community and Personal installations are not changed. CI must pass JVM/OWL, native sanitizers, both debug lints, APK signature/identity verification and unsigned minified release validation before describing this candidate as build-verified. Preview CI publishes the APK, certificate report, package metadata, source SHA and APK SHA-256 together. Debug certificates may differ across runners; compare with the installed certificate using scripts/check-apk-update.sh before updating. Never uninstall or clear existing data to force an update. Release validation's unsigned APK is not installable.

## Regressions addressed

- Both native recognition routes have a 25-second watchdog; duplicate start requests are ignored. Waveform updates handle non-finite samples and avoid unnecessary layout changes. Native destruction releases the visible drawable and transient history.
- A failure to decrypt/read cloud configuration returns the local draft; cancellation is still propagated.
- Fixed read-only SSH status command stops on intermediate command errors instead of showing the last command's success.
- Notification posting repeats the Android 13+ permission check immediately before the posting path.

## Device acceptance checklist (all open)

Use a separate test profile/installation, compatible certificate, backups and fictitious data. Follow ../S24_ULTRA_ACCEPTANCE.md for full procedure. No hardware evidence is invented.

| Test | Required evidence | Status |
| --- | --- | --- |
| Install and update | package/certificate/versionCode match; preserved projects, settings, rootfs | Open |
| OWL / CLI | mode switch, navigation, keyboard, rotate, history, completion, no blank page | Open |
| System assistant | role selected, voice service active, real gesture opens sheet, timestamp updates | Open |
| RU/EN voice | offline recognition and playback, stop, denied permission, 25-second timeout | Open |
| Companion | compatible layered artwork, visemes, sleep/wake, motion policy, no stale pose | Open |
| Qwen | both local models, airplane mode, cancellation and switching, memory behavior | Open |
| Cloud | opt-in and quota, consent denial, wrong key and network failure, no secret exposure | Open |
| Tools | SSH pin match/mismatch on authorized test host, SFTP safe file, monitor errors, Git/OpenCode | Open |
| Notifications | manual local test and tap opens assistant; denied channel/permission | Open |
| Performance | cold starts, ANR/crash checks, memory, thermal and battery readings, frame timing | Open |
| Recovery | interrupted install, restart, backup and recovery without data loss | Open |
| DeX/S Pen | physical display, input and resize; see existing hardware acceptance matrix | Open |

Independent production artwork, owner signing, all specification criteria and hardware evidence remain release blockers. See RELEASE_1_0_GATE.md. No stable tag or public stable release is authorized by this preview.
