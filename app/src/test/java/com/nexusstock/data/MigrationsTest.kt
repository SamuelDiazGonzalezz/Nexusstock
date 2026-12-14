package com.nexusstock.data

import com.nexusstock.data.local.Migrations
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

/**
 * Comprueba la migración 1 -> 2 ejecutando sus sentencias sobre una base de datos SQLite
 * con el esquema y los datos de la versión 1.
 */
class MigrationsTest {

    private lateinit var db: Connection

    @Before
    fun createVersion1() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        db.exec("PRAGMA foreign_keys = ON")
        db.exec(
            "CREATE TABLE IF NOT EXISTS `products` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `category` TEXT NOT NULL, `quantity` INTEGER NOT NULL, " +
                "`minStock` INTEGER NOT NULL, `price` REAL NOT NULL, `updatedAt` INTEGER NOT NULL)"
        )
        db.exec("CREATE UNIQUE INDEX IF NOT EXISTS `index_products_name` ON `products` (`name`)")
        db.exec(
            "INSERT INTO products VALUES " +
                "(1, 'Tornillos', 'Ferretería', 10, 5, 0.1, 100), " +
                "(2, 'Agua', 'Bebidas', 3, 5, 0.5, 200), " +
                "(3, 'Cola', ' bebidas ', 7, 2, 1.25, 300), " +
                "(9, 'Cinta', '', 1, 0, 2.0, 400)"
        )
        Migrations.MIGRATION_1_2_STATEMENTS.forEach { db.exec(it) }
    }

    @After
    fun close() = db.close()

    @Test
    fun `conserva todos los productos con sus datos`() {
        val rows = db.rows("SELECT id, name, quantity, minStock, price, updatedAt FROM products ORDER BY id")
        assertEquals(
            listOf(
                listOf(1L, "Tornillos", 10L, 5L, 0.1, 100L),
                listOf(2L, "Agua", 3L, 5L, 0.5, 200L),
                listOf(3L, "Cola", 7L, 2L, 1.25, 300L),
                listOf(9L, "Cinta", 1L, 0L, 2.0, 400L)
            ),
            rows
        )
    }

    @Test
    fun `convierte la categoria antigua en categorias sin duplicados`() {
        assertEquals(
            listOf(listOf("Bebidas"), listOf("Ferretería")),
            db.rows("SELECT name FROM categories ORDER BY name")
        )
        assertEquals(
            listOf(
                listOf("Tornillos", "Ferretería"),
                listOf("Agua", "Bebidas"),
                listOf("Cola", "Bebidas")
            ),
            db.rows(
                "SELECT p.name, c.name FROM product_categories pc " +
                    "JOIN products p ON p.id = pc.productId JOIN categories c ON c.id = pc.categoryId ORDER BY p.id"
            )
        )
    }

    @Test
    fun `elimina la columna category y la tabla temporal`() {
        val columns = db.rows("PRAGMA table_info(products)").map { it[1] }
        assertFalse("category" in columns)
        assertEquals(
            listOf(listOf("categories"), listOf("product_categories"), listOf("products")),
            db.rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
        )
    }

    @Test
    fun `los nombres de categoria son unicos sin distinguir mayusculas`() {
        db.exec("INSERT OR IGNORE INTO categories (name) VALUES ('BEBIDAS')")
        assertEquals(listOf(listOf(2L)), db.rows("SELECT COUNT(*) FROM categories"))
    }

    @Test
    fun `borrar un producto borra sus relaciones pero no la categoria`() {
        db.exec("DELETE FROM products WHERE id = 2")
        assertEquals(listOf(listOf(2L)), db.rows("SELECT COUNT(*) FROM product_categories"))
        assertEquals(listOf(listOf(2L)), db.rows("SELECT COUNT(*) FROM categories"))
    }

    @Test
    fun `vaciar el inventario borra productos y relaciones pero conserva las categorias`() {
        db.exec("DELETE FROM products") // misma consulta que ProductDao.deleteAll()
        assertEquals(listOf(listOf(0L)), db.rows("SELECT COUNT(*) FROM products"))
        assertEquals(listOf(listOf(0L)), db.rows("SELECT COUNT(*) FROM product_categories"))
        assertEquals(listOf(listOf(2L)), db.rows("SELECT COUNT(*) FROM categories"))
    }

    @Test
    fun `los ids nuevos siguen despues de los antiguos`() {
        db.exec("INSERT INTO products (name, quantity, minStock, price, updatedAt) VALUES ('Nuevo', 1, 0, 0, 0)")
        assertEquals(listOf(listOf(10L)), db.rows("SELECT id FROM products WHERE name = 'Nuevo'"))
    }

    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun Connection.rows(sql: String): List<List<Any?>> = createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val columns = rs.metaData.columnCount
            buildList {
                while (rs.next()) add((1..columns).map { rs.getObject(it).normalized() })
            }
        }
    }

    /** SQLite JDBC devuelve Integer o Long según el tamaño; se unifica a Long. */
    private fun Any?.normalized(): Any? = when (this) {
        is Int -> toLong()
        is Float -> toDouble()
        else -> this
    }
}
