package com.nexusstock.bot

import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las herramientas de la IA tampoco actúan sobre un único producto parecido (issue #3). */
class NombreExactoIaTest {
    private val repo = FakeRepository()
    private val tools = InventoryTools(repo)

    private suspend fun run(tool: String, args: String) = JSONObject(tools.execute(tool, args))

    @Test
    fun `eliminar con un trozo del nombre devuelve error y no borra`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        val result = run("eliminar_producto", """{"nombre":"torn"}""")

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").contains("Tornillos"))
        assertEquals(1, repo.getAll().size)
    }

    @Test
    fun `ajustar stock con un trozo del nombre no suma ni crea otro producto`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        val result = run("ajustar_stock", """{"nombre":"torn","cantidad":5}""")

        assertFalse(result.getBoolean("ok"))
        assertEquals(listOf("Tornillos" to 10), repo.getAll().map { it.name to it.quantity })
    }

    @Test
    fun `con el nombre exacto sí actúa`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        val result = run("ajustar_stock", """{"nombre":"tornillos","cantidad":-3}""")

        assertTrue(result.getBoolean("ok"))
        assertEquals(7, repo.getAll().single().quantity)
    }

    @Test
    fun `ajustar stock de un producto que no se parece a ninguno lo crea`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        val result = run("ajustar_stock", """{"nombre":"Arandelas","cantidad":4}""")

        assertTrue(result.getBoolean("ok"))
        assertEquals(2, repo.getAll().size)
    }
}
