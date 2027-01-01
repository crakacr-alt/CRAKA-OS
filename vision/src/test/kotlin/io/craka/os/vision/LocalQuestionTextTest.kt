package io.craka.os.vision

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Message
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalQuestionTextTest {
    @Test fun onlyVisibleTextIsCollected() {
        val message = Message.model(
            contents = Contents.of(Content.Text("hello "), Content.Text("world")),
            channels = mapOf("thinking" to "not a visible answer"),
        )
        assertEquals("hello world", visibleMessageText(message))
    }

    @Test fun emptyResponseStaysEmpty() {
        val message = Message.model(channels = mapOf("thinking" to "not a visible answer"))
        assertEquals("", visibleMessageText(message))
    }
}
