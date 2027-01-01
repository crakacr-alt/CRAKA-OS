# Senko home portrait preview

This isolated preview starts at f0623f12f270ceb889ccc0c559143ea012fe5fc9. The package is io.craka.os.community.preview20270102, versionCode 29, versionName 0.9.12-preview, label CRAKA OS Next. It is intentionally a separate Android app; installing it must not replace or migrate the existing test package or data. No stable branch changes.

The non-CLI home widget uses a static bundled portrait with Fit scaling and responsive text/image widths. Its text scrolls when necessary, the CTA wraps, and the character visibility preference is observed. Linux workspace CLI and assistant screens still use the existing optional character pack paths. The original widget height and grid reservation remain unchanged.

Art integration is pending: the existing bundled preview portrait is the temporary fallback reference, not new artwork. When the approved generated asset is available, add app/src/main/res/drawable-nodpi/senko_home_portrait.webp and change the single painterResource reference in SenkoHomePortraitWidget. Keep the existing preview portrait and face sprite sheet for the other screens.

Local preparation: source changes and static diff checks only. Android SDK and Gradle cache are unavailable in this environment. Run the existing full CI unit tests, native sanitizer, debug/release build and lint and explicit package/ABI/signature checks before delivery. Fresh-install UI behavior, font scaling, portrait/landscape, old-app coexistence and selection of the launcher need a disposable emulator or physical device for actual confirmation. This is not a tested APK.
