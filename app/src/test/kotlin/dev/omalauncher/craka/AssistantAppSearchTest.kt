package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class AssistantAppSearchTest {
    private val telegram = AssistantApp("Telegram", "org.telegram.messenger", "Main")
    private val telegramX = AssistantApp("Telegram X", "org.thunderdog.challegram", "Main")
    private val calculator = AssistantApp("Калькулятор", "example.calc", "Main", listOf("Calculator"))
    private val apps = listOf(telegram, telegramX, calculator)

    @Test fun naturalOpenRequestsDoNotNeedApplicationKeyword() {
        assertEquals(AssistantCommand.OpenApp("телег"), fastAssistantCommand("Открой телег"))
        assertEquals(AssistantCommand.OpenApp("calculator"), fastAssistantCommand("Launch Calculator"))
        assertEquals(AssistantCommand.OpenApp("chatgpt"), fastAssistantCommand("Открой «ChatGPT»"))
        assertNull(fastAssistantCommand("Расскажи как открыть Telegram"))
        assertNull(fastAssistantCommand("open Telegram; echo test"))
    }

    @Test fun partialNamesAndTransliterationProduceChoices() {
        val matches = rankAssistantApps("телег", apps)
        assertEquals(setOf(telegram, telegramX), matches.map { it.app }.toSet())
        assertTrue(matches.all { it.score < 100 })
    }

    @Test fun localizedLabelsAndExactNamesTakePriority() {
        assertEquals(telegram, rankAssistantApps("Telegram", apps).single().app)
        assertEquals(100, rankAssistantApps("calculator", apps).single().score)
        assertEquals(calculator, rankAssistantApps("калькулятор", apps).single().app)
    }

    @Test fun typosNeverBecomeAutomaticExactMatches() {
        val matches = rankAssistantApps("telegarm", apps)
        assertTrue(matches.any { it.app == telegram })
        assertTrue(matches.all { it.score < 100 })
        assertTrue(rankAssistantApps("unrelated", apps).isEmpty())
    }

    @Test fun wrongKeyboardLayoutProducesSuggestionsInBothDirections() {
        val latin = rankAssistantApps("еудупкфь", apps).single()
        assertEquals(telegram, latin.app)
        assertTrue(latin.score < 100)
        val cyrillic = rankAssistantApps("rfkmrekznjh", apps).single()
        assertEquals(calculator, cyrillic.app)
        assertTrue(cyrillic.score < 100)
    }

    @Test fun aLiteralNameWinsOverAKeyboardSuggestion() {
        val literal = AssistantApp("Еудупкфь", "example.literal", "Main")
        assertEquals(literal, rankAssistantApps("еудупкфь", apps + literal).single().app)
        assertTrue(rankAssistantApps("еудупкфm", apps).isEmpty())
    }

    @Test fun identicalLabelsRemainSeparateAndAliasesAreInstalledOnly() {
        val second = telegram.copy(packageName = "example.other.telegram")
        assertEquals(2, rankAssistantApps("telegram", apps + second).size)
        assertEquals(telegram, rankAssistantApps("телега", apps).single().app)
        assertTrue(rankAssistantApps("телега", listOf(calculator)).isEmpty())
    }

    @Test fun numberedChoicesSupportBothLanguages() {
        assertEquals(2, assistantAppChoiceNumber("номер 2"))
        assertEquals(1, assistantAppChoiceNumber("Первое"))
        assertEquals(3, assistantAppChoiceNumber("choose three"))
        assertNull(assistantAppChoiceNumber("open Telegram"))
    }
}
