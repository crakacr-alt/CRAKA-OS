# Assistant runtime recovery candidate

Base is the isolated Android test edition `0.9.10-preview` (application ID `io.craka.os.community.test20261208`, source commit `3ff55e9fe156945d7da36928d5758d41c66253dc`). This change does not change application identity, version code, signing keys, stored preferences, models or Linux data.

## Observed failure paths

- A bare `ютуб` or `YouTube` previously went to local language-model generation even though the app lookup already supported YouTube. Exact aliases now follow the existing installed-app resolution and explicit Android intent; questions or longer mentions are not treated as this short command.
- The previous startup loop discarded all engine output and only reported a generic process exit. The new path classifies known startup output into fixed categories (memory, port, executable/library, model format) and shows a process exit code where available. Raw subprocess output, prompts and credentials are not retained or displayed. Unknown failures remain unknown, rather than assuming an out-of-memory kill from the exit status.
- A model load may retry once at up to two CPU threads and 2048 tokens of context, but only after its old process has stopped and the original RAM, temperature and battery checks pass again. Deterministic incompatible engine/model failures are not retried. Safety limits are unchanged and safety failures are separated into localized messages.
- Setup smoke probes now release ordinary model servers under the same inference lock after each request. When changing models, the engine releases the previous ordinary server before calculating a new memory budget and briefly waits for memory reclamation; it does not lower the safety thresholds. The existing active project model has a distinct lease and is not evicted by setup. It can still be stopped explicitly by its existing controls.
- No new network destination, cloud fallback, model download, or external provider is introduced. Existing explicitly configured CRAKA AI network functionality outside this offline path is unchanged.

## Candidate tests

A temporary OpenJDK 21 harness with Kotlin/JVM compiler 2.2.0, JUnit 4.13.2, kotlinx-coroutines 1.8.0 and minimal Android/Runtime stubs compiled the complete changed `CoreInference.kt`, `AssistantCommand.kt`, exact app request parser and setup probe helpers. The following JUnit cases ran against those production-source functions: `CoreRuntimeRecoveryTest` (4), existing `CoreDeviceSafetyTest` (2), `AssistantSetupProbeTest` (5), and `CoreStreamCancellationTest` (1): **12 passed, 0 failed**.

This checks policy, classification, command parsing and cancellation at JVM level; it does not test CameraX, Android UI, PRoot, actual llama.cpp generation or physical memory reclamation. Full Gradle, APK and Galaxy S24 Ultra acceptance are pending. Validate the following on the matching signed test installation before release:
1. Enter bare `ютуб` and `YouTube` with the model unavailable; verify the installed application opens and no local inference is required. Enter a longer question and verify it is not misinterpreted as a launch.
2. Run the setup with 0.8B followed by 4B, record each probe, and confirm the first ordinary process no longer holds the second model's RAM. Genuine low-memory, severe thermal, and low battery conditions must still stop new inference.
3. Reproduce the 0.8B startup exit. Confirm the bounded category and exit code, at most one smaller-budget retry, no secret or raw log disclosure and no abandoned process. Record the actual runtime cause; this patch does not prove which cause occurred in the supplied device screenshot.
4. Keep a project model running, try another setup model, and verify an informative refusal rather than terminating the project.
5. Update over the current signed package only after application ID, increasing version code, certificate continuity and data-preserving update have been verified independently.

## Follow-up after inspecting all six supplied device screenshots

- The full assistant screenshot shows bare `ютуб` reaching Qwen and failing at engine startup. The explicit local app alias now bypasses inference.
- The compact assistant screenshot shows the old generic error masking the actual cause. It now surfaces fixed, localized on-device startup/safety error categories without raw engine output. Unknown exceptions still use a generic message.
- The setup screenshots show Qwen 0.8B startup exit, and a later successful 0.8B probe followed by a Qwen 4B safety pause (two screenshots duplicate the same result). A separate screenshot shows the expected in-progress sequential probe state. Releasing ordinary servers between probes avoids holding 0.8B during 4B startup; a genuine 4B safety pause is intentionally not overridden.
- The compact voice session deadline now allows the two bounded 75-second startup attempts plus inference, instead of cancelling at 90 seconds. Startup verifies the exact structured model ID and refuses to launch on an occupied local port; unrelated PRoot warnings or benign GLIBC diagnostic text no longer imply engine incompatibility.

New regression cases cover exact model readiness and the outer deadline. The actual causes of the supplied engine exits and 4B pause remain unknown until the matching device logs/run are observed. The integrated Android candidate must pass its own Gradle/CI and physical-device tests.
