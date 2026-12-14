package com.nexusstock.data

import com.nexusstock.data.csv.CsvFormatException
import com.nexusstock.data.csv.CsvProductRow
import com.nexusstock.data.csv.InventoryCsv
import com.nexusstock.data.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryCsvTest {

    @Test
    fun `lee el formato propio con punto y coma y varias categorias`() {
        val csv = """
            nombre;categorias;cantidad;stock_minimo;precio
            Agua 1L;Bebidas|Frío;24;6;0,65
            Tornillos M4;Ferretería;150;20;0,10
        """.trimIndent()

        val result = InventoryCsv.parse(csv)

        assertTrue(result.errors.isEmpty())
        assertEquals(
            listOf(
                CsvProductRow(2, "Agua 1L", listOf("Bebidas", "Frío"), 24, 6, 0.65),
                CsvProductRow(3, "Tornillos M4", listOf("Ferretería"), 150, 20, 0.10)
            ),
            result.rows
        )
    }

    @Test
    fun `acepta comas, cabeceras con tildes y columnas en otro orden`() {
        val csv = "Precio,Nombre,Stock mínimo\n1.50,Cinta,3\n"

        val row = InventoryCsv.parse(csv).rows.single()

        assertEquals(CsvProductRow(2, "Cinta", categories = null, quantity = null, minStock = 3, price = 1.5), row)
    }

    @Test
    fun `respeta comillas con separadores y comillas dobles dentro`() {
        val csv = "nombre;cantidad\n\"Caja; grande \"\"XL\"\"\";4\n"

        assertEquals("Caja; grande \"XL\"", InventoryCsv.parse(csv).rows.single().name)
    }

    @Test
    fun `quita el BOM de Excel y los saltos de linea de Windows`() {
        val csv = "﻿nombre;cantidad\r\nClavos;10\r\n"

        assertEquals(CsvProductRow(2, "Clavos", quantity = 10), InventoryCsv.parse(csv).rows.single())
    }

    @Test
    fun `acepta punto de miles en cantidades y precios`() {
        val row = InventoryCsv.parse("nombre;cantidad;precio\nArena;1.250;1.234,50").rows.single()

        assertEquals(1250, row.quantity)
        assertEquals(1234.5, row.price!!, 0.0001)
    }

    @Test
    fun `las filas con errores se explican con su numero de linea`() {
        val csv = """
            nombre;cantidad;precio
            Martillo;dos;5
            ;3;1
            Sierra;-1;2
            Llave;2;abc
            Martillo;1;1
            Martillo;4;1
        """.trimIndent()

        val result = InventoryCsv.parse(csv)

        assertEquals(listOf("Martillo"), result.rows.map { it.name })
        assertEquals(listOf(2, 3, 4, 5, 7), result.errors.map { it.line })
        assertTrue(result.errors.first().reason.contains("cantidad \"dos\""))
        assertTrue(result.errors.last().reason.contains("ya aparece"))
    }

    @Test
    fun `ignora lineas vacias`() {
        assertEquals(1, InventoryCsv.parse("nombre\n\nTuerca\n\n").rows.size)
    }

    @Test(expected = CsvFormatException::class)
    fun `sin columna nombre el archivo no es valido`() {
        InventoryCsv.parse("producto_x;cantidad\nA;1")
    }

    @Test(expected = CsvFormatException::class)
    fun `un archivo vacio no es valido`() {
        InventoryCsv.parse("﻿\n  \n")
    }

    @Test
    fun `exporta con cabecera, coma decimal y comillas cuando hace falta`() {
        val csv = InventoryCsv.write(
            listOf(
                Product(name = "Agua", categories = listOf("Bebidas", "Frío"), quantity = 24, minStock = 6, price = 0.65),
                Product(name = "Caja; grande", quantity = 2)
            )
        )

        assertEquals(
            "﻿nombre;categorias;cantidad;stock_minimo;precio\n" +
                "Agua;Bebidas|Frío;24;6;0,65\n" +
                "\"Caja; grande\";;2;0;0,00\n",
            csv
        )
    }

    @Test
    fun `lo exportado se vuelve a importar igual`() {
        val products = listOf(
            Product(name = "Agua", categories = listOf("Bebidas", "Frío"), quantity = 24, minStock = 6, price = 0.65),
            Product(name = "Cable \"rojo\"; 2m", categories = emptyList(), quantity = 0, minStock = 0, price = 1234.5)
        )

        val rows = InventoryCsv.parse(InventoryCsv.write(products)).rows

        assertEquals(products.map { it.name }, rows.map { it.name })
        assertEquals(products.map { it.categories }, rows.map { it.categories ?: emptyList() })
        assertEquals(products.map { it.quantity }, rows.map { it.quantity })
        assertEquals(products.map { it.price }, rows.map { it.price })
    }
}
