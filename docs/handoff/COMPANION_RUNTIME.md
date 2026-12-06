# Companion runtime

Assistant, AI Core and Linux Workspace share the character renderer. AI Core and Linux use a compact indicator beside their existing status text when a user pack is active. The floating Assistant shortcut uses a static pack poster and refreshes after a replacement. The show/hide setting controls the Assistant artwork and card indicators without changing voice behavior.

| Event | Pose selection |
| --- | --- |
| Android TTS playback or Supertonic audio | `speak`, then `talk` as a compatibility alias |
| Active microphone session | `listen` |
| Speech recognition finishing, model generation, or speech being prepared | `think` |
| AI Core running project checks, preparing an OpenCode launch, or Linux setup checking/installing | `work`, with `write` and `type` aliases |
| Assistant voice or AI Core error, unsuccessful project check | `error`, then the declared fallback |
| Drag, tap, double tap, long press, release | `walk`, `play`, `jump`, `laugh` or `sit`. Gesture clips fall back to `interact` or `emotion`. Walk plays in place |
| One minute of visible Assistant idle, or Linux explicitly stopped | `sleep` |
| No active event | `idle` |

Playback and listening take priority over work, thinking, errors, gestures and sleep. A gesture times out after 1.6 seconds and the renderer shows the current live activity again. The speech pose uses Android utterance callbacks and the local playback stream. The optional mouth atlas uses RU/EN text-to-viseme rules. Android TTS word or range callbacks re-anchor the estimates, with the original mouth loop available when range events are absent. Local Supertonic playback samples a phrase-length estimate against the AudioTrack playback head and rests during quiet PCM windows. Both paths clear articulation when playback stops. The resulting mouth cues estimate phoneme timing from text ranges and sample positions. Settings can preview poses explicitly.

The v2 renderer composites on a shared canvas and decodes the current frames on a worker thread. It retains unchanged displayed layers, uses a size-limited bitmap LRU cache per renderer (8 MiB full, 3 MiB compact/reduced, 512 KiB static), and samples each layer against a monotonic clock so late frames can be skipped. The cache budget excludes currently displayed bitmaps and GPU buffers. Full mode decodes up to 768 px per side with the pack's timing up to 60 FPS. Compact headers, low-RAM devices and light thermal pressure use 384 px and up to about 15 FPS. Power saving, moderate thermal pressure, disabled system animations and AURA reduced-motion use a 256 px static frame. Leaving the resumed lifecycle cancels frame loading. Layered packs use the same local transaction as the v1 ZIP importer.

Verify installation, replacement, cancellation, gesture routing, start/stop speech synchronization, and app resume on real Android. Measure frame pacing, memory, temperature and power with final licensed layers on Galaxy S24 Ultra in portrait, landscape and DeX. The supplied concepts define the art direction. The final layers are authored separately.

The 81-frame handoff preview declares nine baked body clips on a 512 by 512 canvas. Its internal ZIP and standalone ZIP are byte-identical. Use the Android document picker to activate it locally. Assistant omits the character viewport when a pack or imported pose artwork is unavailable. The preview speech clip follows the playback state. Its expressive frames contain the face and mouth, so viseme overlays require a separate production rig.

## Emulator resource sample

The 81-frame preview pack was imported from its original ZIP into the Android 36.1 x86_64 AVD. SHA-256 of the installed pack matched the supplied file before and after a cold launch. Two roughly ten-second foreground windows on the Assistant screen recorded 84 rendered frames in normal power mode and 6 with battery saver enabled. Median app-process CPU samples from Android top were 11% and 0% respectively. One whole-process PSS reading ranged from approximately 85 to 94 MiB across those windows. Run duration, the emulated GPU and delayed heap collection limit these readings. Battery drain, thermal behavior and frame pacing on the Galaxy S24 Ultra remain device checks.
