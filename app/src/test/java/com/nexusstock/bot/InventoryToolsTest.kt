package com.nexusstock.bot

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class InventoryToolsTest {
    private val repo = FakeRepository()
    private val tools = InventoryTools(repo)

    @Test
    fun `guardar_producto acepta varias categorias y las devuelve`() = runBlocking {
        val result = JSONObject(
            tools.execute("guardar_producto", """{"nombre":"Agua","categorias":["Bebidas","Frío"]}""")
        )
        assertEquals(listOf("Bebidas", "Frío"), repo.findByName("Agua")?.categories)
        val categories = result.getJSONObject("producto").getJSONArray("categorias")
        assertEquals(listOf("Bebidas", "Frío"), List(categories.length()) { categories.getString(it) })
    }

    @Test
    fun `guardar_producto sin categorias conserva las que tenia`() = runBlocking {
        tools.execute("guardar_producto", """{"nombre":"Agua","categorias":["Bebidas"]}""")
        tools.execute("guardar_producto", """{"nombre":"Agua","cantidad":4}""")
        assertEquals(listOf("Bebidas"), repo.findByName("Agua")?.categories)
        assertEquals(4, repo.findByName("Agua")?.quantity)
    }
}
