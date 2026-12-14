package com.nexusstock.bot

import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comprueba que los errores llegan al usuario (o a la IA) sin texto técnico. */
class ErrorMessagesTest {
    private val repo = FakeRepository()
    private val tools = InventoryTools(repo)

    private fun failingWith(error: Exception) = GroqNexus(
        object : ChatCompletionApi {
            override suspend fun complete(request: JSONObject): JSONObject = throw error
        },
        tools,
        "m"
    )

    @Test
    fun `clave no valida se explica sin el codigo HTTP`() = runBlocking {
        val reply = NexusBot(apiKey = { "clave" }, createAi = { failingWith(GroqHttpException(401)) }, local = RuleBasedNexus(repo)).reply("lista")

        assertTrue(reply.contains("clave de la IA no es válida"))
        assertFalse(reply.contains("401"))
    }

    @Test
    fun `demasiadas consultas pide esperar`() {
        assertTrue(GroqHttpException(429).message!!.contains("espera un minuto"))
    }

    @Test
    fun `servicio caido se explica con palabras sencillas`() {
        assertTrue(GroqHttpException(503).message!!.contains("no está disponible"))
    }

    @Test
    fun `herramienta sin datos devuelve una explicacion y no el error de JSON`() = runBlocking {
        val result = JSONObject(tools.execute("consultar_producto", "{}"))

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").startsWith("Faltan datos"))
    }

    @Test
    fun `nombre ambiguo pide preguntar cual`() = runBlocking {
        repo.save(Product(name = "Tornillos M4"))
        repo.save(Product(name = "Tornillos M6"))
        val result = JSONObject(tools.execute("eliminar_producto", """{"nombre":"Tornillos"}"""))

        assertTrue(result.getString("error").contains("Hay varios productos"))
    }
}
