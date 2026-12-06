# CRAKA AI / AI Core

The full caller specification is [AI Core §§1–23](specs/AI_CORE_SPEC.md). It describes local Qwen 0.8B/4B (and optional model sizes), llama.cpp, official OpenCode account use, optional ChatGPT hybrid bridge/cloud providers, bounded multi-agent roles, memory, model manager, setup, AI monitor, consent/security and integration with user projects.

The [CRAKA AI Voice Engine](VOICE_ENGINE.md) records profile routing, offline synthesis and release acceptance.

## Current implementation state

- The project dialog can run user-selected Git diff checks and Python unittest discovery in the selected Arch project. Each run displays the fixed command, exit result and bounded output. The failure report can open a fresh, on-device OpenCode repair turn. Existing edit approval still applies.
- Existing CRAKA assistant/planner and provider endpoints live under `app/src/main/kotlin/dev/omalauncher/craka/`; installation path uses bootstrap scripts.
- Personal branch adds `CoreInference`, `CoreModels`, `CoreMemoryPanel`, `CoreModelPanel`, `CoreOrchestrator`, `CoreSetup` and localization; `CorePolicyTest` validates some local policies.
- Community assistant setup adds resumable component installation/status. These facts do not establish end-to-end model runtime or provider authorization.

## Local project planning

In the project dialog, select a Linux project and describe the task. **Prepare project plan** inspects names under the selected folder, using a bounded list of project manifests and source or test entries. When an on-device model is selected, it can suggest up to five short steps. The request includes the task and relative inventory names. File contents, hidden entries and symlinks are excluded from the inventory. The plan is available with the detected checks even without model output.

The dialog displays the fixed Git diff and Python unittest checks it detected. **Approve and run checks** saves the batch as one queue update and runs the checks sequentially. Proposed steps are kept with the first queue item for review after restart. An interrupted or failed check requires intervention through the existing queue controls. The model's steps are advisory. OpenCode continues to use the existing approval and tracked recheck flow.

A tracked repair that passes the original check can resume the remaining checks from the same approved batch. A failed, cancelled or interrupted recheck leaves the remaining checks queued. Any unrelated items remain queued. This behavior applies to new batch approvals that record a shared batch identifier.

The project queue retains up to three check attempts per item, including observed exit codes and interruptions. The dialog displays previous attempts after reopening. Terminal output is kept out of this history.

A full edit cycle still needs scoped file mutation and a recoverable change set. Physical acceptance must verify genuine offline Qwen generation, OpenCode approval, cancellation, recovery and tool results on ARM64.

## Not verified / remaining
- Qwen ARM64 model compatibility, download hash validation in the full UI path, actual generation and latency/RAM/thermal budgets on S24 Ultra.
- Official OpenCode login and multi-agent tool flow, ChatGPT Account/Instant Bridge behavior, persistent shared memory and safe deletion/export.
- Council role isolation, bounded tools, permission prompts, redaction, cancellation and recovery under process/network failure.
- One-tap install success/failure/resume, final smoke generation, local-only/offline guarantees.

Never extract browser credentials/tokens. Cloud/API access is optional and needs user authorization. Never publish user API keys, endpoint credentials, model secrets or business profiles.

## Senko-san

The [Companion acceptance criteria](CHARACTER_SYSTEM.md) are mandatory for 1.0. Community already has bilingual command routing and optional local recognition. The assistant still needs to integrate the existing Sherpa-ONNX playback path, persist voice profiles and verify continuous dialogue and model/voice licensing on S24 Ultra.

Verification recorded on Windows with the prebuilt native dependencies: 34 targeted JVM tests passed, including inventory, parsing, persistent queue and comment/text policy. FOSS Debug assembly passed. Device inference and edit acceptance remain open.

### Последний проект из Assistant

Запрос на проверку последнего проекта на русском или английском открывает системный диалог проекта. Ассистент выбирает существующий каталог по последней подходящей записи выполненной проверки в очереди. Если подходящей записи нет, автоматически выбирается единственный доступный проект. При нескольких кандидатах без истории выбор остаётся за пользователем. Диалог подготавливает план при работающем Linux. Запуск обнаруженных проверок требует подтверждения.
