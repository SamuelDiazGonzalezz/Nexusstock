package com.nexusstock.bot

import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

class GroqNexusTest {
    private val repo = FakeRepository()
    private val tools = InventoryTools(repo)

    /** API falsa que devuelve las respuestas en orden y guarda las peticiones recibidas. */
    private class ScriptedApi(vararg responses: () -> JSONObject) : ChatCompletionApi {
        private val queue = ArrayDeque(responses.toList())
        val requests = mutableListOf<JSONObject>()
        override suspend fun complete(request: JSONObject): JSONObject {
            requests += JSONObject(request.toString())
            return queue.removeFirst().invoke()
        }
    }

    private fun toolCall(id: String, name: String, args: String) = JSONObject().put(
        "choices", JSONArray().put(
            JSONObject().put(
                "message", JSONObject()
                    .put("role", "assistant")
                    .put("content", JSONObject.NULL)
                    .put(
                        "tool_calls", JSONArray().put(
                            JSONObject().put("id", id).put("type", "function")
                                .put("function", JSONObject().put("name", name).put("arguments", args))
                        )
                    )
            )
        )
    )

    private fun answer(text: String) = JSONObject().put(
        "choices", JSONArray().put(JSONObject().put("message", JSONObject().put("role", "assistant").put("content", text)))
    )

    @Test
    fun `ejecuta la herramienta y devuelve la respuesta final`() = runBlocking {
        val api = ScriptedApi(
            { toolCall("call_1", "ajustar_stock", """{"nombre":"Tornillos","cantidad":10}""") },
            { answer("Añadidas 10 uds. de **Tornillos**.") }
        )
        val reply = GroqNexus(api, tools, "openai/gpt-oss-120b").reply("mete 10 tornillos")

        assertEquals("Añadidas 10 uds. de **Tornillos**.", reply)
        assertEquals(10, repo.findByName("Tornillos")?.quantity)
        val toolMessage = api.requests[1].getJSONArray("messages").let { it.getJSONObject(it.length() - 1) }
        assertEquals("tool", toolMessage.getString("role"))
        assertEquals("call_1", toolMessage.getString("tool_call_id"))
        assertTrue(api.requests[0].getJSONArray("tools").length() > 0)
    }

    @Test
    fun `nombre ambiguo devuelve error al modelo sin modificar nada`() = runBlocking {
        repo.save(Product(name = "Tornillos M4", quantity = 5))
        repo.save(Product(name = "Tornillos M6", quantity = 5))
        val result = JSONObject(tools.execute("eliminar_producto", """{"nombre":"Tornillos"}"""))

        assertFalse(result.getBoolean("ok"))
        assertEquals(2, repo.getAll().size)
    }

    /** Nexus con una clave guardada que siempre usa el motor de IA indicado. */
    private fun botWith(ai: GroqNexus) = NexusBot(apiKey = { "gsk_test" }, createAi = { ai }, local = RuleBasedNexus(repo))

    @Test
    fun `sin conexion usa las reglas locales`() = runBlocking {
        val failing = GroqNexus(ScriptedApi({ throw IOException("sin red") }), tools, "m")
        val reply = botWith(failing).reply("añade 4 tuercas")

        assertEquals(4, repo.findByName("tuercas")?.quantity)
        assertTrue(reply.contains("Modo sin conexión"))
    }

    @Test
    fun `sin internet lo explica en vez de dar el error tecnico`() = runBlocking {
        val offline = GroqNexus(ScriptedApi({ throw UnknownHostException("Unable to resolve host \"api.groq.com\"") }), tools, "m")
        val reply = NexusBot(apiKey = { "clave" }, createAi = { offline }, local = RuleBasedNexus(repo)).reply("lista")

        assertTrue(reply.contains("no hay conexión a internet"))
        assertFalse(reply.contains("api.groq.com"))
    }

