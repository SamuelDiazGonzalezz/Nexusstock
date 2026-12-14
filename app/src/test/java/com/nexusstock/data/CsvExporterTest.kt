package com.nexusstock.data

import com.nexusstock.bot.FakeRepository
import com.nexusstock.data.csv.CsvExporter
import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CsvExporterTest {

    private val repo = FakeRepository()
    private val exporter = CsvExporter(repo)

    @Test
    fun `exporta todos los productos con la fecha en el nombre`() = runBlocking {
        repo.save(Product(name = "Agua", quantity = 3))
        repo.save(Product(name = "Zumo", quantity = 1))

        val export = exporter.export(LocalDate.of(2026, 12, 14))!!

        assertEquals("nexusstock-2026-12-14.csv", export.fileName)
        assertEquals(2, export.productCount)
        assertTrue(export.content.contains("Agua;;3;0;0,00"))
    }

    @Test
    fun `con el inventario vacio no hay nada que exportar`() = runBlocking {
        assertNull(exporter.export())
    }

    @Test
    fun `reconoce las peticiones de exportar`() {
        listOf("exporta el inventario", "Exportar CSV", "pásame el csv", "descarga el inventario", "exporta")
            .forEach { assertTrue(it, CsvExporter.isExportRequest(it)) }
        listOf("añade 10 tornillos", "lista", "inventario", "comparte tornillos", "cómo importo un csv")
            .forEach { assertFalse(it, CsvExporter.isExportRequest(it)) }
    }
}
