package com.nexusstock.voice

/** Convierte texto en voz. */
interface SpeechSynthesizer {
    /** Lee [text] en voz alta y vuelve cuando termina. Si se cancela, deja de hablar. */
    suspend fun speak(text: String)

    /** Corta la locución en curso, si la hay. */
    fun stop()
}
