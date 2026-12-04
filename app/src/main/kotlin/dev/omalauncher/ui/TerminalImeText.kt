package dev.omalauncher.ui

private val terminalNewline = Regex("\\r\\n|[\\r\\n]")

internal fun deliverTerminalImeText(
    composition: CharSequence,
    committed: CharSequence,
    type: (CharSequence) -> Unit,
    enter: () -> Unit,
) {
    if (composition.isNotEmpty() && (committed.startsWith('\r') || committed.startsWith('\n'))) type(composition)
    committed.split(terminalNewline).forEachIndexed { index, line ->
        if (index > 0) enter()
        if (line.isNotEmpty()) type(line)
    }
}
