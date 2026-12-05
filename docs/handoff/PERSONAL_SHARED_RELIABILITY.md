# Personal shared reliability port

Port of Community speech download validation from PR #2 and the host-only Ghostty baseline CPU change from PR #1. Community passed full CI at [47547463454](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547463454) and [47548852815](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47548852815).

Personal retains its speech preference initialization and all existing model/settings logic. Transfers validate the requested range and bounded length, keep incomplete downloads for resume, check cancellation during transfer/hash, and publish only verified files. Two existing regression tests are ported. Ghostty host-only native builds use baseline CPU features to avoid restoring an incompatible native archive across runners; Android ABI target is unchanged. Personal requires its own CI and physical acceptance. Concurrent deletion of an active speech download remains a separate issue. No credentials, permissions or app ID changes.

Scope: Master §§7, 39, 46, Addendum §§53, 58, and assistant recovery. No stable APK release.