    @Test
    fun `si falla tras ejecutar herramientas no repite la orden`() = runBlocking {
        val api = ScriptedApi(
            { toolCall("call_1", "ajustar_stock", """{"nombre":"Tuercas","cantidad":4}""") },
            { throw IOException("sin red") }
        )
        botWith(GroqNexus(api, tools, "m")).reply("añade 4 tuercas")

        assertEquals(4, repo.findByName("Tuercas")?.quantity)
    }

    @Test
    fun `la IA decide exportar e importar con las herramientas de la app`() = runBlocking {
        val actions = FakeAppActions()
        val api = ScriptedApi(
            { toolCall("call_1", "exportar_csv", "{}") },
            { answer("Listo, elige si lo guardas o lo compartes.") },
            { toolCall("call_2", "importar_csv", "{}") },
            { answer("Pulsa el botón para elegir el archivo.") }
        )
        val nexus = GroqNexus(api, InventoryTools(repo, actions), "openai/gpt-oss-120b")

        nexus.reply("pásame todo en un excel")
        assertEquals(1, actions.exportRequests)
        val exportResult = api.requests[1].getJSONArray("messages").let { it.getJSONObject(it.length() - 1) }
        assertTrue(exportResult.getString("content").contains("nexusstock-2026-12-14.csv"))

        nexus.reply("tengo un archivo con productos, mételo")
        assertEquals(1, actions.importRequests)

        val names = api.requests[0].getJSONArray("tools").let { tools ->
            List(tools.length()) { tools.getJSONObject(it).getJSONObject("function").getString("name") }
        }
        assertTrue(names.containsAll(listOf("importar_csv", "exportar_csv", "ver_repetidos")))
    }

    @Test
    fun `sin acciones de la app no se ofrecen las herramientas de CSV`() {
        val names = tools.definitions.let { defs ->
            List(defs.length()) { defs.getJSONObject(it).getJSONObject("function").getString("name") }
        }
        assertFalse(names.contains("exportar_csv"))
    }

    @Test
    fun `ver repetidos sin importacion pendiente devuelve un error para el modelo`() = runBlocking {
        val result = JSONObject(InventoryTools(repo, FakeAppActions()).execute("ver_repetidos", "{}"))
        assertFalse(result.getBoolean("ok"))
    }

    @Test
    fun `la IA cambia la importacion pendiente y la confirma`() = runBlocking {
        repo.save(Product(name = "Agua", quantity = 12))
        val actions = FakeAppActions(pending = com.nexusstock.data.csv.CsvImporter(repo).plan("nombre;cantidad\nAgua;24\nTornillos;20"))
        val api = ScriptedApi(
            { toolCall("call_1", "modificar_importacion", """{"cantidades":[{"nombre":"tornillos","cantidad":15}]}""") },
            { toolCall("call_2", "confirmar_importacion", "{}") },
            { answer("Importado con 15 tornillos.") }
        )
        GroqNexus(api, InventoryTools(repo, actions), "openai/gpt-oss-120b").reply("importa todo sin 5 tornillos")

        assertEquals(15, actions.imported!!.single { it.name == "Tornillos" }.quantity)
    }

    @Test
    fun `con un CSV pendiente la IA lo ve y no pide otro archivo`() = runBlocking {
        val actions = FakeAppActions(pending = com.nexusstock.data.csv.CsvImporter(repo).plan("nombre;cantidad\nTornillos;20"))
        val api = ScriptedApi(
            { toolCall("call_1", "importar_csv", "{}") },
            { answer("Ya tienes un archivo pendiente.") }
        )
        GroqNexus(api, InventoryTools(repo, actions), "openai/gpt-oss-120b").reply("importa todo sin 5 tornillos")

        val system = api.requests[0].getJSONArray("messages").getJSONObject(0).getString("content")
        assertTrue(system, system.contains("**Tornillos**: 20 uds."))
        assertEquals("no vuelve a pedir archivo", 0, actions.importRequests)
        val toolResult = api.requests[1].getJSONArray("messages").let { it.getJSONObject(it.length() - 1) }
        assertTrue(toolResult.getString("content").contains("modificar_importacion"))
    }
}
