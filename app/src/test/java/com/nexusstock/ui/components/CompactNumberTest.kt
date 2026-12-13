package com.nexusstock.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactNumberTest {

    @Test
    fun `numeros pequenos se muestran tal cual`() {
        assertEquals("0", formatCompact(0))
        assertEquals("994", formatCompact(994))
        assertEquals("999", formatCompact(999))
    }

    @Test
    fun `miles se compactan con k`() {
        assertEquals("1k", formatCompact(1000))
        assertEquals("1k", formatCompact(1030))
        assertEquals("12,5k", formatCompact(12_500))
        assertEquals("999,9k", formatCompact(999_999))
    }

    @Test
    fun `millones se compactan con M`() {
        assertEquals("1M", formatCompact(1_000_000))
        assertEquals("5M", formatCompact(5_000_000))
        assertEquals("2,5M", formatCompact(2_500_000))
        assertEquals("150M", formatCompact(150_500_000))
    }

    @Test
    fun `miles de millones se compactan con MM`() {
        assertEquals("2,1MM", formatCompact(Int.MAX_VALUE))
    }

    @Test
    fun `negativos conservan el signo`() {
        assertEquals("-1,5k", formatCompact(-1500))
    }

    @Test
    fun `numero completo lleva separador de miles`() {
        assertEquals("1.000.000", formatFull(1_000_000))
    }

    @Test
    fun `importes en euros completos, sin centimos y compactos`() {
        assertEquals("10.405.315 €", formatCurrencyNoCents(10_405_315.0).replace('\u00A0', ' '))
        assertEquals("10,4M €", formatCompactCurrency(10_405_315.0))
        assertEquals("999,00 €", formatCurrency(999.0).replace('\u00A0', ' '))
    }
}
