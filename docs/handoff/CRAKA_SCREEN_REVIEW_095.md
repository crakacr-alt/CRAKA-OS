# CRAKA OS 0.9.5 integrated screen review

The RC already contains every sequential preview change from 0.6.2 through 0.9.5 (24 commits, 85 changed files relative to develop 299063f86858a38f7182fdf3ffb1516bacca1e94). Review branch is based on 0545d2d6e5db822631d677226edf82c73e5889f7. No production merge or stable release; no feature source changed by this screen-review harness. Preserve previous build and data. The test APK is separate from the launcher and is not distributed as production functionality.

## Real screenshots

Install the matching debug preview and test APK from the same CI run on a fresh isolated ARM64 test installation. Do not clear existing app data or uninstall any previous launcher. Compare package identity and signing certificate before any update. The instrumentation opens actual app routes, takes PNG screenshots and records visible package in manifest.tsv. It does not configure SSH credentials, download models, run remote commands or send requests to an AI service. Only use fictitious data; review images for private information before sharing. On a PC with ADB: bash scripts/capture-craka-review.sh SERIAL NEW_OUTPUT_DIRECTORY. The test harness itself needs CI compilation and a real Android run; it has not captured screenshots yet.

| Screen | Source | Capture |
| --- | --- | --- |
| OWL/Borealis desktop | ui/home/Launcher.kt, Home.kt, assets/craka/borealis | auto 01; verify widgets and pager |
| CLI workspace | ui/home/LinuxWorkspace.kt | auto 02; verify scroll, completion and history |
| Assistant full/compact/settings | craka/AssistantActivity.kt | auto 03–05 |
| Actual Android system voice sheet (compact/expanded) | craka/SenkoVoiceSession.kt | manual role selection + system gesture; record timestamp |
| CRAKA AI | craka/CrakaAi.kt | auto 06; chat, expanded tools, cancellation manual |
| Server profiles/SSH/SFTP | craka/ServerScreens.kt | auto 07–09 empty; edit dialog and authorized test connection manual |
| Server monitor | craka/DeveloperToolkit.kt | auto 10; authorized read-only result manual |
| Network | craka/CrakaActivity.kt | auto 11 |
| Git | craka/GitWorkspace.kt | auto 12; stopped/running states |
| Infrastructure | craka/InfrastructureBoard.kt | auto 13; no real actions |
| AURA Studio | craka/AuraGlass.kt | auto 14; materials and quality manual |
| Installer | craka/AssistantSetup.kt | auto 15; progress/pause/resume manual |
| Workspace pack | craka/WorkspacePackScreen.kt | auto 16 |
| System diagnostics | craka/SenkoSystem.kt | auto 17 |
| Workspace settings | craka/CrakaActivity.kt | auto 18 |
| App drawer / OWL control centre | ui/home, assets/craka/borealis/panel.owl | manual |
| Memory / Council | craka/CoreMemoryPanel.kt, AssistantCouncil.kt | manual |
| Model picker / inference monitor / chat settings | craka/CoreModelPicker.kt, InferenceMonitor.kt, CrakaAi.kt | manual |
| Shell workspace / project agent | craka/ShellWorkspace.kt, ProjectAgentDialog.kt | manual |
| Real Arch terminal, local files/editor | terminal, launcher file surfaces | manual; Linux installed |
| Safe recovery | craka/LauncherRecovery.kt | manual isolated test only |
| Android permission screens and DeX | OS/device UI | manual physical acceptance |

Auto screenshots are capture attempts, not proof of correct screen; the visible activity, layout, scroll, permission state and interaction must be reviewed. No external servers, paid model calls, signing secrets or physical Samsung evidence have been tested. Full specification and owner-signing gates remain open.
