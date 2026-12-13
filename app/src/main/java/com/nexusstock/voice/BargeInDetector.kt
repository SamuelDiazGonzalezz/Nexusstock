package com.nexusstock.voice

import java.text.Normalizer

/**
 * Decide si lo que oye el micrófono mientras Nexus habla es el usuario interrumpiendo
 * o el eco de la propia voz de Nexus saliendo por el altavoz.
 *
 * Se compara lo transcrito con la frase que se está leyendo: si casi todas sus palabras
 * están en esa frase, es eco.
 */
class BargeInDetector(spokenText: String) {

    enum class Kind {
        /** Es la voz de Nexus que vuelve a entrar por el micrófono. */
        ECHO,

        /** El usuario pide que se calle ("para", "espera"…), sin más orden. */
        STOP,

        /** El usuario dice algo nuevo. */
        SPEECH
    }

    private val spokenWords = words(spokenText).toSet()

    fun classify(transcript: String): Kind {
        val heard = words(transcript)
        if (heard.isEmpty()) return Kind.ECHO
        if (heard.all { it in STOP_WORDS }) return Kind.STOP
        val repeated = heard.count { it in spokenWords }
        return if (repeated >= heard.size * ECHO_RATIO) Kind.ECHO else Kind.SPEECH
    }

    companion object {
        /** Proporción de palabras repetidas a partir de la cual se considera eco. */
        private const val ECHO_RATIO = 0.7

        private val STOP_WORDS = setOf(
            "para", "parate", "espera", "calla", "callate", "basta", "stop", "silencio", "vale", "ya", "nexus", "oye"
        )

        private val diacritics = Regex("\\p{Mn}+")
        private val separators = Regex("[^\\p{L}\\d]+")

        /** Palabras en minúscula y sin tildes. Las cifras se ignoran: la voz las dice con letras y el reconocedor las escribe con números. */
        internal fun words(text: String): List<String> =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
                .replace(diacritics, "")
                .split(separators)
                .filter { word -> word.isNotEmpty() && word.none(Char::isDigit) }
    }
}
