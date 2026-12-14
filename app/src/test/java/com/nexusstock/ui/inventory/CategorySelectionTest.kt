package com.nexusstock.ui.inventory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySelectionTest {
    private val all = listOf("Limpieza", "bebidas", "Bebidas", "Frío")

    @Test
    fun `sin texto muestra todas ordenadas y sin repetidas`() {
        assertEquals(listOf("bebidas", "Frío", "Limpieza"), CategorySelection.filter(all, ""))
    }

    @Test
    fun `filtra por texto sin distinguir mayusculas`() {
        assertEquals(listOf("Limpieza"), CategorySelection.filter(all, "  LIMP "))
        assertEquals(emptyList<String>(), CategorySelection.filter(all, "ferre"))
    }

    @Test
    fun `ofrece añadir solo si la categoria no existe`() {
        assertEquals("Ferretería ligera", CategorySelection.newCandidate(all, "  Ferretería   ligera "))
        assertNull(CategorySelection.newCandidate(all, "BEBIDAS"))
        assertNull(CategorySelection.newCandidate(all, "   "))
    }

    @Test
    fun `marcar y desmarcar categorias`() {
        val selected = CategorySelection.toggle(emptyList(), "Bebidas")
        assertEquals(listOf("Bebidas"), selected)
        assertTrue(CategorySelection.isSelected(selected, "bebidas"))
        val withTwo = CategorySelection.toggle(selected, "Frío")
        assertEquals(listOf("Bebidas", "Frío"), withTwo)
        assertEquals(listOf("Frío"), CategorySelection.toggle(withTwo, "BEBIDAS"))
        assertFalse(CategorySelection.isSelected(listOf("Frío"), "Bebidas"))
    }
}
