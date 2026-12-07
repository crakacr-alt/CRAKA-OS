# CRAKA OS 1.0 specification matrix

This section-level matrix records the evidence available in the Community and Personal handoff and the remaining acceptance work. Every row is open for 1.0 until its source criteria are checked against the release revision. Personal rows apply to the Personal edition. Each linked specification remains authoritative.

Use the [project status](PROJECT_STATUS.md), [test report](TEST_REPORT.md), [release gate](RELEASE_1_0_GATE.md), and [physical S24 Ultra procedure](../S24_ULTRA_ACCEPTANCE.md) to record the exact revision, environment, and result. Inherited surfaces and candidate CI establish the current baseline. On-device claims require the corresponding physical run.

## Master technical specification

[Original sections](specs/MASTER_2_0.md)

| Section | Current evidence | Remaining acceptance |
| --- | --- | --- |
| M-01 · Engineering launcher | Community and Personal previews, Linux/AI surfaces | Exercise the complete Community workflow on the target device. |
| M-02 · Target device | S24 Ultra acceptance plan | Run S24-01–13 on the physical phone and record the exact revision. |
| M-03 · Independent development | Published Community and dedicated development branches | Verify clean builds and operation without Personal configuration. |
| M-04 · Baseline audit | Architecture and known-issues records | Reconcile the inherited launcher and AURA regressions against the final revision. |
| M-05 · Project architecture | Launcher, Linux guest, OWL, AI and AURA modules | Verify module boundaries through installation, operation and recovery. |
| M-06 · Documentation and project memory | Handoff, specification index and test reports | Keep evidence and migration/release guides current through 1.0. |
| M-07 · Known defects | Workspace, navigation and native portability fixes | Reproduce terminal and navigation scenarios on the current device build. |
| M-08 · Visual concept | Borealis and AURA themes | Verify visual consistency, contrast and readability in both desktop modes. |
| M-09 · Liquid Glass optics | AGSL lens and bitmap-backed workspace sampling | Verify live scene sampling, glow, refraction and alignment under real panels. |
| M-10 · Ice Glass | Existing Ice material | Verify faceting, aurora integration and performance. |
| M-11 · Rain Glass | Existing Rain material | Verify the weather behavior, touch interaction and performance. |
| M-12 · AURA Studio | Material, strength, photo and motion controls | Verify profiles, individual effects, previews and saved preferences. |
| M-13 · Themes and live wallpapers | Theme management and Borealis artwork | Verify live scene layers, custom-image fallback and profile behavior. |
| M-14 · Graphics performance | Existing hardware shader path and static fallback | Measure frame times, GPU cost, battery and thermal behavior on S24 Ultra. |
| M-15 · Android and developer desktops | Both modes and explicit navigation actions | Verify switching and prior state after resume and restart. |
| M-16 · Workspace system | OWL pages and Linux workspace | Verify per-workspace state, editing and restoration. |
| M-17 · Home screen | Home pager, Borealis and widget navigation tests | Verify gestures, accessibility and dense layouts on device. |
| M-18 · Landscape and DeX | Responsive workspace layout | Verify docking, resizing, input and return to handset. |
| M-19 · CRAKA Terminal | Integrated terminal and native tests | Verify long sessions, IME, job output, reconnect and orientation. |
| M-20 · Server Manager | Existing profile and SSH surfaces | Verify host-key handling, secure profile storage and reconnect on owned servers. |
| M-21 · CRAKA Files | Local and remote file surfaces | Verify large and Unicode transfers, interruption and permissions. |
| M-22 · CRAKA Editor | Existing editing surfaces | Verify encoding, save conflicts, reopening and remote file behavior. |
| M-23 · Development Workspace | Project launch and refreshed shortcuts | Verify project creation, edit/test loop and state restoration. |
| M-24 · CRAKA Git | Existing project Git surfaces | Verify working-tree state, branches, commits and conflict handling. |
| M-25 · Security Workspace | Local security surfaces documented | Verify defensive diagnostics and permission boundaries. |
| M-26 · Network Workspace | Existing network diagnostics | Verify DNS, WHOIS, monitor and failure behavior on authorized networks. |
| M-27 · Personal business | Separate Personal configuration template | Verify authorized login, isolation and real synchronization in Personal. |
| M-28 · CRAKA AI | Assistant, model surfaces and Council roles | Verify model routing, program execution and the end-to-end agent loop. |
| M-29 · Local AI | GGUF download and local inference smoke check | Run 0.8B and 4B offline, including cancel, switch and resource limits. |
| M-30 · Remote local AI | Private endpoint validation | Verify owned-server pairing, disconnection and data-transfer controls. |
| M-31 · ChatGPT Hybrid | Provider routing documented | Verify supported authorization, explicit transfer consent and fallback. |
| M-32 · Cloud and Codex modes | AI architecture and provider handoff | Verify the supported account and provider flows. |
| M-33 · Multi-agent orchestration | Sequential Council and on-demand project checks with local repair handoff | Connect plan, edit, verify and repair in a durable task. Verify recovery after cancellation and restart. |
| M-34 · Memory engine | Local notes, retrieval controls and privacy regressions | Verify durable shared memory, consent, deletion, export and migrations. |
| M-35 · AI Control Center | AI surfaces and local settings | Verify status, controls, cancellation and errors on device. |
| M-36 · AI permissions | Existing policy tests and constrained actions | Verify review boundaries, denied actions and explicit consent. |
| M-37 · Universal command bar | Prompt bar and bilingual assistant shortcuts | Verify natural commands, routing, ambiguity and keyboard/voice parity. |
| M-38 · Vault | Recovery and data-protection mechanisms documented | Verify backup integrity, access boundaries, restore and corruption handling. |
| M-39 · Linux environment | Arch ARM64 via proot and bootstrap. Resumed rootfs transfer after a Debug APK update on Android 36.1. | Verify first boot, updates, restart and data retention on ARM64. |
| M-40 · OmaLauncher migration | Migration procedures and upgrade compatibility checks | Verify coexistence, export/import and update without data loss. |
| M-41 · Battery and memory | Inference safeguards and resource controls | Measure idle and sustained workload behavior across profiles. |
| M-42 · Notifications | Launcher integration surfaces | Verify notification routing, search, permissions and privacy. |
| M-43 · Settings Center | Settings and AURA Studio surfaces | Verify discoverability, persistence and accessibility. |
| M-44 · Branding | Community identifiers and Borealis assets | Verify release naming, assets and both edition boundaries. |
| M-45 · Updates and releases | APK preflight and optimized unsigned release workflow | Verify owner signature continuity, upgrade, rollback and published checksums. |
| M-46 · Testing | Preview JVM/OWL, lint and native CI infrastructure | Record current release and physical performance/upgrade results. |
| M-47 · Readiness criteria | Release gate and physical acceptance plan | Close every mandatory criterion for the signed release revision. |
| M-48 · Development sequence | Handoff and prioritized task list | Track progress from installation and AI through physical acceptance. |
| M-49 · Operating rules | AGENTS and publication guidance | Verify permissions, secrets handling and branch discipline per release. |
| M-50 · Final product | Community and Personal preview branches | Complete acceptance and publish the owner-signed 1.0. |

