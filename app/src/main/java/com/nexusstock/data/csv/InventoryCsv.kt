package com.nexusstock.data.csv

import com.nexusstock.data.model.Product
import java.util.Locale

/** Una fila válida del CSV. Los campos a null son columnas que no venían en el archivo. */
data class CsvProductRow(
    val line: Int,
    val name: String,
    val categories: List<String>? = null,
    val quantity: Int? = null,
    val minStock: Int? = null,
    val price: Double? = null
)

/** Fila que no se pudo leer, con el motivo explicado para el usuario. */
data class CsvRowError(val line: Int, val reason: String)

data class CsvParseResult(
    val rows: List<CsvProductRow>,
    val errors: List<CsvRowError>
)

/** Se lanza cuando el archivo entero no se puede usar (vacío, sin columna nombre…). */
class CsvFormatException(message: String) : Exception(message)

/**
 * Lectura y escritura del inventario en CSV. No depende de Android, así se prueba con tests unitarios.
 *
 * Formato: `nombre;categorias;cantidad;stock_minimo;precio`. Al leer se acepta `;` o `,` como
 * separador, los nombres de columna sin tildes ni mayúsculas, y solo `nombre` es obligatoria.
 * Varias categorías en una celda van separadas por `|`.
 */
object InventoryCsv {

    const val SEPARATOR = ';'
    const val CATEGORY_SEPARATOR = '|'
    private const val BOM = '﻿'

    val HEADER = listOf("nombre", "categorias", "cantidad", "stock_minimo", "precio")

    private enum class Column { NAME, CATEGORIES, QUANTITY, MIN_STOCK, PRICE }

    private val columnAliases = mapOf(
        Column.NAME to setOf("nombre", "producto", "name"),
        Column.CATEGORIES to setOf("categorias", "categoria", "category", "categories"),
        Column.QUANTITY to setOf("cantidad", "stock", "unidades", "quantity"),
        Column.MIN_STOCK to setOf("stock_minimo", "stockminimo", "minimo", "min", "minstock"),
        Column.PRICE to setOf("precio", "price")
    )

    // ---------- Exportar ----------

    /** Genera el CSV del inventario. Empieza con BOM para que Excel lea bien las tildes. */
    fun write(products: List<Product>): String = buildString {
        append(BOM)
        appendLine(HEADER.joinToString(SEPARATOR.toString()))
        products.forEach { product ->
            val cells = listOf(
                product.name,
                product.categories.joinToString(CATEGORY_SEPARATOR.toString()),
                product.quantity.toString(),
                product.minStock.toString(),
                formatPrice(product.price)
            )
            appendLine(cells.joinToString(SEPARATOR.toString()) { escape(it) })
        }
    }

    /** Precio con coma decimal, como lo escribe Excel en español (el separador es `;`). */
    private fun formatPrice(price: Double): String =
        String.format(Locale.ROOT, "%.2f", price).replace('.', ',')

