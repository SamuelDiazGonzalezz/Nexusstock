package com.nexusstock.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Migraciones de la base de datos. Cada una conserva los datos existentes. */
object Migrations {

    /**
     * v1 -> v2: un producto pasa de tener una categoría (columna `category`) a tener varias.
     *
     * 1. Se crea la tabla `categories` con las categorías que ya usaban los productos.
     * 2. Se guarda la relación producto-categoría en una tabla temporal.
     * 3. Se reconstruye `products` sin la columna `category` (SQLite antiguo no permite DROP COLUMN),
     *    conservando ids, nombres, cantidades, mínimos, precios y fechas.
     * 4. Se crea la tabla intermedia `product_categories` a partir de la temporal.
     *
     * La tabla intermedia se crea al final para que borrar la tabla antigua de productos
     * no pueda disparar el borrado en cascada de las relaciones.
     */
    val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
        // 1. Categorías
        "CREATE TABLE IF NOT EXISTS `categories` (" +
            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL COLLATE NOCASE)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`)",
        "INSERT OR IGNORE INTO `categories` (`name`) " +
            "SELECT TRIM(`category`) FROM `products` WHERE TRIM(`category`) <> '' ORDER BY `id`",

        // 2. Relación temporal
        "CREATE TABLE `product_categories_tmp` (`productId` INTEGER NOT NULL, `categoryId` INTEGER NOT NULL)",
        "INSERT INTO `product_categories_tmp` (`productId`, `categoryId`) " +
            "SELECT p.`id`, c.`id` FROM `products` p " +
            "JOIN `categories` c ON c.`name` = TRIM(p.`category`)",

        // 3. Productos sin la columna category
        "CREATE TABLE IF NOT EXISTS `products_new` (" +
            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, " +
            "`quantity` INTEGER NOT NULL, " +
            "`minStock` INTEGER NOT NULL, " +
            "`price` REAL NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL)",
        "INSERT INTO `products_new` (`id`, `name`, `quantity`, `minStock`, `price`, `updatedAt`) " +
            "SELECT `id`, `name`, `quantity`, `minStock`, `price`, `updatedAt` FROM `products`",
        "DROP TABLE `products`",
        "ALTER TABLE `products_new` RENAME TO `products`",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_products_name` ON `products` (`name`)",

        // 4. Tabla intermedia definitiva
        "CREATE TABLE IF NOT EXISTS `product_categories` (" +
            "`productId` INTEGER NOT NULL, " +
            "`categoryId` INTEGER NOT NULL, " +
            "PRIMARY KEY(`productId`, `categoryId`), " +
            "FOREIGN KEY(`productId`) REFERENCES `products`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
            "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        "CREATE INDEX IF NOT EXISTS `index_product_categories_categoryId` ON `product_categories` (`categoryId`)",
        "INSERT INTO `product_categories` (`productId`, `categoryId`) " +
            "SELECT `productId`, `categoryId` FROM `product_categories_tmp`",
        "DROP TABLE `product_categories_tmp`"
    )

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MIGRATION_1_2_STATEMENTS.forEach(db::execSQL)
        }
    }
}
