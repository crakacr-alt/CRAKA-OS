# CRAKA OS 1.0 release gate

The user's latest instruction is to complete the full 1.0 product, not stop at debug APKs. The full Master §§1–50, Addendum §§51–60, and AI Core §§1–23 remain the source of truth. Community is independent; Personal/private modules remain opt-in and separate. A preview passing CI is not a completed product.

| Gate | Required evidence | Status at this candidate |
| --- | --- | --- |
| Full specification | Implementation and verified acceptance of every mandatory criterion | Open; see the [83-section specification matrix](SPECIFICATION_MATRIX.md) |
| Companion and voice | Detailed licensed assets, all required states, safe pack management, event-driven animation and offline RU/EN voice profiles and dialogue | Open. See [Companion acceptance](CHARACTER_SYSTEM.md). |
| Functional integration | Combined JVM/OWL tests, native sanitizers, lint in both flavors and current branch integration | Open for the final 1.0 revision; prior candidates passed |
| Release binary | R8-minified FOSS release built with pinned ARM64 components, release lint both flavors, mapping and APK checksums | Passed for PR #14 in [47570697470](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47570697470). Re-run on the final 1.0 revision. |
| Owner signing | Compatible certificate, increasing versionCode, verified APK signature, package identity and hash | Blocked until owner-controlled signing and device comparison |
| Hardware acceptance | All mandatory S24 Ultra scenarios including installation, updates, Linux, Qwen, OpenCode, voice, DeX, S Pen, frame time, battery, recovery and permissions | Open; see ../S24_ULTRA_ACCEPTANCE.md |
| Release publication | Verified signed artifact, changelog, checksum, release notes, final evidence, authorized main/tag/release | Open; do not publish before all gates pass |

## Release build validation

The separate CRAKA release validation workflow runs a minified release build and release lint without signing secrets. Its artifact is deliberately unsigned and **not installable**; it is build evidence, not a public release or an update. Debug CI remains useful as regression evidence but does not replace release validation.

The owner can build the final signed variant locally from the approved revision with the existing ignored keystore.properties and the original compatible signing key:
`./gradlew :app:assembleFossRelease :app:lintFossRelease :app:lintPlayRelease -Pcraka.requireReleaseSigning=true`

For an unsigned build without a signing key use `-Pcraka.unsignedRelease=true`. These flags are mutually exclusive. Existing development behavior is unchanged when neither flag is set; never distribute its fallback debug-signed release as a stable APK. Do not copy signing credentials to source, logs, or chat. Run APK update preflight (PR #12 when integrated), verify the backup, and run the physical smoke and acceptance procedure. Keep version 0.x during validation, bump to 1.0 only after complete acceptance. Existing main remains unchanged.

Candidate change: add release validation workflow, explicit unsigned mode and explicit required-owner-signing mode. CI not yet verified; no claim of release readiness.

## Integration checkpoint
Initial release validation [47565406833](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47565406833) passed minified unsigned FOSS assembly, release lints, artifact inspection and upload. Preview CI [47565406800](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47565406800) also passed. Setup probe CI [47565822795](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47565822795) and preflight CI [47566363502](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47566363502) passed. Their changed file sets are disjoint relative to the prior Community base. Integrating the setup probe parent with current develop 8ea9b3db0c02cedb7332e2be4b37fdb1c90ea138; fresh preview and release validation are required. Owner signing and hardware evidence remain unavailable; no stable release.
