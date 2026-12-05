# Community model transfer safety — candidate

Port of verified Personal PR #3 (source 781d6cafcf19124efaffc2795a9b18ba326abc2e, [CI 47547711011](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547711011)). Community retains its own model catalog, default model, existing resume-size calculation and inference implementation.

Cancellation is checked after blocking reads and before verified model publication or import. The exact length and SHA-256 are checked; invalid offsets and oversized chunks are rejected. Four regression cases are ported unchanged. This branch needs its own successful CI and device tests; prior Personal CI is not evidence that Community passed. No model URLs, settings, credentials or application IDs changed. Scope: Master §§28–30 and AI Core §§3–4, 12–13, 16, 18. Follow-up: coordinate model removal with active inference and test real model download/cancellation on S24 Ultra.
