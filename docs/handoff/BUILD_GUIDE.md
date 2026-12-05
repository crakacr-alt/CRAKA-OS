# Reproducible build guide

Use Linux CI (Ubuntu) as the canonical clean environment. Pin versions from the Gradle wrapper, version catalog and `scripts/fetch-proot.sh`; Android SDK/NDK 30.0.16248370, Android API 37.1, JDK 25 for Gradle, and JDK 17 for sherpa build. Install `libarchive-tools`, Python3, CMake version pinned in `scripts/fetch-sherpa.sh`, NDK and Zig pinned in `scripts/fetch-ghostty-vt.sh`. Do not check generated native artifacts into Git.

```sh
scripts/fetch-proot.sh
scripts/fetch-ghostty-vt.sh
JAVA_HOME="$JAVA_HOME_17_X64" scripts/fetch-sherpa.sh
./gradlew :owl:test :app:testFossDebugUnitTest :owl:owlJar
scripts/sanitize-c.sh
./gradlew :app:assembleFossDebug :app:lintFossDebug :app:lintPlayDebug
```

**Community:** checkout `develop`; build ID `io.craka.os.community`.
**Personal:** checkout `develop-personal`; copy `craka-personal.properties.example` to the ignored `craka-personal.properties`, leaving private fields empty or supplying values locally, then build ID `io.craka.os`. Never commit the local file. FOSS and Play are store flavors; Play-related permission restrictions are enforced from `app/play-permissions.txt`.

For CI, use debug builds/artifacts only. Release uploads require owner-managed compatible signing secrets in CI; this repository intentionally contains no key. Verify `apksigner`, package/version, certificate continuity, zip alignment, SHA-256, installation/update and data preservation before release. Do not call a debug artifact stable. Windows native override in the current developer environment is machine-specific and is not a reproducible release path.
