# Character Pack format

In Assistant settings, open the character section and choose **Import character pack** and select a local ZIP. A successful import replaces the active pack in private app storage, and the Assistant previews its idle state. Remove the pack to return to the existing artwork. Per-pose custom images take precedence over a pack. Use **Hide companion art** for a text-and-voice session.

## Version 2

A layered ZIP contains a root `manifest.json` and static PNG or WebP frames under `frames/`. Place each transparent layer on the same canvas and align it to the same origin. The engine clips to the view and fits the full canvas while preserving its aspect ratio. Export an idle first frame that reads well at the smallest size and a resting first mouth frame for static mode. Changing state selects a complete stack, so omit any zone that should disappear. Reuse track IDs across states for zones with the same artwork.

```json
{
  "schema_version": 2,
  "id": "my_companion",
  "name": "My companion",
  "canvas": {"width": 1024, "height": 1024},
  "default_state": "idle",
  "fallback": "idle",
  "assets": {
    "frames/body/000.png": "<SHA-256 of body image>",
    "frames/mouth/000.png": "<SHA-256 of resting mouth image>",
    "frames/mouth/001.png": "<SHA-256 of open mouth image>"
  },
  "tracks": {
    "body_still": {"frames": ["frames/body/000.png"], "fps": 0, "loop": false},
    "mouth_speech": {
      "frames": ["frames/mouth/000.png", "frames/mouth/001.png"],
      "fps": 12,
      "loop": true
    }
  },
  "states": {
    "idle": {"body": "body_still"},
    "speak": {"body": "body_still", "mouth": "mouth_speech"}
  }
}
```

- `canvas` accepts 1–2048 pixels per side. Export 1024×1024 for the concept's standard-sized artwork. Each raster frame uses the declared canvas dimensions.
- The layer order from back to front is `tail`, `body`, `clothes`, `hair`, `ears`, `face`, `eyes`, `mouth`, `effects`. Every state declares a `body`. Zones use independent frame lists, rates and loop settings.
- Omit optional states to use the declared fallback. Idle selects `default_state` when `idle` is absent. The runtime first tries the event-specific state, then its aliases, then the fallback. See [event routing](COMPANION_RUNTIME.md).
- State and track IDs have up to 48 characters and use lowercase letters, digits and underscores, beginning with a letter. The pack ID also accepts hyphens. Track frame order follows the array. Static tracks can use 0 FPS, sequences use 1–60 FPS, and a one-shot holds its last frame until the state changes. Duplicate a reference in the frame array to extend a hold.
- State limit 128, track limit 2048, frame count per track 400, unique frame files 12,000. The manifest and each frame are limited to 4 MiB. The ZIP is limited to 512 MiB on disk and 768 MiB total expanded. Frame paths allow up to four folders below `frames/` and use letters, digits, hyphens and underscores before the extension. ZIP tools must omit directory records.
- Declare lowercase SHA-256 for every frame. Include each frame in at least one track and reference every track from a state. The installer checks the archive entry set, hashes, format, dimensions and decode before atomically switching to the pack. ZIPs contain JSON and frame data. Keep behavior code, previews, voice models and HTML outside the ZIP.
- Export GIF/APNG sources as per-frame PNGs or static WebPs for layer control. The existing per-pose image picker also accepts Android-decodable GIFs. Motion samples should include lossless frames with alpha; frames imported as PNG/WebP may also be opaque.

### Anchored layers and speech shapes

Optionally add `regions` mapping an asset path to `[x, y, width, height]` in canvas pixels. The image must match this rectangle. Frames without entries fill the canvas. Add `visemes` mapping supported mouth IDs to assets, with a required `rest` shape. A missing live shape uses `neutral` or `rest`. Add `blend_ms` to configure the transition duration per zone from 0 to 250 ms. The mouth switches immediately to keep time with speech. Shared tracks preserve their phase across pose changes.

See the [Russian production asset specification](COMPANION_ASSET_SPEC_RU.md) for anchors, filenames, example manifest and handoff checks.

### Optional skeletal-style layer rig

Version 2 packs may include a `rig` object for layer-level rigid transforms. It animates each existing raster layer as a whole; it does not deform artwork or provide parent/child bones. Packs without `rig` keep the existing frame placement and blending behavior.

```json
{
  "rig": {
    "tail": {
      "anchor": [512, 860],
      "pivot": [120, 170],
      "motions": {
        "idle": {
          "loop_ms": 1200,
          "keyframes": [
            {"at_ms": 0, "rotation": -3},
            {"at_ms": 600, "rotation": 3}
          ]
        }
      }
    }
  }
}
```

- Rig keys are layer zones (`tail`, `body`, `clothes`, `hair`, `ears`, `face`, `eyes`, `mouth`, `effects`). A zone has one `anchor`, one local `pivot` and motions keyed by existing state IDs. Motions use the same state selection and fallback rules as the raster tracks.
- `anchor` is `[x, y]` in canvas pixels. `pivot` is `[x, y]` in the layer image's local pixels (after applying its optional `regions` crop). The renderer positions the pivot at the canvas anchor. The pivot must fit every raster region used by that layer. Coordinates must be finite and inside the canvas.
- A motion has `loop_ms` from 250 to 120000 and 2–64 keyframes. The first keyframe is at 0; times must strictly increase and stay below `loop_ms`. Omitted transform properties default to `x=0`, `y=0`, `rotation=0`, `scale_x=1`, `scale_y=1`.
- `x` and `y` are canvas-pixel offsets bounded by the canvas width and height respectively. Rotation is in degrees from -90 to 90; each scale is from 0.8 to 1.2. Rotation and scale pivot around the layer anchor. Each keyframe segment uses smoothstep interpolation. The final segment returns to the first keyframe at the loop boundary.
- Each zone can define at most 128 state motions; the pack can rig at most the nine known zones. Animation is sampled on the selected quality profile's frame cadence. Rig motion changes placement only; it does not add frames, alter alpha, or change event priorities.
- When a state has no rig motion for a zone, the layer is drawn with the identity transform. When a pack has no `rig`, layer placement remains the v2 `regions` placement or full-canvas default.

## Version 1

Existing installations remain compatible with the version 1 transfer ZIP. Its root manifest has `animations` entries with `file`, `frame_count`, `fps`, `loop` and `sha256`. Use a PNG (single frame) or WebP (single frame or animation) under `animations/`, with optional `behavior.json` metadata. The ZIP limit is 96 MiB and the original frame and entry limits apply. Android uses the timing embedded in animated WebP. The prototype asset archive remains a developer format example.

## Generate a test pack

From the repository root with Python 3.9 or later:

```sh
python scripts/make-companion-test-pack.py companion-layer-test.zip
python scripts/make-companion-test-pack.py portrait-test.zip --portrait /path/to/portrait.png
```

The timing fixture has transparent colored markers across all eight state categories. The portrait variant copies the supplied PNG as the single body frame for a local decode and composition check. The repository fixture generator uses only the standard library.
