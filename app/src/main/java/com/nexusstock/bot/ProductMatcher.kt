package com.nexusstock.bot

import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.InventoryRepository
import java.text.Normalizer

/** Resultado de buscar un producto por el nombre que ha escrito el usuario. */
sealed interface NameMatch {
    /** El nombre coincide entero con un producto: se puede actuar sobre él. */
    data class Exact(val product: Product) : NameMatch

    /** Solo hay productos parecidos: hay que preguntar antes de tocar nada. */
    data class Ambiguous(val query: String, val candidates: List<Product>) : NameMatch

    /** Ningún producto se parece al nombre escrito. */
    data object NotFound : NameMatch
}

/**
 * Busca productos por nombre para las órdenes que modifican el inventario.
 *
 * Nunca se queda con el primer producto "parecido": solo da un producto por bueno si el nombre
 * coincide entero (sin distinguir mayúsculas, tildes ni espacios repetidos). Si solo hay
 * coincidencias parciales las devuelve para que Nexus pregunte a cuál se refiere
 * (prevención de errores, regla 5 de Shneiderman).
 */
class ProductMatcher(private val repository: InventoryRepository) {

    suspend fun match(name: String): NameMatch {
        val query = name.trim()
        val key = normalizeName(query)
        val all = repository.getAll()
        all.firstOrNull { normalizeName(it.name) == key }?.let { return NameMatch.Exact(it) }
        val candidates = all.filter { normalizeName(it.name).contains(key) }
        return if (candidates.isEmpty()) NameMatch.NotFound else NameMatch.Ambiguous(query, candidates)
    }

    companion object {
        fun normalizeName(value: String): String =
            Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
                .replace(Regex("\\s+"), " ")
    }
}

/** Pregunta al usuario a qué producto se refiere cuando el nombre no coincide entero. */
fun NameMatch.Ambiguous.question(): String =
    if (candidates.size == 1) {
        "No tengo ningún producto llamado \"$query\". ¿Te refieres a **${candidates.single().name}**? " +
            "Escribe su nombre completo para confirmarlo."
    } else {
        "Hay varios productos que coinciden con \"$query\":\n" +
            candidates.joinToString("\n") { "• ${it.name}" } +
            "\n¿Cuál quieres? Escribe su nombre completo."
    }
