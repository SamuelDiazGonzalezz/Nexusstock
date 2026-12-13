package com.nexusstock.voice

import java.text.Normalizer

/**
 * Decide si lo que oye el micrófono mientras Nexus habla es el usuario interrumpiendo
 * o el eco de la propia voz de Nexus saliendo por el altavoz.
 *
 * Mientras Nexus habla, el reconocedor transcribe su voz y la del usuario en el mismo texto,
 * y lo nuevo siempre llega al final. Por eso solo se miran las últimas palabras: si varias
 * de ellas no están en la frase que Nexus está leyendo, es el usuario.
 */
class BargeInDetector(spokenText: String) {

    enum class Kind {
        /** Es la voz de Nexus que vuelve a entrar por el micrófono. */
        ECHO,

        /** El usuario pide que se calle ("espera", "calla"…), sin más orden. */
        STOP,

        /** El usuario dice algo nuevo. */
        SPEECH
    }

    private val spokenWords = words(spokenText).toSet()

    private fun isNew(word: String) = word !in spokenWords

    fun classify(transcript: String): Kind {
        val heard = words(transcript)
        if (heard.isEmpty()) return Kind.ECHO
        if (heard.all { it in STOP_WORDS }) return Kind.STOP
        val newAtEnd = heard.takeLast(TAIL_WORDS).filter(::isNew)
        return when {
            newAtEnd.isNotEmpty() && newAtEnd.all { it in STOP_WORDS } -> Kind.STOP
            newAtEnd.size >= MIN_NEW_WORDS -> Kind.SPEECH
            else -> Kind.ECHO
        }
    }

    /**
     * Quita del principio de la transcripción el eco de Nexus y deja solo lo que dijo el usuario:
     * "hecho he añadido diez unidades cuántos tornillos hay" → "cuántos tornillos hay".
     * Empieza en la primera palabra nueva a partir de la cual al menos la mitad del texto es nuevo.
     */
    fun userPart(transcript: String): String {
        val tokens = transcript.trim().split(whitespace).filter { it.isNotEmpty() }
        val new = tokens.map { token -> words(token).let { it.isNotEmpty() && it.all(::isNew) } }
        for (i in tokens.indices) {
            if (new[i] && new.drop(i).count { it } * 2 >= tokens.size - i) {
                return tokens.drop(i).joinToString(" ").trimStart(',', '.', ';', ':', ' ')
            }
        }
        return transcript.trim()
    }

    companion object {
        /** Últimas palabras que se miran para decidir si el usuario está hablando. */
        private const val TAIL_WORDS = 4

        /** Palabras nuevas necesarias para cortar a Nexus; con una sola, un error del reconocedor le cortaría. */
        private const val MIN_NEW_WORDS = 2

        private val STOP_WORDS = setOf(
            "para", "parate", "espera", "calla", "callate", "basta", "stop", "silencio", "vale", "ya", "nexus", "oye"
        )

        private val diacritics = Regex("\\p{Mn}+")
        private val separators = Regex("[^\\p{L}\\d]+")
        private val whitespace = Regex("\\s+")

        /** Palabras en minúscula y sin tildes ni signos. */
        internal fun words(text: String): List<String> =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
                .replace(diacritics, "")
                .split(separators)
                .filter { it.isNotEmpty() }
    }
}
