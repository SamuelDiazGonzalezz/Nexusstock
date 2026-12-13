package com.nexusstock.voice

import com.nexusstock.voice.BargeInDetector.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class BargeInDetectorTest {
    private val detector = BargeInDetector("Hecho. He añadido 10 unidades a Tornillos. Stock actual: diez.")

    @Test
    fun `reconoce el eco de la propia voz de Nexus`() {
        assertEquals(Kind.ECHO, detector.classify("he añadido"))
        assertEquals(Kind.ECHO, detector.classify("Hecho he anadido 10 unidades a tornillos"))
        assertEquals(Kind.ECHO, detector.classify(""))
    }

    @Test
    fun `reconoce cuando el usuario dice algo nuevo`() {
        assertEquals(Kind.SPEECH, detector.classify("cuántas tuercas hay"))
        assertEquals(Kind.SPEECH, detector.classify("añade 5 tornillos"))
    }

    @Test
    fun `reconoce las ordenes para que se calle`() {
        assertEquals(Kind.STOP, detector.classify("Para"))
        assertEquals(Kind.STOP, detector.classify("espera, espera"))
        assertEquals(Kind.STOP, detector.classify("cállate"))
    }
}
