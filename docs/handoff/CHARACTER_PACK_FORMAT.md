# Character Pack format

The Community assistant accepts a local ZIP through Android's document picker. The package uses the transfer's version 1 JSON manifest and relative PNG or WebP assets under `animations/`. Declare the starting state, fallback, frame count, frame rate, loop flag and SHA-256 for each asset. The transfer's minimal custom example uses a one-frame PNG with zero FPS.

The importer reads the archive in private staging, checks names, duplicates, entry and bundle limits, declared animations, checksums and Android image decoding. It replaces the active pack only after validation. The renderer reads the requested clip and falls back to the manifest's fallback clip. Existing per-pose images take priority. Deactivating the pack returns to the images and built-in renderer already present.

The current UI supports one active local pack. Behavior metadata is parsed as data. HTTPS import, multiple saved packs, export, the state editor and the final character artwork remain release work. Developer scripts and HTML previews stay outside installable packages.

Local Windows validation passed FOSS Debug assembly, three package tests for fallback, replacement rollback and malformed entries, and six UI/comment policy checks. Android document-picker and real-device rendering acceptance are open.
