package com.nexusstock.bot

import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las reglas locales solo modifican un producto si el nombre coincide entero (issue #3). */
class NombreExactoTest {
    private val repo = FakeRepository()
    private val bot = RuleBasedNexus(repo)

    private fun quantities() = repo.products.value.associate { it.name to it.quantity }

    @Test
    fun `eliminar con un trozo del nombre pregunta y no borra`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        val reply = bot.reply("elimina torn")

        assertEquals(1, repo.getAll().size)
        assertTrue(reply.contains("¿Te refieres a **Tornillos**?"))
    }

    @Test
    fun `añadir con varias coincidencias pregunta cuál y no suma`() = runBlocking {
        repo.save(Product(name = "Tuercas M6", quantity = 5))
        repo.save(Product(name = "Tuercas M8", quantity = 5))

        val reply = bot.reply("añade 10 tuercas")

        assertEquals(mapOf("Tuercas M6" to 5, "Tuercas M8" to 5), quantities())
        assertTrue(reply.contains("Tuercas M6") && reply.contains("Tuercas M8"))
        assertTrue(reply.contains("¿Cuál quieres?"))
    }

    @Test
    fun `retirar con un trozo del nombre pregunta y no resta`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        bot.reply("quita 3 torn")

        assertEquals(10, quantities()["Tornillos"])
    }

    @Test
    fun `el nombre completo funciona sin mayúsculas ni tildes`() = runBlocking {
        repo.save(Product(name = "Tuercas M6", quantity = 5))
        repo.save(Product(name = "Tuercas M8", quantity = 5))
        repo.save(Product(name = "Cajas de cartón", quantity = 2))

        bot.reply("añade 10 tuercas m6")
        bot.reply("quita 1 cajas de carton")
        bot.reply("elimina TUERCAS M8")

        assertEquals(mapOf("Tuercas M6" to 15, "Cajas de cartón" to 1), quantities())
    }

    @Test
    fun `añadir un producto que no se parece a ninguno lo crea`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        bot.reply("añade 4 arandelas")

        assertEquals(mapOf("Tornillos" to 10, "arandelas" to 4), quantities())
    }

    @Test
    fun `retirar o eliminar algo que no existe no toca nada`() = runBlocking {
        repo.save(Product(name = "Tornillos", quantity = 10))

        assertTrue(bot.reply("quita 2 clavos").contains("No encuentro"))
        assertTrue(bot.reply("elimina clavos").contains("No encuentro"))
        assertEquals(mapOf("Tornillos" to 10), quantities())
    }
}
