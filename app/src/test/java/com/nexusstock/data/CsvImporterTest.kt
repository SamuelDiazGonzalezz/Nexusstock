package com.nexusstock.data

import com.nexusstock.bot.FakeRepository
import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.csv.CsvProductRow
import com.nexusstock.data.csv.ReplaceExisting
import com.nexusstock.data.model.Product
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImporterTest {

    private val repo = FakeRepository()
    private val importer = CsvImporter(repo)

    @Test
    fun `separa productos nuevos de los que ya existen sin guardar nada`() = runBlocking {
        repo.save(Product(name = "Agua", quantity = 5))
        val csv = "nombre;cantidad\nagua;24\nZumo;10\nPan;x"

        val plan = importer.plan(csv)

        assertEquals(listOf("Zumo"), plan.toCreate.map { it.name })
        assertEquals(listOf("Agua"), plan.toUpdate.map { it.name })
        assertEquals(listOf(4), plan.errors.map { it.line })
        assertEquals(5, repo.findByName("Agua")?.quantity)
        assertEquals(1, repo.getAll().size)
    }

    @Test
    fun `al aplicar se reemplazan los existentes y se crean los nuevos`() = runBlocking {
        repo.save(Product(name = "Agua", categories = listOf("Bebidas"), quantity = 5, minStock = 2, price = 0.5))

        val plan = importer.plan("nombre;cantidad;precio\nAgua;24;0,65\nZumo;10;1,20")
        val saved = importer.apply(plan)

        assertEquals(2, saved)
        val agua = repo.findByName("Agua")!!
        assertEquals(24, agua.quantity)
        assertEquals(0.65, agua.price, 0.0001)
        // las columnas que no venían en el CSV se conservan
        assertEquals(listOf("Bebidas"), agua.categories)
        assertEquals(2, agua.minStock)
        assertEquals(10, repo.findByName("Zumo")?.quantity)
    }

    @Test
    fun `reemplazar cambia solo los campos que trae la fila`() {
        val existing = Product(id = 7, name = "Agua", categories = listOf("Bebidas"), quantity = 5, minStock = 2, price = 0.5)

        val merged = ReplaceExisting.merge(existing, CsvProductRow(2, "agua", categories = listOf("Frío"), quantity = 30))

        assertEquals(existing.copy(categories = listOf("Frío"), quantity = 30), merged)
    }

    @Test
    fun `el resumen cuenta cada caso y avisa si no hay nada que importar`() = runBlocking {
        val plan = importer.plan("nombre;cantidad\nZumo;10\nPan;x")
        val summary = plan.summary("compras.csv")

        assertTrue(summary.contains("1 producto nuevo"))
        assertTrue(summary.contains("fila 3"))
        assertTrue(summary.contains("¿Lo importo?"))
        assertFalse("sin existentes no se menciona", summary.contains("ya existe"))

        val empty = importer.plan("nombre;cantidad\nPan;x")
        assertFalse(empty.hasChanges)
        assertTrue(empty.summary("malo.csv").contains("No hay nada que importar"))
    }

    @Test
    fun `reconoce las peticiones de importar`() {
        listOf("quiero importar un archivo", "Importa un CSV", "sube el inventario", "cargar un fichero")
            .forEach { assertTrue(it, CsvImporter.isImportRequest(it)) }
        listOf("exporta el inventario", "añade 10 tornillos", "importante: revisa el stock", "lista")
            .forEach { assertFalse(it, CsvImporter.isImportRequest(it)) }
    }

    @Test
    fun `lista los productos repetidos con la cantidad de antes y la nueva`() = runBlocking {
        repo.save(Product(name = "Agua", quantity = 12))
        repo.save(Product(name = "Pan", quantity = 5))
        val plan = importer.plan("nombre;cantidad\nAgua;24\nPan;5\nZumo;3")

        val repeated = plan.repeatedSummary()
        assertTrue(repeated, repeated.contains("**Agua**: 12 → 24 uds."))
        assertTrue(repeated, repeated.contains("**Pan**: 5 uds. (sin cambios)"))
        assertFalse(repeated, repeated.contains("Zumo"))

        val onlyNew = importer.plan("nombre;cantidad\nZumo;3").repeatedSummary()
        assertTrue(onlyNew.contains("todos son nuevos"))
    }

    @Test
    fun `se puede quitar un producto o cambiar su cantidad antes de importar`() = runBlocking {
        repo.save(Product(name = "Agua", quantity = 12))
        val plan = importer.plan("nombre;cantidad\nAgua;24\nTornillos;20\nZumo;3")

        val edited = plan.exclude("zumo").minus("tornillos", 5).withQuantity("Agua", 30)

        assertEquals(listOf("Tornillos"), edited.toCreate.map { it.name })
        assertEquals(15, edited.find("Tornillos").quantity)
        assertEquals(30, edited.find("agua").quantity)
        assertEquals(2, edited.products.size)
        assertTrue(edited.details(), edited.details().contains("**Agua**: 30 uds. (ahora 12)"))
    }

    @Test
    fun `nombres que no estan o son ambiguos dan un error claro`() = runBlocking {
        val plan = importer.plan("nombre;cantidad\nTornillos 3mm;5\nTornillos 5mm;5")
        val ambiguous = runCatching { plan.find("tornillos") }.exceptionOrNull()
        assertTrue(ambiguous?.message.orEmpty().contains("ambiguo"))
        val missing = runCatching { plan.exclude("clavos") }.exceptionOrNull()
        assertTrue(missing?.message.orEmpty().contains("no está"))
    }
}
