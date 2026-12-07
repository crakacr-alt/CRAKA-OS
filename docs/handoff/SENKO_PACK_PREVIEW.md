# Senko pack state browser

The optional state browser in Character Settings enumerates the exact installed schema-2 state names, default first, then sorted. It uses the layered renderer directly, retains legacy pose overrides and does not inject live speech visemes into baked preview clips. The preview restarts when switching state, including one-shot clips. It is not a new event router; automatic app-event dispatch remains limited to existing CharacterPose mappings.

Private Motion Preview v4 has 62 requested states and 5 aliases; 14 visemes. An external optimized v5 package preserves all tracks and pixel data, with identical-content/region deduplication and exact lossless WebP conversion. No proprietary artwork is added to public Git. Android import, visual timing, energy and hardware acceptance remain pending. The motion prototypes for running, jump and standing are not final art.

## Local v5 archive verification

- 742 source resources reduced to 439 by matching both content and placement; 365 lossless WebP and 74 PNG retained.
- 81,658,161 bytes → 61,766,581 bytes (24.36% smaller).
- Independently compared all 742 original resource mappings against the optimized archive: decoded RGBA, dimensions, region coordinates, state mapping, frame order, loop flags and frame timing unchanged.
- SHA-256: `ae7e54adbe47a089547188909122cf7a10ee19f676b90d978080a37cb5346786`.

## Device acceptance checklist

1. Import an optimized v2 ZIP and verify the previous pack remains intact after cancellation or invalid ZIP import.
2. Open Character Settings, enable all-state preview, visit every listed state, check previous/next wraparound and close the preview. Reopen, rotate the screen, background and resume the app; verify one-shot clips restart on selection and no playback continues in the background.
3. Test speak/talk, idle, listen, tea, study and fallback poses in live use. Verify active audio is not affected by manually browsing states.
4. Check normal and reduced-motion rendering, RAM, thermal and battery behavior. Verify legacy v1 and v2 imports remain compatible.

Do not infer physical device acceptance from local file validation or a successful build. PR #54 is a build-only candidate, not an instruction to merge preview identity into develop/main.
