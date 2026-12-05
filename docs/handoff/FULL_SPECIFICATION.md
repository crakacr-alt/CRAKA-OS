# Full specification index

The three complete caller-provided source documents are preserved below as readable Markdown. Only personal business identity/hostnames were replaced with `.example.invalid` placeholders for safe public hosting; section numbering and functional requirements are retained. They are not claims of implementation.

1. [Master Technical Specification 2.0 — §§1–50](specs/MASTER_2_0.md)
2. [Final Addendum — §§51–60](specs/ADDENDUM_51_60.md)
3. [CRAKA AI Core implementation spec — §§1–23](specs/AI_CORE_SPEC.md)

For the evidence-based implementation matrix, see [PROJECT_STATUS.md](PROJECT_STATUS.md). Remaining acceptance items are in [TODO.md](TODO.md) and [ROADMAP.md](../../ROADMAP.md).

## Later user instructions (conversation, 2026-12-05)

- Continue both editions to a stable, complete release; no functionality cuts for speed and no unverified claims.
- Prioritize Linux UI and right-swipe blank screen. Target Galaxy S24 Ultra. Controls should look like compact terminal commands/widgets; rounded AI-like pills were explicitly rejected.
- Work economically: no repeated full audit, task-relevant reads, incremental builds/targeted tests/cache, no unnecessary agents, update HANDOFF after major stages.
- Publish full code/modules/resources/scripts/tests/configs and specification/status documentation to this GitHub repository; use develop and PR branches, preserve main/history/others' work, no force push.
- Scan files/outgoing history for secrets; exclude personal server config, authentication, passwords/API keys and signing private keys. Publish safe templates.
- CI/CD builds both editions, uploads test evidence and preview APKs to Artifacts/Releases rather than source. Preserve signature compatibility; never publish unverified stable releases.
- Preserve progress from all local working copies. After milestones commit/update handoff/status/push and fetch before next task.
- Include Qwen/OpenCode/hybrid AI and Senko-san in the AI handoff; Senko-san's detailed behavior is not established in the attached specifications and remains unverified.
