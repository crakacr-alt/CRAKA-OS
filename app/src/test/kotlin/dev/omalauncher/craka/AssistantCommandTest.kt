package dev.omalauncher.craka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantCommandTest {
    @Test fun recognizesTwoLanguagesAndNormalizesSpeech() {
        assertEquals(AssistantCommand.Torch(true), fastAssistantCommand(" Включи   фонарик! "))
        assertEquals(AssistantCommand.Torch(false), fastAssistantCommand("Turn off the flashlight."))
        assertEquals(AssistantCommand.Info.Time, fastAssistantCommand("Который час?"))
        assertEquals(AssistantCommand.Page.Wifi, fastAssistantCommand("Open Wi-Fi settings"))
        assertEquals(AssistantCommand.Media.Next, fastAssistantCommand("Следующий трек"))
    }

    @Test fun checksTypedArguments() {
        assertEquals(AssistantCommand.Volume(0), fastAssistantCommand("set volume to 0 percent"))
        assertEquals(AssistantCommand.Brightness(100), fastAssistantCommand("яркость на 100%"))
        assertEquals(AssistantCommand.Alarm(7, 30), fastAssistantCommand("поставь будильник на 07:30"))
        assertEquals(AssistantCommand.Timer(300), fastAssistantCommand("set a timer for 5 minutes"))
        assertEquals(AssistantCommand.OpenApp("карты"), fastAssistantCommand("Открой приложение Карты"))
        assertNull(fastAssistantCommand("set brightness to 101%"))
        assertNull(fastAssistantCommand("set an alarm for 24:00"))
        assertNull(fastAssistantCommand("поставь таймер на 0 минут"))
    }

    @Test fun routesExplicitWorkspaceProjectsToPreview() {
        assertTrue(assistantWorkspaceRequest("Создай рабочий стол для Python"))
        assertTrue(assistantWorkspaceRequest("Build a battery widget"))
        assertFalse(assistantWorkspaceRequest("Расскажи, как создать виджет"))
        assertFalse(assistantWorkspaceRequest("Добавь заметку"))
    }

    @Test fun doesNotInterpretMentionsAsCommands() {
        assertNull(fastAssistantCommand("Напиши виджет с кнопкой «включи фонарик»"))
        assertNull(fastAssistantCommand("Do not turn on flashlight"))
        assertNull(fastAssistantCommand("open app Chrome; echo test"))
    }
}
