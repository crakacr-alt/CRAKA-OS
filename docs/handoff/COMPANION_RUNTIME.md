# Companion runtime

Assistant, AI Core and Linux Workspace share the character renderer. AI Core and Linux use a compact indicator beside their existing status text when a user pack is active. The floating Assistant shortcut uses a static pack poster and refreshes after a replacement. The show/hide setting controls the Assistant artwork and card indicators without changing voice behavior.

| Event | Pose selection |
| --- | --- |
| Android TTS playback or Supertonic audio | `speak`, then `talk` as a compatibility alias |
| Active microphone session | `listen` |
| Speech recognition finishing, model generation, or speech being prepared | `think` |
| AI Core running project checks, preparing an OpenCode launch, or Linux setup checking/installing | `work`, with `write` and `type` aliases |
| Assistant voice or AI Core error, unsuccessful project check | `error`, then `emotion` |
| Drag, tap, double tap, long press, release | `walk`, `play`, `jump`, `laugh` or `sit`. Gesture clips fall back to `interact` or `emotion` |
| One minute of visible Assistant idle, or Linux explicitly stopped | `sleep` |
| No active event | `idle` |

Playback and listening take priority over work, thinking, errors, gestures and sleep. A gesture times out after 1.6 seconds and the renderer shows the current live activity again. The speech pose uses Android utterance callbacks and the local playback stream. Mouth tracks are voice-gated cycles; phoneme or viseme timing remains a production-art and speech-engine task. Settings can preview poses explicitly.

The v2 renderer composites on a shared canvas and decodes the current frames on a worker thread. It retains unchanged displayed layers, uses an 8 MiB bitmap LRU cache per renderer, and samples each layer against a monotonic clock so late frames can be skipped. The cache budget excludes currently displayed bitmaps and GPU buffers. Full mode decodes up to 768 px per side with the pack's timing up to 60 FPS. Compact headers, low-RAM devices and light thermal pressure use 384 px and up to about 15 FPS. Power saving, moderate thermal pressure, disabled system animations and AURA reduced-motion use a 256 px static frame. Leaving the resumed lifecycle cancels frame loading. Layered packs use the same local transaction as the v1 ZIP importer.

Verify installation, replacement, cancellation, gesture routing, start/stop speech synchronization, and app resume on real Android. Measure frame pacing, memory, temperature and power with final licensed layers on Galaxy S24 Ultra in portrait, landscape and DeX. The supplied concepts define the art direction. The final layers are authored separately.
