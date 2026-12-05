# Community installer inference smoke check — candidate

The setup wizard previously treated a downloaded GGUF and installed llama-server as sufficient evidence that the local AI was ready. The candidate adds separate per-model inference smoke-check stages after a successful engine and model installation. It sends a fixed synthetic prompt to the selected local model, never a user's prompt or notes, checks for usable text, and uses a 180-second timeout. It preserves current user model settings, clears previous probe checkpoints when setup resumes, and does not mark a skipped/failed probe as passed. Existing on-device budget and permission guards remain in force. Two JVM cases cover usable versus empty/control-only responses.

CI and physical acceptance pending. This tests that inference can produce text, not model answer quality or sustained throughput. Verify recommended 0.8B and optional 4B on S24 Ultra, setup cancellation, failed/missing engine, memory/thermal limits, insufficient space, repeated setup and preservation of existing data. OpenCode login and end-to-end project execution are separate acceptance items. No signing changes, no published stable APK.

Initial candidate CI [47564418941](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47564418941) completed successfully. Reconciled with Community head ce65db00e286e0d399035c776ea7e236c3041a23; combined full CI and physical acceptance remain required.

## Community integration and OpenCode startup

PR #14 integrated PR #11's Qwen probes. The exact combined PR head passed [preview CI](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47570697445) and [unsigned Release CI](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47570697470). PR #15 passed [Community Council CI](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47570873494) and merged afterward.

OpenCode now has a separate readiness checkpoint. The wizard checks registration and runs a bounded version command inside Arch before reporting success. Older checkpoints based on registration alone are rechecked on resume. An existing installation is reused, and an OpenCode startup failure leaves the remaining setup checks available.

Windows validation with cached native inputs and dependencies passed 5 `AssistantSetupProbeTest` cases and 4 `CommunityCouncilTest` cases. The guest version command and local project edit still require [S24-04](../S24_ULTRA_ACCEPTANCE.md#s24-04--opencode-с-локальной-моделью).
