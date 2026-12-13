package com.nexusstock.data

import com.nexusstock.bot.FakeRepository
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowStockTest {

    @Test
    fun `el minimo por defecto es 0`() {
        assertEquals(0, Product(name = "Cinta").minStock)
    }

    @Test
    fun `con minimo 0 nunca avisa, aunque no quede stock`() {
        assertFalse(Product(name = "Cinta", quantity = 0, minStock = 0).isLowStock)
    }

    @Test
    fun `con minimo mayor que 0 avisa al llegar al minimo`() {
        assertTrue(Product(name = "Agua", quantity = 5, minStock = 5).isLowStock)
        assertTrue(Product(name = "Agua", quantity = 0, minStock = 5).isLowStock)
        assertFalse(Product(name = "Agua", quantity = 6, minStock = 5).isLowStock)
    }

    @Test
    fun `un producto creado desde el chat no sale en stock bajo`() = runBlocking {
        val repo = FakeRepository()
        val bot = RuleBasedNexus(repo)
        bot.reply("Añade 2 tornillos")
        assertEquals(0, repo.findByName("tornillos")?.minStock)
        assertTrue(bot.reply("¿qué falta por reponer?").contains("Todo en orden"))
    }
}
