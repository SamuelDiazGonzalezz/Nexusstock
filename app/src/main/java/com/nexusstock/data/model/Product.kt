package com.nexusstock.data.model

/** Modelo de dominio de un producto del inventario. Un producto puede tener varias categorías. */
data class Product(
    val id: Long = 0,
    val name: String,
    val categories: List<String> = emptyList(),
    val quantity: Int = 0,
    /** Stock mínimo antes de avisar. 0 = este producto nunca avisa de stock bajo. */
    val minStock: Int = 0,
    val price: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isLowStock: Boolean get() = minStock > 0 && quantity <= minStock

    /** Texto para mostrar las categorías en la interfaz y en el chat. */
    val categoriesLabel: String get() = categories.joinToString(", ").ifEmpty { "Sin categoría" }
}
