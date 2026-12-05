# Personal shared reliability port

Port of Community speech download validation from PR #2 and the host-only Ghostty baseline CPU change from PR #1. Community passed full CI at [47547463454](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547463454) and [47548852815](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47548852815).

Personal retains its speech preference initialization and all existing model/settings logic. Transfers validate the requested range and bounded length, keep incomplete downloads for resume, check cancellation during transfer/hash, and publish only verified files. Two existing regression tests are ported. Ghostty host-only native builds use baseline CPU features to avoid restoring an incompatible native archive across runners; Android ABI target is unchanged. Personal requires its own CI and physical acceptance. Concurrent deletion of an active speech download remains a separate issue. No credentials, permissions or app ID changes.

Scope: Master §§7, 39, 46, Addendum §§53, 58, and assistant recovery. No stable APK release.

Personal port passed JVM/OWL, native sanitizers, preview assembly and both lint tasks at 2adebb2f8597843e8efb522292cd73442418c560 in [47552639048](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47552639048). Reconciled with the newer Council/memory development head f600934894beb0e821d9c9acf5792d7a034a367b; combined CI and physical acceptance remain required.
