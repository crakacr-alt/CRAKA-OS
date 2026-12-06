package dev.omalauncher.terminal

import org.junit.Assert.*
import org.junit.Test

class TerminalCompletionTest {
    @Test fun exitReportsActualCodeExactlyOnce() {
        val results = mutableListOf<TerminalCompletion>()
        val tracker = TerminalCompletionTracker { results.add(it) }
        tracker.complete(TerminalCompletion.Exited(7))
        tracker.complete(TerminalCompletion.Closed)
        assertEquals(listOf(TerminalCompletion.Exited(7)), results)
    }

    @Test fun closedWindowCannotBecomeSuccessfulExit() {
        val results = mutableListOf<TerminalCompletion>()
        val tracker = TerminalCompletionTracker { results.add(it) }
        tracker.complete(TerminalCompletion.Closed)
        tracker.complete(TerminalCompletion.Exited(0))
        assertEquals(listOf(TerminalCompletion.Closed), results)
    }

    @Test fun unavailableIsNotAnExitAndCannotBeOverwritten() {
        val results = mutableListOf<TerminalCompletion>()
        val tracker = TerminalCompletionTracker { results.add(it) }
        tracker.complete(TerminalCompletion.Unavailable)
        tracker.complete(TerminalCompletion.Exited(0))
        assertEquals(listOf(TerminalCompletion.Unavailable), results)
    }

    @Test fun listenerIsReleasedBeforeReentrantCompletion() {
        var calls = 0
        lateinit var tracker: TerminalCompletionTracker
        tracker = TerminalCompletionTracker {
            calls++
            tracker.complete(TerminalCompletion.Closed)
        }
        tracker.complete(TerminalCompletion.Exited(0))
        assertEquals(1, calls)
        TerminalCompletionTracker(null).complete(TerminalCompletion.Closed)
    }
}
