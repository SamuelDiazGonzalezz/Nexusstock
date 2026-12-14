package com.nexusstock.bot

import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.csv.ImportPlan
import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Acciones falsas que solo apuntan lo que Nexus ha pedido. */
internal class FakeAppActions(
    var exported: ExportedCsv? = ExportedCsv("nexusstock-2026-12-14.csv", 3),
    var pending: ImportPlan? = null
) : AppActions {
    var importRequests = 0
    var exportRequests = 0
    var imported: List<Product>? = null
    override fun requestCsvImport() { importRequests++ }
    override suspend fun exportCsv(): ExportedCsv? { exportRequests++; return exported }
    var kept = 0
    override fun pendingImport(): ImportPlan? = pending
    override fun keepPendingImport() { kept++ }
    override fun updatePendingImport(plan: ImportPlan) { pending = plan }
    override suspend fun confirmPendingImport(): Int? {
        val plan = pending ?: return null
        imported = plan.products
        pending = null
        return plan.products.size
    }
    override fun cancelPendingImport(): Boolean = (pending != null).also { pending = null }
}

class CsvPhrasesTest {
    private val repo = FakeRepository()
    private val actions = FakeAppActions()
    private val bot = RuleBasedNexus(repo, actions)

    private fun pendingPlan() = runBlocking {
        repo.save(Product(name = "Agua", quantity = 12))
        CsvImporter(repo).plan("nombre;cantidad\nAgua;24\nTornillos;20\nZumo;3")
    }

    @Test
    fun `sin IA las frases fijas siguen importando y exportando`() = runBlocking {
        assertEquals(RuleBasedNexus.IMPORT_PROMPT, bot.reply("quiero importar un archivo"))
        assertEquals(1, actions.importRequests)

        val export = bot.reply("exporta el inventario")
        assertEquals(1, actions.exportRequests)
        assertTrue(export, export.contains("nexusstock-2026-12-14.csv"))
    }

    @Test
    fun `cuales se repiten solo responde si hay una importacion pendiente`() = runBlocking {
        assertEquals(RuleBasedNexus.HELP, bot.reply("¿cuáles se repiten?"))

        actions.pending = pendingPlan()
        assertTrue(bot.reply("¿cuáles se repiten?").contains("**Agua**: 12 → 24 uds."))
        assertEquals("la importación sigue pendiente", 1, actions.kept)

        bot.reply("lista")
        assertEquals("otra operación no la mantiene", 1, actions.kept)
    }

    @Test
    fun `importa todo sin 5 tornillos resta antes de guardar`() = runBlocking {
        actions.pending = pendingPlan()

        val reply = bot.reply("importa todo sin 5 tornillos")

        assertTrue(reply, reply.contains("he importado **3**"))
        assertEquals(15, actions.imported!!.single { it.name == "Tornillos" }.quantity)
    }

    @Test
    fun `sin un producto lo quita y espera confirmacion`() = runBlocking {
        actions.pending = pendingPlan()

        val reply = bot.reply("sin zumo")

        assertTrue(reply, reply.contains("¿Lo importo?"))
        assertEquals(2, actions.pending!!.products.size)
        assertNull(actions.imported)
    }

    @Test
    fun `cancela descarta la importacion`() = runBlocking {
        actions.pending = pendingPlan()
        bot.reply("cancela")
        assertNull(actions.pending)
    }

    @Test
    fun `con el inventario vacio no exporta`() = runBlocking {
        actions.exported = null
        assertTrue(bot.reply("exporta el inventario").contains("No hay productos"))
    }
}
