package com.nexusstock.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpanishNumbersTest {

    @Test
    fun `escribe los numeros en palabras`() {
        val cases = mapOf(
            0L to "cero",
            100L to "cien",
            1000L to "mil",
            1500L to "mil quinientos",
            2026L to "dos mil veintiséis",
            21000L to "veintiún mil",
            31000L to "treinta y un mil",
            101000L to "ciento un mil",
            1_000_000L to "un millón",
            2_500_000L to "dos millones quinientos mil",
            1_234_567L to "un millón doscientos treinta y cuatro mil quinientos sesenta y siete",
            21_000_000L to "veintiún millones",
            1_000_000_000L to "mil millones"
        )
        cases.forEach { (n, words) -> assertEquals(words, spanishNumber(n)) }
    }

    @Test
    fun `lee las cifras grandes con cualquier separador de miles`() {
        assertEquals("Hay un millón de unidades.", "Hay 1.000.000 unidades.".spellNumbers())
        assertEquals("Valor: un millón de €", "Valor: 1,000,000 €".spellNumbers())
        assertEquals("un millón", "1000000".spellNumbers())
        assertEquals("Tornillos M6: dos mil quinientos.", "Tornillos M6: 2.500.".spellNumbers())
    }

    @Test
    fun `lee los decimales`() {
        assertEquals("Precio uno coma cincuenta €.", "Precio 1,50 €.".spellNumbers())
        assertEquals("cero coma cero cinco", "0,05".spellNumbers())
        assertEquals("mil quinientos coma veinticinco", "1.500,25".spellNumbers())
    }

    @Test
    fun `deja en cifras los numeros pequenos para que la voz acierte el genero`() {
        assertEquals("Quedan 1 unidad y 21 cajas.", "Quedan 1 unidad y 21 cajas.".spellNumbers())
    }

    @Test
    fun `toSpeakable lee las cifras en palabras`() {
        assertEquals(
            "Hay un millón de unidades de Tornillos.",
            "Hay 1.000.000 uds. de **Tornillos**.".toSpeakable()
        )
    }
}
