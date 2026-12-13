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
    fun `detecta al usuario aunque haya mucho eco delante`() {
        val longEcho = "hecho he añadido 10 unidades a tornillos stock actual diez hecho he añadido"
        assertEquals(Kind.ECHO, detector.classify(longEcho))
        assertEquals(Kind.SPEECH, detector.classify("$longEcho cuántas tuercas hay"))
        assertEquals(Kind.STOP, detector.classify("$longEcho espera"))
    }

    @Test
    fun `una palabra mal entendida en el eco no corta a Nexus`() {
        assertEquals(Kind.ECHO, detector.classify("hecho he añadido 10 unidades a tornillos estoy actual diez"))
    }

    @Test
    fun `quita el eco del principio de la orden`() {
        assertEquals("cuántas tuercas hay", detector.userPart("hecho he añadido 10 unidades cuántas tuercas hay"))
        assertEquals("añade 5 tuercas", detector.userPart("Hecho, he añadido añade 5 tuercas"))
        assertEquals("cuántas tuercas hay", detector.userPart("cuántas tuercas hay"))
    }

    @Test
    fun `reconoce las ordenes para que se calle`() {
        assertEquals(Kind.STOP, detector.classify("Para"))
        assertEquals(Kind.STOP, detector.classify("espera, espera"))
        assertEquals(Kind.STOP, detector.classify("cállate"))
    }
}
