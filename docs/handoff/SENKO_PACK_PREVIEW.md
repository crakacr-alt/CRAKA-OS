# Senko pack state browser

The optional state browser in Character Settings enumerates the exact installed schema-2 state names, default first, then sorted. It uses the layered renderer directly, retains legacy pose overrides and does not inject live speech visemes into baked preview clips. The preview restarts when switching state, including one-shot clips. It is not a new event router; automatic app-event dispatch remains limited to existing CharacterPose mappings.

Private Motion Preview v4 has 62 requested states and 5 aliases; 14 visemes. An external optimized v5 package preserves all tracks and pixel data, with identical-content/region deduplication and exact lossless WebP conversion. No proprietary artwork is added to public Git. Android import, visual timing, energy and hardware acceptance remain pending. The motion prototypes for running, jump and standing are not final art.
