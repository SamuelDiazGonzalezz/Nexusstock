package com.nexusstock.data.csv

import com.nexusstock.data.repository.InventoryRepository
import java.time.LocalDate

/** CSV listo para compartir. */
data class CsvExport(val fileName: String, val content: String, val productCount: Int)

/** Exporta el inventario completo. No necesita conexión ni la clave de Groq. */
class CsvExporter(private val repository: InventoryRepository) {

    /** Devuelve null si el inventario está vacío y no hay nada que exportar. */
    suspend fun export(today: LocalDate = LocalDate.now()): CsvExport? {
        val products = repository.getAll()
        if (products.isEmpty()) return null
        return CsvExport(fileName(today), InventoryCsv.write(products), products.size)
    }

    companion object {
        /** nexusstock-AAAA-MM-DD.csv */
        fun fileName(date: LocalDate) = "nexusstock-$date.csv"

        private val EXPORT_REQUEST = Regex("\\b(exporta\\w*|descarga\\w*|comparte|compartir|csv)\\b")

        /** Detecta peticiones como "exporta el inventario" o "pásame el csv". */
        fun isExportRequest(text: String): Boolean {
            val normalized = text.lowercase()
            if (normalized.contains("import")) return false // "¿cómo importo un csv?" no es exportar
            return EXPORT_REQUEST.containsMatchIn(normalized) &&
                (normalized.contains("inventario") || normalized.contains("csv") || normalized.trim().startsWith("exporta"))
        }
    }
}
