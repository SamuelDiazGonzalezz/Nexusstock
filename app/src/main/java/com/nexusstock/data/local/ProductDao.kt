package com.nexusstock.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ProductDao {

    @Transaction
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE")
    abstract fun observeAll(): Flow<List<ProductWithCategories>>

    @Transaction
    @Query("SELECT * FROM products WHERE id = :id")
    abstract suspend fun getById(id: Long): ProductWithCategories?

    @Transaction
    @Query("SELECT * FROM products WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun getByName(name: String): ProductWithCategories?

    @Transaction
    @Query("SELECT * FROM products WHERE name LIKE '%' || :query || '%' COLLATE NOCASE")
    abstract suspend fun search(query: String): List<ProductWithCategories>

    @Transaction
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE")
    abstract suspend fun getAll(): List<ProductWithCategories>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(product: ProductEntity): Long

    @Update
    abstract suspend fun update(product: ProductEntity)

    @Delete
    abstract suspend fun delete(product: ProductEntity)

    /** Borra todos los productos. Sus enlaces a categorías se van en cascada; las categorías se conservan. */
    @Query("DELETE FROM products")
    abstract suspend fun deleteAll(): Int

    // --- Categorías ---

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE")
    abstract fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    abstract suspend fun getCategoryByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertCategory(category: CategoryEntity): Long

    @Query("DELETE FROM product_categories WHERE productId = :productId")
    abstract suspend fun clearCategories(productId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun linkCategories(refs: List<ProductCategoryCrossRef>)

    /**
     * Guarda el producto y sustituye sus categorías en una sola transacción.
     * Las categorías que no existen se crean. Devuelve el id del producto.
     */
    @Transaction
    open suspend fun saveWithCategories(product: ProductEntity, categories: List<String>): Long {
        val productId = if (product.id == 0L) insert(product) else product.id.also { update(product) }
        clearCategories(productId)
        val refs = categories.map { name ->
            val categoryId = getCategoryByName(name)?.id ?: insertCategory(CategoryEntity(name = name))
            ProductCategoryCrossRef(productId, categoryId)
        }
        linkCategories(refs)
        return productId
    }

    /** Vuelve a insertar un producto borrado con su mismo id y sus categorías (acción «Deshacer»). */
    @Transaction
    open suspend fun restoreWithCategories(product: ProductEntity, categories: List<String>) {
        insert(product)
        saveWithCategories(product, categories)
    }

    /** Guarda varios productos con sus categorías en una sola transacción (importar CSV). */
    @Transaction
    open suspend fun saveAllWithCategories(products: List<Pair<ProductEntity, List<String>>>) {
        products.forEach { (product, categories) -> saveWithCategories(product, categories) }
    }

    /** Crea una categoría si no existe todavía (sin asignarla a ningún producto). */
    @Transaction
    open suspend fun addCategory(name: String) {
        if (getCategoryByName(name) == null) insertCategory(CategoryEntity(name = name))
    }
}
