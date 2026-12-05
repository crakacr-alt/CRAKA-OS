# AURA live wallpaper and optics

The Borealis desktop and Studio preview use the bundled lake scene. A GPU shader moves the northern-light ribbon, plays soft light across the water, drifts mist above the shore and layers sparse snow and particles at different speeds. Landscape and wide windows center the viewport closer to the shore to keep the reflections in view.

The desktop background and the workspace lenses use the same scene shader, source crop, pager offset and clock. Each lens maps its position into the wallpaper and samples the scene at refracted coordinates. Luminance and color from that sample shape the rim glow. The widget and app content remains above the optics. Imported images and theme images keep their normal crop and use static optical sampling.

## Profiles and controls

| Profile | Animation ceiling | Rendering budget |
| --- | --- | --- |
| Off | Static | Wallpaper without AURA optics |
| Minimal | 12 scene updates per second | Soft light and refraction |
| Standard | 20 scene updates per second | Aurora, mist, water, winter snow, particles and one scene sample per lens pixel |
| Enhanced AURA | 30 scene updates per second | Full light intensity and chromatic dispersion |

These are animation ceilings. Display refresh and measured frame times are independent. Off is a master switch. Studio also stores separate settings for aurora, snow, particles, glow, refraction strength and movement. Reduced motion keeps the scene static. The launcher suspends animation when paused or covered, while typing in the terminal and while a widget screen is open. Battery saver, moderate thermal pressure and 15% battery or lower suspend visual effects. Light thermal pressure, at most 25% battery and low-RAM devices cap the profile at Minimal. Device limits preserve the stored preference.

AGSL runs on hardware-accelerated Android 13 and later. The renderer reuses bitmap input and shader objects within the draw cache. Android 10–12 and software drawing use the static image. The in-launcher Borealis scene is separate from the Android system wallpaper service.

## Candidate checks

The Android 16.1 emulator compiled the scene and nested optical shader at runtime. In Studio, two captures of the same preview region showed frame changes in Standard and identical pixels with the effects preset Off. Physical performance, DeX and signed-update checks remain open.

## Release acceptance

1. On a physical Galaxy S24 Ultra, compare all four profiles in portrait, landscape and a resizable DeX window. Verify animation and crop at the shore, glass alignment during a workspace swipe, and readability behind tiles, widgets, the dock and the command bar.
2. Change each control independently, reopen Studio after a restart, switch to an imported photo and back, and verify that the intended scene and settings persist. Turn on reduced motion and system-wide animation reduction.
3. Use a repeatable indoor brightness and ambient temperature. Capture frame-time percentiles, jank, battery and thermal readings in Off and Standard during idle, app launches, terminal typing, widget updates and local model inference. Repeat in Enhanced. Confirm that backgrounding suspends the scene clock and that recovery restores the saved profile.
4. Repeat with battery saver and low battery. Record the device, Android/One UI version, APK hash, exact source revision and measurements in the [physical acceptance report](../S24_ULTRA_ACCEPTANCE.md). Record any shader fallback or orientation-specific artifact.
