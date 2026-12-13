package com.nexusstock.bot

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NexusBotTest {
    private val repo = FakeRepository()
    private var key = ""
    private val createdWith = mutableListOf<String>()

    /** API falsa que siempre contesta con el mismo texto. */
    private fun answering(text: String) = ChatCompletionApi {
        JSONObject().put(
            "choices", JSONArray().put(
                JSONObject().put("message", JSONObject().put("role", "assistant").put("content", text))
            )
        )
    }

    private val bot = NexusBot(
        apiKey = { key },
        createAi = { k ->
            createdWith += k
            GroqNexus(answering("IA con $k"), InventoryTools(repo), "modelo")
        },
        local = RuleBasedNexus(repo)
    )

    @Test
    fun `sin clave usa las reglas locales`() = runBlocking {
        assertFalse(bot.isAiEnabled)
        assertFalse(bot.reply("lista").startsWith("IA"))
        assertTrue(createdWith.isEmpty())
    }

    @Test
    fun `al guardar una clave pasa a usar la IA sin reiniciar`() = runBlocking {
        bot.reply("lista")
        key = "gsk_uno"
        assertTrue(bot.isAiEnabled)
        assertEquals("IA con gsk_uno", bot.reply("hola"))
    }

    @Test
    fun `reutiliza el motor mientras la clave no cambie`() = runBlocking {
        key = "gsk_uno"
        bot.reply("hola")
        bot.reply("otra vez")
        key = "gsk_dos"
        assertEquals("IA con gsk_dos", bot.reply("hola"))
        assertEquals(listOf("gsk_uno", "gsk_dos"), createdWith)
    }

    @Test
    fun `al borrar la clave vuelve al modo basico`() = runBlocking {
        key = "gsk_uno"
        bot.reply("hola")
        key = ""
        assertFalse(bot.isAiEnabled)
        assertFalse(bot.reply("lista").startsWith("IA"))
    }
}