## Final addendum

[Original sections](specs/ADDENDUM_51_60.md)

| Section | Current evidence | Remaining acceptance |
| --- | --- | --- |
| A-51 · Personal and public editions | Separate app IDs and clean Community checkout | Verify independent Community build and Personal upgrades. |
| A-52 · Existing user data | Migration and backup procedures | Verify real exports and restore with authorized test copies. |
| A-53 · One-button setup | Resumable Community wizard and local model probes | Verify selectable components, pause/resume, low space, failure and full report. |
| A-54 · OpenCode local agent | Guest installation path and S24-04 procedure | Verify offline local-model project edits with explicit approval. |
| A-55 · Adaptive launcher | OWL preview and review mechanisms | Verify proposed changes, visible approval and safe persistence. |
| A-56 · CRAKA System API | Action and permission mechanisms | Verify least privilege, refused operations and auditable actions. |
| A-57 · Launcher improvements | Widget coding and review surfaces | Verify controlled changes, tests and rollback. |
| A-58 · Safety and recovery | Safe Mode and recovery guidance | Verify interrupted changes, restart, backup and rollback. |
| A-59 · Public GitHub readiness | Develop branches, sanitized handoff and CI | Verify clean rebuild and release artifacts from public inputs. |
| A-60 · Release priority | Community-first handoff and release gate | Complete required Community and owner/device checks. |

