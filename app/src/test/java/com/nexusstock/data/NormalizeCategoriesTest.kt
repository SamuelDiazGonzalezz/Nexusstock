package com.nexusstock.data

import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.normalizeCategories
import org.junit.Assert.assertEquals
import org.junit.Test

class NormalizeCategoriesTest {

    @Test
    fun `quita espacios, vacias y repetidas sin distinguir mayusculas`() {
        assertEquals(
            listOf("Bebidas", "Ferretería ligera"),
            normalizeCategories(listOf(" Bebidas ", "", "  ", "bebidas", "Ferretería   ligera"))
        )
    }

    @Test
    fun `producto sin categorias muestra Sin categoria`() {
        assertEquals("Sin categoría", Product(name = "Cinta").categoriesLabel)
        assertEquals("Bebidas, Frío", Product(name = "Agua", categories = listOf("Bebidas", "Frío")).categoriesLabel)
    }
}
