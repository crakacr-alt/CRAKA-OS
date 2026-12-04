package dev.omalauncher.craka

import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.OwlKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ShellWorkspaceTest {
    @Test
    fun generatesCompilablePanelAndWidget() {
        val design = parseWorkspaceDesign("""{"title":"Моя панель","tools":["servers","sftp","infra"]}""")
        assertEquals(listOf(WorkspaceTool.Servers, WorkspaceTool.Sftp, WorkspaceTool.Infrastructure), design.tools)
        for ((panel, kind) in listOf(true to OwlKind.Panel, false to OwlKind.Widget)) {
            assertEquals(kind, Compiler.compile(workspaceOwl(design, panel) { "Test label" }).kind)
        }
    }

    @Test
    fun acceptsOnlyKnownToolsAndPlainTitles() {
        val invalid = listOf(
            """{"title":"Ops","tools":["servers","servers"]}""",
            """{"title":"Ops","tools":["files","unknown"]}""",
            """{"title":"Ops","tools":["git","sftp"],"script":"ignored"}""",
            """{"title":"Ops\"","tools":["git","sftp"]}""",
        )
        invalid.forEach { assertThrows(RuntimeException::class.java) { parseWorkspaceDesign(it) } }
    }
}
