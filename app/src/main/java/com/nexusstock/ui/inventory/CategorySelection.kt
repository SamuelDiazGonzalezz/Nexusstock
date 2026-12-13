package com.nexusstock.ui.inventory

/**
 * Lógica del selector de categorías, separada de Compose para poder probarla con tests unitarios.
 * Las comparaciones no distinguen mayúsculas, igual que la base de datos.
 */
object CategorySelection {

    /** Categorías que contienen [query], ordenadas alfabéticamente y sin repetidas. */
    fun filter(all: List<String>, query: String): List<String> {
        val text = query.trim()
        return all
            .distinctBy { it.lowercase() }
            .filter { text.isEmpty() || it.contains(text, ignoreCase = true) }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    /** Texto que se puede añadir como categoría nueva, o null si está vacío o ya existe. */
    fun newCandidate(all: List<String>, query: String): String? {
        val text = query.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty() || all.any { it.equals(text, ignoreCase = true) }) return null
        return text
    }

    /** Marca o desmarca [category] en la selección. */
    fun toggle(selected: List<String>, category: String): List<String> =
        if (isSelected(selected, category)) selected.filterNot { it.equals(category, ignoreCase = true) }
        else selected + category

    fun isSelected(selected: List<String>, category: String): Boolean =
        selected.any { it.equals(category, ignoreCase = true) }
}
