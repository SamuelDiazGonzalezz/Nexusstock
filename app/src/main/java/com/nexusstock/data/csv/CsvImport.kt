package com.nexusstock.data.csv

import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.InventoryRepository

/**
 * Patrón Strategy: decide cómo se combina una fila del CSV con un producto que ya existe.
 * Así se puede cambiar el criterio (reemplazar, sumar…) sin tocar el importador.
 */
fun interface DuplicatePolicy {
    fun merge(existing: Product, row: CsvProductRow): Product
}

/** Los datos del CSV sustituyen a los del producto. Las columnas que no venían se conservan. */
object ReplaceExisting : DuplicatePolicy {
    override fun merge(existing: Product, row: CsvProductRow) = existing.copy(
        categories = row.categories ?: existing.categories,
        quantity = row.quantity ?: existing.quantity,
        minStock = row.minStock ?: existing.minStock,
        price = row.price ?: existing.price
    )
}

/** Lo que se va a importar, para enseñarlo antes de guardar. */
data class ImportPlan(
    val toCreate: List<Product>,
    val toUpdate: List<Product>,
    val errors: List<CsvRowError>,
    /** Cómo estaban antes los productos de [toUpdate], por id, para enseñar qué cambia. */
    val previous: Map<Long, Product> = emptyMap()
) {
    val products: List<Product> get() = toCreate + toUpdate
    val hasChanges: Boolean get() = products.isNotEmpty()

    /** Resumen en texto para el chat. */
    fun summary(fileName: String): String = buildString {
        append("He leído **$fileName**:\n")
        // Solo se enseñan las líneas que aportan algo: "0 productos ya existen" sobra.
        if (toCreate.isNotEmpty()) append("• ${toCreate.size} ${plural(toCreate.size, "producto nuevo", "productos nuevos")}\n")
        if (toUpdate.isNotEmpty()) append("• ${toUpdate.size} ${plural(toUpdate.size, "producto ya existe y se reemplaza", "productos ya existen y se reemplazan")}\n")
        if (errors.isNotEmpty()) {
            append("• ${errors.size} ${plural(errors.size, "fila con errores no se importará", "filas con errores no se importarán")}:\n")
            errors.take(MAX_ERRORS_SHOWN).forEach { append("   fila ${it.line}: ${it.reason}\n") }
            if (errors.size > MAX_ERRORS_SHOWN) append("   y ${errors.size - MAX_ERRORS_SHOWN} más\n")
        }
        append(if (hasChanges) "\n¿Lo importo?" else "\nNo hay nada que importar. Revisa el archivo y vuelve a intentarlo.")
    }

    /** Lista de los productos que ya existen, con la cantidad que tenían y la que tendrán. */
    fun repeatedSummary(): String = buildString {
        if (toUpdate.isEmpty()) {
            append("Ningún producto del archivo está ya en el inventario: todos son nuevos.")
            return@buildString
        }
        append(plural(toUpdate.size, "Este producto ya existe y se reemplaza:", "Estos productos ya existen y se reemplazan:"))
        toUpdate.forEach { product ->
            val before = previous[product.id]
            append("\n• **${product.name}**: ")
            when {
                before == null -> append("${product.quantity} uds.")
                before == product -> append("${product.quantity} uds. (sin cambios)")
                before.quantity == product.quantity -> append("${product.quantity} uds. (cambian otros datos)")
                else -> append("${before.quantity} → ${product.quantity} uds.")
            }
        }
    }

    /** Todos los productos que se van a importar, para poder hablar de ellos antes de confirmar. */
    fun details(): String = buildString {
        append("Se van a importar ${products.size} ${plural(products.size, "producto", "productos")}:")
        toCreate.forEach { append("\n• **${it.name}**: ${it.quantity} uds. (nuevo)") }
        toUpdate.forEach { product ->
            val before = previous[product.id]
            append("\n• **${product.name}**: ${product.quantity} uds.")
            append(if (before != null && before.quantity != product.quantity) " (ahora ${before.quantity})" else " (ya existe)")
        }
    }

    /** Quita un producto de la importación: no se crea ni se toca. */
    fun exclude(name: String): ImportPlan {
        val product = find(name)
        return copy(toCreate = toCreate - product, toUpdate = toUpdate - product)
    }

    /** Cambia la cantidad con la que se importará un producto. */
    fun withQuantity(name: String, quantity: Int): ImportPlan {
        val product = find(name)
        val updated = product.copy(quantity = quantity.coerceAtLeast(0))
        return copy(
            toCreate = toCreate.map { if (it === product) updated else it },
            toUpdate = toUpdate.map { if (it === product) updated else it }
        )
    }

    /** "Importa todo sin 5 tornillos": resta unidades a lo que trae el archivo. */
    fun minus(name: String, units: Int): ImportPlan = withQuantity(name, find(name).quantity - units)

    /**
     * Busca un producto del plan por nombre exacto o, si no, por coincidencia parcial única.
     * Lanza [IllegalArgumentException] con un mensaje claro si no está o si es ambiguo.
     */
    fun find(name: String): Product {
        val query = name.trim().lowercase()
        products.firstOrNull { it.name.lowercase() == query }?.let { return it }
        val matches = products.filter { it.name.lowercase().contains(query) || query.contains(it.name.lowercase()) }
        return when (matches.size) {
            1 -> matches.single()
            0 -> throw IllegalArgumentException("\"${name.trim()}\" no está en el archivo que se va a importar.")
            else -> throw IllegalArgumentException("\"${name.trim()}\" es ambiguo: ${matches.joinToString { it.name }}.")
        }
    }

    private fun plural(n: Int, one: String, many: String) = if (n == 1) one else many

    private companion object { const val MAX_ERRORS_SHOWN = 5 }
}

/** Importación del inventario desde CSV: primero se prepara un [ImportPlan] y luego se aplica. */
class CsvImporter(
    private val repository: InventoryRepository,
    private val policy: DuplicatePolicy = ReplaceExisting
) {

    /** Lee el CSV y lo compara con el inventario actual. No guarda nada. */
    suspend fun plan(csv: String): ImportPlan {
        val parsed = InventoryCsv.parse(csv)
        val existing = repository.getAll().associateBy { it.name.lowercase() }
        val toCreate = mutableListOf<Product>()
        val toUpdate = mutableListOf<Product>()
        val previous = mutableMapOf<Long, Product>()
        parsed.rows.forEach { row ->
            val current = existing[row.name.lowercase()]
            if (current != null) {
                toUpdate += policy.merge(current, row)
                previous[current.id] = current
            } else {
                toCreate += Product(
                    name = row.name,
                    categories = row.categories.orEmpty(),
                    quantity = row.quantity ?: 0,
                    minStock = row.minStock ?: 0,
                    price = row.price ?: 0.0
                )
            }
        }
        return ImportPlan(toCreate, toUpdate, parsed.errors, previous)
    }

    /** Guarda todo en una sola transacción. Devuelve cuántos productos se han guardado. */
    suspend fun apply(plan: ImportPlan): Int {
        repository.saveAll(plan.products)
        return plan.products.size
    }

    companion object {
        private val IMPORT_VERB = Regex("\\b(importa\\w*|carga\\w*|sube|subir|subo)\\b")
        private val IMPORT_OBJECT = Regex("\\b(csv|archivo|fichero|inventario|excel)\\b")

        /** Detecta peticiones como "quiero importar un archivo" o "sube un csv". */
        fun isImportRequest(text: String): Boolean {
            val normalized = text.lowercase()
            return IMPORT_VERB.containsMatchIn(normalized) && IMPORT_OBJECT.containsMatchIn(normalized)
        }
    }
}
