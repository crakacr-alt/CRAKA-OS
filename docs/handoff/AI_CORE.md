# CRAKA AI / AI Core

The full caller specification is [AI Core §§1–23](specs/AI_CORE_SPEC.md). It describes local Qwen 0.8B/4B (and optional model sizes), llama.cpp, official OpenCode account use, optional ChatGPT hybrid bridge/cloud providers, bounded multi-agent roles, memory, model manager, setup, AI monitor, consent/security and integration with user projects.

The [CRAKA AI Voice Engine](VOICE_ENGINE.md) records profile routing, offline synthesis and release acceptance.

## Current implementation state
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

The handoff request explicitly names Senko-san as part of AI/persona requirements. Preserve this requirement; the three attached specification sources do not contain that name, and no current implementation/runtime evidence was found. Treat persona integration as outstanding and confirm intended behavior from the user before claiming completion.
