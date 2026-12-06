package dev.omalauncher.terminal

sealed interface TerminalCompletion {
    data class Exited(val code: Int) : TerminalCompletion
    data object Closed : TerminalCompletion
    data object Unavailable : TerminalCompletion
}

internal class TerminalCompletionTracker(private var listener: ((TerminalCompletion) -> Unit)?) {
    fun complete(result: TerminalCompletion) {
        val notify = listener
        listener = null
        notify?.invoke(result)
    }
}
