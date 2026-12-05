package dev.omalauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherNavigationTest {
    @Test fun explicitLinuxSwitchCancelsPendingWidgetNavigation() {
        val state = LauncherState()
        state.openWidgetPage(2)
        state.openLinuxWorkspace()
        assertTrue(state.showWorkspace)
        assertNull(state.requestedPage)
    }

    @Test fun anExplicitPageRequestRevealsWidgets() {
        val state = LauncherState()
        assertTrue(state.showWorkspace)
        state.openWidgetPage(3)
        assertFalse(state.showWorkspace)
        assertEquals(3, state.requestedPage)
    }

    @Test fun aNormalHomePageRequestKeepsLinuxMode() {
        val state = LauncherState()
        state.requestedPage = 1
        assertTrue(state.showWorkspace)
        assertEquals(1, state.requestedPage)
    }

    @Test fun anotherWidgetPageRequestKeepsWidgetsVisible() {
        val state = LauncherState()
        state.openWidgetPage(2)
        state.openWidgetPage(4)
        assertFalse(state.showWorkspace)
        assertEquals(4, state.requestedPage)
    }
}