## CRAKA AI Core

[Original sections](specs/AI_CORE_SPEC.md)

| Section | Current evidence | Remaining acceptance |
| --- | --- | --- |
| AI-01 · Core concept | Documented local, remote and hybrid architecture. Bounded project inventory, local planning and an approved verification batch | Demonstrate the full workflow on Community. |
| AI-02 · Target hardware | S24 physical procedure | Measure release behavior on Galaxy S24 Ultra. |
| AI-03 · Local models | Qwen catalog and GGUF provisioning | Verify recommended, optional and custom model handling on device. |
| AI-04 · llama.cpp | Local guest engine and real setup inference probe | Verify native ARM64 generation, cancellation and switching. |
| AI-05 · OpenCode | Guest launch with edit approval, fixed project checks, persistent queue, tracked repair recheck and approved batch continuation | Verify the full approved edit and repair flow on S24 Ultra. Add session continuation and change review. |
| AI-06 · ChatGPT integration | Integration and consent requirements documented | Verify supported authentication and transfer policies. |
| AI-07 · Agent roles | Community Council and Personal role surfaces | Verify routing and executable role behavior under explicit permissions. |
| AI-08 · Model cooperation | Optional second sequential Community Council model | Verify exchanges, review/test/fix and recovery on device. |
| AI-09 · Operating modes | Local/remote controls and Council | Verify all specified modes, transitions and emergency behavior. |
| AI-10 · Shared memory | Local storage and retrieval safeguards | Verify SQLite persistence, consent, export/delete and cross-role scope. |
| AI-11 · Home computer | Private endpoint and PC integration surfaces | Verify authenticated pairing, disconnect and data boundaries. |
| AI-12 · Model manager | Download/resume and device-safety tests | Verify hash checks, disk pressure and model lifecycle on ARM64. |
| AI-13 · One-button install | Community setup and probe stages | Verify all selectable prerequisites and real readiness after restart. |
| AI-14 · AI interface | Assistant and model/monitor surfaces | Verify usability, localization and error handling on device. |
| AI-15 · Home integration | Senko-san routing, Home shortcuts and app suggestions for RU/EN keyboard mismatches | Verify voice continuation, invocation, ambiguity and overlay behavior. |
| AI-16 · Performance and battery | Memory, battery and heat inference guards | Measure latency, sustained load, battery and thermal recovery. |
| AI-17 · AI Monitor | Local queue, saved project plan and inference samples | Verify diagnostics, latency data and privacy. |
| AI-18 · Security and permissions | Local-data and endpoint safeguards; typed system plan with confirmation and per-step outcomes | Verify approval, revocation, redaction and local-only enforcement. |
| AI-19 · Personal project integration | Personal configuration isolated | Verify with authorized test accounts and endpoints in Personal. |
| AI-20 · Open architecture | Published code, docs and separate editions | Verify reproducibility from clean public dependencies. |
| AI-21 · Testing | CI and physical acceptance scenarios | Run current ARM64 setup, model, voice and end-to-end agent tests. |
| AI-22 · Implementation stages | Handoff and release gate | Record complete integration, measurements and exact accepted revisions. |
| AI-23 · Expected product | Preview builds and partial capabilities | Finish mandatory behavior and verify the signed 1.0 release. |

## Companion supplement

| Requirement | Implemented in Community | Remaining evidence |
| --- | --- | --- |
| Installable character and transparent layers | Local v1 ZIP and v2 PNG/WebP tracks with validated atomic replacement | Verify replacement and licensed production art on S24 Ultra |
| Assistant, AI Core, Linux and UI states | Event priority, timed reactions, compact system indicators, playback-gated preview clips and optional RU/EN viseme atlas | Verify full animation inventory, behavior and real RU/EN speech on ARM64 |
| Performance | Bounded frame cache, static and reduced profiles, hidden lifecycle suspension | Measure frame pacing and power under inference and Linux workloads in portrait, landscape and DeX |
