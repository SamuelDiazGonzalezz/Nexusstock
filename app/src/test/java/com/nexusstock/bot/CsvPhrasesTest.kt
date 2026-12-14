package com.nexusstock.bot

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Acciones falsas que solo apuntan lo que Nexus ha pedido. */
internal class FakeAppActions(
    var exported: ExportedCsv? = ExportedCsv("nexusstock-2026-12-14.csv", 3),
    var repeated: String? = null
) : AppActions {
    var importRequests = 0
    var exportRequests = 0
    override fun requestCsvImport() { importRequests++ }
    override suspend fun exportCsv(): ExportedCsv? { exportRequests++; return exported }
    override fun repeatedInPendingImport(): String? = repeated
}

class CsvPhrasesTest {
    private val repo = FakeRepository()
    private val actions = FakeAppActions()
    private val bot = RuleBasedNexus(repo, actions)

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

        actions.repeated = "Estos productos ya existen y se reemplazan:\n• **Agua**: 12 → 24 uds."
        assertEquals(actions.repeated, bot.reply("¿cuáles se repiten?"))
    }

    @Test
    fun `con el inventario vacio no exporta`() = runBlocking {
        actions.exported = null
        assertTrue(bot.reply("exporta el inventario").contains("No hay productos"))
    }
}