    private fun escape(cell: String): String =
        if (cell.any { it == SEPARATOR || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + cell.replace("\"", "\"\"") + "\""
        } else cell

    // ---------- Importar ----------

    fun parse(text: String): CsvParseResult {
        val records = splitRecords(text.removePrefix(BOM.toString()))
            .filter { (_, cells) -> cells.any { it.isNotBlank() } }
        if (records.isEmpty()) throw CsvFormatException("El archivo está vacío.")

        val (_, header) = records.first()
        val columns = mapColumns(header)
        if (Column.NAME !in columns) {
            throw CsvFormatException("Falta la columna \"nombre\" en la primera fila.")
        }

        val rows = mutableListOf<CsvProductRow>()
        val errors = mutableListOf<CsvRowError>()
        val seen = mutableSetOf<String>()

        records.drop(1).forEach { (line, cells) ->
            fun cell(column: Column): String? =
                columns[column]?.let { index -> cells.getOrNull(index)?.trim() }

            val name = cell(Column.NAME).orEmpty().replace(Regex("\\s+"), " ")
            if (name.isEmpty()) {
                errors += CsvRowError(line, "no tiene nombre")
                return@forEach
            }
            val problems = mutableListOf<String>()
            val quantity = readInt(cell(Column.QUANTITY), "cantidad", problems)
            val minStock = readInt(cell(Column.MIN_STOCK), "stock mínimo", problems)
            val price = readPrice(cell(Column.PRICE), problems)
            if (problems.isNotEmpty()) {
                errors += CsvRowError(line, problems.joinToString(", "))
                return@forEach
            }
            // solo cuentan las filas válidas: si la primera tenía errores, la segunda vale
            if (!seen.add(name.lowercase())) {
                errors += CsvRowError(line, "\"$name\" ya aparece en una fila anterior")
                return@forEach
            }

            rows += CsvProductRow(
                line = line,
                name = name,
                categories = cell(Column.CATEGORIES)?.split(CATEGORY_SEPARATOR)?.map { it.trim() }?.filter { it.isNotEmpty() },
                quantity = quantity,
                minStock = minStock,
                price = price
            )
        }
        return CsvParseResult(rows, errors)
    }

    private fun mapColumns(header: List<String>): Map<Column, Int> {
        val result = mutableMapOf<Column, Int>()
        header.forEachIndexed { index, raw ->
            val key = normalizeHeader(raw)
            columnAliases.entries.firstOrNull { key in it.value }?.let { (column, _) ->
                result.putIfAbsent(column, index)
            }
        }
        return result
    }

    /** "Stock mínimo" -> "stock_minimo", "Categorías" -> "categorias". */
    private fun normalizeHeader(raw: String): String =
        java.text.Normalizer.normalize(raw.trim().lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .replace(Regex("[\\s-]+"), "_")

    private fun readInt(value: String?, label: String, problems: MutableList<String>): Int? {
        if (value.isNullOrEmpty()) return null
        // "1.250" con punto de miles se acepta; "2.5" no es un entero
        val digits = if (value.matches(Regex("\\d{1,3}(\\.\\d{3})+"))) value.replace(".", "") else value
        val number = digits.toIntOrNull()
        return when {
            number == null -> { problems += "$label \"$value\" no es un número entero"; null }
            number < 0 -> { problems += "$label no puede ser negativa"; null }
            else -> number
        }
    }

    /** Acepta "1,50", "1.50" y "1.234,50". */
    private fun readPrice(value: String?, problems: MutableList<String>): Double? {
        if (value.isNullOrEmpty()) return null
        val clean = value.replace("€", "").replace(" ", "")
        val normalized = if (clean.contains(',')) clean.replace(".", "").replace(',', '.') else clean
        val number = normalized.toDoubleOrNull()
        return when {
            number == null -> { problems += "precio \"$value\" no es un número"; null }
            number < 0 -> { problems += "el precio no puede ser negativo"; null }
            else -> number
        }
    }

    /**
     * Divide el texto en registros respetando comillas (una celda entre comillas puede llevar el
     * separador o saltos de línea). El separador se deduce de la primera línea: `;` o `,`.
     * Devuelve pares (número de línea donde empieza el registro, celdas).
     */
    private fun splitRecords(text: String): List<Pair<Int, List<String>>> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val separator = if (firstLine.count { it == ';' } >= firstLine.count { it == ',' }) ';' else ','

        val records = mutableListOf<Pair<Int, List<String>>>()
        var cells = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var line = 1
        var recordStart = 1
        var i = 0

        fun endRecord() {
            cells.add(cell.toString())
            cell.clear()
            records += recordStart to cells
            cells = mutableListOf()
        }

        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (inQuotes || cell.isBlank()) -> { if (!inQuotes) cell.clear(); inQuotes = !inQuotes }
                inQuotes -> { if (c == '\n') line++; cell.append(c) }
                c == separator -> { cells.add(cell.toString()); cell.clear() }
                c == '\r' -> Unit
                c == '\n' -> { endRecord(); line++; recordStart = line }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || cells.isNotEmpty()) endRecord()
        return records
    }
}
