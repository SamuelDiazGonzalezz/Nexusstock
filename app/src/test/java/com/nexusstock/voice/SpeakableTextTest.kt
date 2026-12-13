package com.nexusstock.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakableTextTest {

    @Test
    fun `quita las negritas y desarrolla las unidades`() {
        assertEquals(
            "Hecho. He añadido 10 unidades a Tornillos. Stock actual: 10.",
            "Hecho. He añadido 10 uds. a **Tornillos**. Stock actual: 10.".toSpeakable()
        )
    }

    @Test
    fun `une las lineas con pausas y quita los simbolos`() {
        assertEquals(
            "He retirado 3 unidades de Tuercas. Quedan 2. Está por debajo del stock mínimo (5).",
            "He retirado 3 uds. de **Tuercas**. Quedan 2.\n⚠ Está por debajo del stock mínimo (5).".toSpeakable()
        )
    }

    @Test
    fun `quita titulos, vinetas y codigo`() {
        assertEquals(
            "Inventario. Tornillos: 10. Tuercas: 5. Revisa tuercas.",
            "## Inventario\n- **Tornillos**: 10\n- Tuercas: 5\n\n1. Revisa `tuercas`".toSpeakable()
        )
    }
}
