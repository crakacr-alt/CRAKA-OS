# Local agent / CLI / MCP preview

This candidate builds on Senko v5 integration. Local chat, project planner, guest guide and OpenCode prompts now include CRAKA-specific facts. This is inference-time grounding, not fine-tuning or a complete source-code RAG index. Existing OWL docs remain authoritative. Chat cannot execute tools; use actual OpenCode and approved Android tools.

AI console switches to left-aligned monospaced transcript lines, terminal input, flat text actions, and a visible OpenCode entry point. All CrakaActivity destinations and AssistantActivity opt into shared CLI theme. Native system voice UI, home OWL programs and other upstream screens still require visual review; AURA remains supported.

Project dialog registers up to eight HTTPS MCP endpoints without credentials in URL and selects explicit session-only servers. OpenCode v2 uses mcp.servers, remote transport, codemode false, named allowlist after default deny, ask rules for tool names and resource access. No server selected by default. Ordinary and automatic repair sessions retain MCP deny. Remote use requires on-phone model. OAuth via OpenCode /mcps. Only use trusted servers: external tool arguments can disclose data and OpenCode policies are not an OS sandbox. OpenCode 2.2.3+ required for policies; verify installed client version and permission enforcement. Local stdio, imported Claude configurations, bearer-header secrets, native MCP client and per-tool audit remain open. ChatGPT or Claude account integration is not automatically an MCP endpoint.

References: https://opencode.ai/docs/mcp-servers and https://opencode.ai/docs/policies.

Release gates: JVM/OWL tests, lint, FOSS debug APK, release validation, ARM64 OpenCode/MCP smoke tests with harmless server, Android permissions and no secrets in logs; offline inference, token latency, memory, temperature, Senko frame pacing, portrait/landscape/DeX on S24 Ultra. Fine-tuning, full system retrieval and end-to-end agent behavior remain open. No hardware acceptance claimed.
