package dev.omalauncher.craka

import org.junit.Assert.assertEquals
import org.junit.Test

class SenkoGreetingTest {
    @Test fun boundaries() {
        assertEquals("Доброй ночи, Иван!", senkoGreeting(4, "Иван", true))
        assertEquals("Доброе утро, Иван!", senkoGreeting(5, "Иван", true))
        assertEquals("Доброе утро!", senkoGreeting(11, "", true))
        assertEquals("Добрый день!", senkoGreeting(12, "", true))
        assertEquals("Добрый день!", senkoGreeting(17, "", true))
        assertEquals("Добрый вечер!", senkoGreeting(18, "", true))
        assertEquals("Добрый вечер!", senkoGreeting(22, "", true))
        assertEquals("Доброй ночи!", senkoGreeting(23, "", true))
        assertEquals("Good night!", senkoGreeting(0, " ", false))
    }
}
