package dev.omalauncher.craka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoreMemorySearchTest {
    @Test fun noSearchableTermsCannotSelectAllNotes() {
        listOf("", " ", "?!", "я", "OK").forEach {
            assertNull(memoryMatchExpression(it))
        }
    }

    @Test fun expressionsUseQuotedUnicodeTerms() {
        assertEquals("\"сервер\" OR \"Linux\"", memoryMatchExpression("сервер Linux сервер"))
    }

    @Test fun queryOperatorsAreNotInterpolatedAsFtsSyntax() {
        assertEquals("\"alpha\" OR \"NOT\" OR \"beta\"", memoryMatchExpression("alpha\" NOT beta*"))
    }
}
