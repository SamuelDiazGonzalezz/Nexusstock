package com.nexusstock.bot

import com.nexusstock.data.csv.CsvExporter
import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.csv.ImportPlan
import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.InventoryRepository
import java.text.Normalizer

/**
 * Motor de respaldo de Nexus: interpreta comandos con reglas locales (funciona sin conexión).
 */
class RuleBasedNexus(
    private val repository: InventoryRepository,
    private val actions: AppActions? = null
) : NexusEngine {

    override suspend fun reply(input: String): String {
        val original = input.trim().trim('¿', '¡', '?', '!', '.', ' ')
        if (original.isEmpty()) return "Escríbeme algo y te ayudo con el inventario."
        val text = normalize(original)

        csvReply(original)?.let { return it }

        fun nameFrom(match: MatchResult, group: Int): String {
            // Recuperamos el nombre del texto original para conservar tildes y mayúsculas.
            val range = match.groups[group]?.range ?: return ""
            val source = if (text.length == original.length) original else text
            return source.substring(range).trim().trimEnd('?', '.', '!')
        }

        ADD.find(text)?.let { m ->
            val qty = m.groupValues[2].toInt()
            val product = repository.adjustStock(nameFrom(m, 3), qty)
                ?: return "No he podido añadir el producto."
            return "Hecho. He añadido $qty uds. a **${product.name}**. Stock actual: ${product.quantity}."
        }

        REMOVE.find(text)?.let { m ->
            val qty = m.groupValues[2].toInt()
            val name = nameFrom(m, 3)
            val product = repository.adjustStock(name, -qty)
                ?: return "No encuentro \"$name\" en el inventario."
            val warning = if (product.isLowStock) "\n⚠ Está por debajo del stock mínimo (${product.minStock})." else ""
            return "He retirado $qty uds. de **${product.name}**. Quedan ${product.quantity}.$warning"
        }

        DELETE.find(text)?.let { m ->
            val name = nameFrom(m, 2)
            val product = repository.findByName(name) ?: return "No encuentro \"$name\" en el inventario."
            repository.delete(product)
            return "He eliminado **${product.name}** del inventario."
        }

        if (LOW_STOCK.containsMatchIn(text)) {
            val low = repository.getAll().filter { it.isLowStock }
            return if (low.isEmpty()) "Todo en orden: ningún producto está bajo mínimos."
            else "Productos con stock bajo:\n" + low.toLines()
        }

        if (LIST.containsMatchIn(text)) {
            val all = repository.getAll()
            return if (all.isEmpty()) "El inventario está vacío. Prueba con \"añade 10 tornillos\"."
            else "Tienes ${all.size} productos:\n" + all.toLines()
        }

        QUERY.find(text)?.let { m ->
            val name = nameFrom(m, 1)
            val product = repository.findByName(name) ?: return "No tengo \"$name\" registrado."
            val minimum = if (product.minStock > 0) "mínimo ${product.minStock}" else "sin aviso de stock bajo"
            return "Hay ${product.quantity} uds. de **${product.name}** ($minimum)."
        }

        SEARCH.find(text)?.let { m ->
            val results = repository.search(nameFrom(m, 2))
            return if (results.isEmpty()) "Sin resultados." else "Encontrado:\n" + results.toLines()
        }

        if (GREETING.containsMatchIn(text)) return "¡Hola! Soy Nexus. ¿Qué gestionamos hoy?"

        return HELP
    }

    /** Frases fijas para importar, exportar y ver repetidos. Funcionan sin la IA y sin conexión. */
    private suspend fun csvReply(text: String): String? {
        val actions = actions ?: return null
        actions.pendingImport()?.let { plan ->
            pendingImportReply(text, plan, actions)?.let {
                actions.keepPendingImport()
                return it
            }
        }
        if (CsvExporter.isExportRequest(text)) {
            val csv = actions.exportCsv() ?: return "No hay productos que exportar todavía."
            return "Aquí tienes el inventario (**${csv.productCount}** ${if (csv.productCount == 1) "producto" else "productos"}) " +
                "en **${csv.fileName}**. Elige si lo guardas como archivo o lo compartes."
        }
        if (CsvImporter.isImportRequest(text)) {
            actions.requestCsvImport()
            return IMPORT_PROMPT
        }
        return null
    }

    /**
     * Con una importación pendiente: "cuáles se repiten", "cancela", "sin zumo", "sin 5 tornillos",
     * "importa todo sin 5 tornillos"… Devuelve null si el mensaje no va sobre la importación.
     */
    private suspend fun pendingImportReply(text: String, plan: ImportPlan, actions: AppActions): String? {
        val lower = text.lowercase()
        val command = normalize(text)
        if (REPEATED.containsMatchIn(command)) return plan.repeatedSummary()
        if (CANCEL_IMPORT.containsMatchIn(command)) {
            actions.cancelPendingImport()
            return "Importación cancelada. No he cambiado nada."
        }
        val confirm = CONFIRM_IMPORT.containsMatchIn(command) && !NEW_FILE.containsMatchIn(command)
        var edited = plan
        val changes = mutableListOf<String>()
        WITHOUT.find(lower)?.let { match ->
            match.groupValues[1].split(LIST_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
                val units = UNITS.find(part)
                edited = try {
                    if (units != null) {
                        val name = units.groupValues[2]
                        edited.minus(name, units.groupValues[1].toInt()).also {
                            changes += "**${it.find(name).name}** se queda en ${it.find(name).quantity} uds."
                        }
                    } else {
                        val removed = edited.find(part).name
                        edited.exclude(part).also { changes += "quito **$removed**" }
                    }
                } catch (e: IllegalArgumentException) {
                    // Si no pedía importar, el "sin …" no iba sobre la importación ("productos sin stock").
                    return if (confirm) e.message.orEmpty() else null
                }
            }
        }
        if (changes.isEmpty() && !confirm) return null
        actions.updatePendingImport(edited)
        val changed = if (changes.isEmpty()) "" else "Hecho: ${changes.joinToString("; ")}.\n"
        if (!confirm) return changed + "Ahora se importarían ${edited.products.size} productos. ¿Lo importo?"
        if (!edited.hasChanges) return changed + "No queda nada que importar."
        val saved = actions.confirmPendingImport() ?: return "No hay ninguna importación pendiente."
        return changed + "Listo, he importado **$saved** ${if (saved == 1) "producto" else "productos"}."
    }

    private fun List<Product>.toLines() =
        joinToString("\n") { "• ${it.name}: ${it.quantity} uds." }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    companion object {
        const val IMPORT_PROMPT = "Pulsa **Elegir archivo CSV** cuando quieras. Te enseñaré un resumen antes de guardar nada."
        /** "¿cuáles se repiten?", "¿qué productos ya existen?"… mientras hay una importación pendiente. */
        private val REPEATED = Regex("repit|repetid|ya existen|duplicad")
        private val CANCEL_IMPORT = Regex("^(cancela|cancelar|no (lo )?importes|descarta)")
        private val CONFIRM_IMPORT = Regex("^(importa(lo|los)?( todo)?|confirma\\w*|si|vale|adelante|dale)\\b")
        private val NEW_FILE = Regex("\\b(archivo|fichero|csv|excel)\\b")
        private val WITHOUT = Regex("\\b(?:sin|excepto|menos)\\s+(.+)$")
        private val LIST_SEPARATOR = Regex(",|\\s+ni\\s+|\\s+y\\s+")
        private val UNITS = Regex("^(\\d+)\\s+(?:uds?\\.?\\s+|unidades\\s+)?(?:de\\s+)?(.+)$")
        private val ADD = Regex("^(anade|agrega|suma|mete|entrada de)\\s+(\\d+)\\s+(?:unidades?\\s+|uds?\\.?\\s+)?(?:de\\s+)?(.+)$")
        private val REMOVE = Regex("^(quita|retira|resta|saca|vende|salida de)\\s+(\\d+)\\s+(?:unidades?\\s+|uds?\\.?\\s+)?(?:de\\s+)?(.+)$")
        private val DELETE = Regex("^(elimina|borra)\\s+(?:el\\s+producto\\s+)?(.+)$")
        private val QUERY = Regex("^(?:stock de|cuant[oa]s?(?:\\s+(?:hay|quedan))?(?:\\s+unidades)?(?:\\s+de)?|hay)\\s+(.+?)(?:\\s+(?:hay|quedan))?\\??$")
        private val SEARCH = Regex("^(busca|buscar)\\s+(.+)$")
        private val LOW_STOCK = Regex("stock bajo|bajo stock|bajo minimos|reponer|que falta")
        private val LIST = Regex("^(lista|listar|inventario|muestra.*inventario|ver todo)")
        private val GREETING = Regex("^(hola|buenas|hey|buenos dias)")

        val HELP = """
            Puedo ayudarte con esto:
            • "añade 10 tornillos"
            • "quita 3 tornillos"
            • "cuántos tornillos hay"
            • "lista" o "stock bajo"
            • "busca torn"
            • "elimina tornillos"
            • 📎 para importar productos desde un CSV
            • "exporta el inventario" para guardarlo o compartirlo en CSV
        """.trimIndent()
    }
}
