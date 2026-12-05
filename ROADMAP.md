# CRAKA OS roadmap and acceptance status

This roadmap maps the complete source requirements (Master §1–50, Addendum §51–60, AI Core §1–23) to implementation and remaining acceptance. The complete, privacy-redacted copies are in [docs/handoff/FULL_SPECIFICATION.md](docs/handoff/FULL_SPECIFICATION.md). Status means evidence exists, not merely that code is present.

| Source coverage | Current evidence | Remaining acceptance |
|---|---|---|
| Master §1–7, 39–40: product, Linux, migration, docs | ARM64 launcher, proot Linux workspace, migration mechanisms, published documentation | Fresh install/recovery and data-preserving upgrades for both editions on target device |
| Master §8–14: AURA, themes, live wallpapers, Studio, graphics | AURA modes and Studio exist; preview renderer and themes documented | Validate dynamic refraction over real content, theme completeness, weather/live wallpapers, GPU/frame-time/power on S24 Ultra |
| Master §15–18, 37, 42–44: Home, workspaces, commands, settings, DeX, notifications | Borealis, Android Home, OWL pages, command surfaces, locale-aware UI | Full navigation/settings/notification search, DeX, S Pen, 120 Hz and both desktop modes on hardware |
| Master §19–24: terminal, servers, files, editor, development, Git | Existing terminal/SSH/SFTP/files/editor/project/Git modules | Revalidate auth, reconnect, large/UTF-8 files, transfer failure, terminal IME and project operations end-to-end |
| Master §25–27: security/network/business | Local security/network modules; Personal has isolated business/CRM entry points | Threat model, permissions and real authorized CRM/business integration; no private credentials in source |
| Master §28–32; AI Core §3–6, 9, 11–12: AI/local/remote/hybrid/cloud | Existing endpoints, GGUF management, OpenCode bridge and planner components | Verify Qwen 0.8B/4B native ARM64 inference, official auth flows, offline mode, provider switching and privacy |
| Master §33–36, 38; AI Core §7–10, 14–15, 18: agents, memory, permissions, Vault | Sequential council, local notes, constrained action registry, OWL review and policy tests | Persistent shared memory, agent-to-agent task/error/test loop, consent enforcement, Vault threat/restore tests |
| Addendum §51–54, 60; AI Core §13, 19–20: editions, integrations, setup | Separate app IDs; resumable component install; Personal AI Core source | Verify clean setup, every optional component outcome, edition boundary, update signatures and S24 Ultra first run |
| Addendum §55–58: self-adaptation/System API/recovery | OWL preview/review, Safe Mode, base recovery mechanisms | Complete least-privilege System API, backups, corruption tests and safe rollback |
| Addendum §59; AI Core §16–17, 21–23: open repo, monitoring, tests, release | GitHub development branches, workflow, JVM/lint/native test infrastructure being published | Green remote CI, full tests for both editions, resource/performance acceptance, signed repeatable stable 1.0 release |

User's latest UI requirement overrides older visual shorthand: Linux controls should read as compact terminal commands, not generic AI pills. See [design acceptance](docs/handoff/DESIGN_SYSTEM.md).
