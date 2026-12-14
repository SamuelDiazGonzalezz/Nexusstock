package com.nexusstock.data.repository

import com.nexusstock.data.model.Product
import kotlinx.coroutines.flow.Flow

/** Contrato del repositorio: la UI y el bot solo dependen de esta interfaz. */
interface InventoryRepository {
    fun observeProducts(): Flow<List<Product>>

    /** Todas las categorías existentes, ordenadas alfabéticamente. */
    fun observeCategories(): Flow<List<String>>

    suspend fun getAll(): List<Product>
    suspend fun findByName(name: String): Product?
    suspend fun search(query: String): List<Product>
    /** Guarda el producto con sus categorías; las categorías nuevas se crean. */
    suspend fun save(product: Product)
    /** Guarda varios productos en una sola transacción: si uno falla, no se guarda ninguno. */
    suspend fun saveAll(products: List<Product>)
    suspend fun delete(product: Product)
    /** Vacía el inventario. Devuelve cuántos productos se han borrado. Las categorías se conservan. */
    suspend fun deleteAll(): Int

    /** Vuelve a insertar un producto borrado conservando su id (para "Deshacer"). */
    suspend fun restore(product: Product)

    /** Suma (o resta, si [delta] es negativo) unidades. Crea el producto si no existe y delta > 0. */
    suspend fun adjustStock(name: String, delta: Int): Product?
}
