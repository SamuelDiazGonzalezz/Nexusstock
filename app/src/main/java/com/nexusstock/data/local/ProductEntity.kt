package com.nexusstock.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.nexusstock.data.model.Product

@Entity(tableName = "products", indices = [Index(value = ["name"], unique = true)])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val quantity: Int,
    val minStock: Int,
    val price: Double,
    val updatedAt: Long
)

/** Producto junto con sus categorías (relación N:M a través de [ProductCategoryCrossRef]). */
data class ProductWithCategories(
    @Embedded val product: ProductEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = ProductCategoryCrossRef::class,
            parentColumn = "productId",
            entityColumn = "categoryId"
        )
    )
    val categories: List<CategoryEntity>
)

fun ProductWithCategories.toDomain() = Product(
    id = product.id,
    name = product.name,
    categories = categories.map { it.name }.sortedWith(String.CASE_INSENSITIVE_ORDER),
    quantity = product.quantity,
    minStock = product.minStock,
    price = product.price,
    updatedAt = product.updatedAt
)

fun Product.toEntity() = ProductEntity(id, name, quantity, minStock, price, updatedAt)
