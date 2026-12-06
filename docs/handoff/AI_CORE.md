# CRAKA AI / AI Core

The full caller specification is [AI Core §§1–23](specs/AI_CORE_SPEC.md). It describes local Qwen 0.8B/4B (and optional model sizes), llama.cpp, official OpenCode account use, optional ChatGPT hybrid bridge/cloud providers, bounded multi-agent roles, memory, model manager, setup, AI monitor, consent/security and integration with user projects.

The [CRAKA AI Voice Engine](VOICE_ENGINE.md) records profile routing, offline synthesis and release acceptance.

## Current implementation state

- The project dialog can run user-selected Git diff checks and Python unittest discovery in the selected Arch project. Each run displays the fixed command, exit result and bounded output. The failure report can open a fresh, on-device OpenCode repair turn. Existing edit approval still applies.
- The Project agent dialog can run an approved verification plan through the existing Git and Python checks. Selecting Python in a Git project adds the Git diff check before unittest. The dialog displays exact commands before start. A private checkpoint stores the plan, selected project, task and exit codes after each step. Pausing or reopening resumes at the first unfinished check. The runner stops before executing if it cannot persist its starting checkpoint.
- After verification, the selected on-device model can summarize recorded exit statuses within a bounded inference turn. The deterministic check results remain available on a timeout or without a matching on-device model. Raw output is transient and the existing explicit OpenCode handoff presents it as untrusted data.
- Existing CRAKA assistant/planner and provider endpoints live under `app/src/main/kotlin/dev/omalauncher/craka/`; installation path uses bootstrap scripts.
- Personal branch adds `CoreInference`, `CoreModels`, `CoreMemoryPanel`, `CoreModelPanel`, `CoreOrchestrator`, `CoreSetup` and localization; `CorePolicyTest` validates some local policies.
- Community assistant setup adds resumable component installation/status. These facts do not establish end-to-end model runtime or provider authorization.

## Not verified / remaining
- Qwen ARM64 model compatibility, download hash validation in the full UI path, actual generation and latency/RAM/thermal budgets on S24 Ultra.
- Official OpenCode login and multi-agent tool flow, ChatGPT Account/Instant Bridge behavior, persistent shared memory and safe deletion/export.
- Council role isolation, bounded tools, permission prompts, redaction, cancellation and recovery under process/network failure.
- One-tap install success/failure/resume, final smoke generation, local-only/offline guarantees.

Never extract browser credentials/tokens. Cloud/API access is optional and needs user authorization. Never publish user API keys, endpoint credentials, model secrets or business profiles.

## Senko-san

The [Companion acceptance criteria](CHARACTER_SYSTEM.md) are mandatory for 1.0. Community already has bilingual command routing and optional local recognition. The assistant still needs to integrate the existing Sherpa-ONNX playback path, persist voice profiles and verify continuous dialogue and model/voice licensing on S24 Ultra.
