# Offline speech download recovery — candidate

Related to the assistant setup recovery and offline speech acceptance requirements in the full specification and TODO.md.

- HTTP 206 responses must match the requested byte range and pinned size before appending.
- A clean early EOF retains the partial model for resume; a complete model with a bad SHA-256 is still discarded.
- Transfer bytes are bounded to the pinned size and compression is disabled.
- Pause is checked between model parts, during transfer and during hash calculation, and before publishing the verified file.

Added JVM regression tests for range and size validation. Run `./gradlew :app:testFossDebugUnitTest --tests '*SpeechDownloadRecoveryTest'` and the normal preview CI. The candidate has not yet been built or tested on a device.

Device checks: interrupt a Parakeet/Supertonic download after progress, retry and confirm the remaining size falls; pause during verification and retry; test a server returning an invalid Content-Range, an early EOF and an incorrect SHA-256 in a controlled harness; complete setup with offline recognition. Concurrent removal during an active transfer and full device recovery remain separate checks. No change to Android permissions, model URLs, hashes or signatures.
