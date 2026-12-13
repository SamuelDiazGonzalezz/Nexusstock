package com.nexusstock.voice

private val listMarker = Regex("^([-*•]|\\d+[.)])\\s+")
private val heading = Regex("^#+\\s*")
private val endsSentence = Regex("[.!?:;…]$")
private val units = Regex("\\buds\\.")

/**
 * Prepara una respuesta de Nexus para leerla en voz alta: quita el formato Markdown
 * (negritas, viñetas, títulos, código) y los símbolos que el sintetizador leería literalmente,
 * desarrolla abreviaturas como "uds.", escribe con palabras las cifras grandes y con decimales
 * ("1.000.000" → "un millón") y cierra cada línea con un punto para que haga una pausa entre ellas.
 */
fun String.toSpeakable(): String = lines()
    .map { line ->
        line.trim()
            .replace(listMarker, "")
            .replace(heading, "")
            .replace("**", "")
            .replace("`", "")
            .replace("⚠", "")
            .replace(units, "unidades")
            .trim()
    }
    .filter { it.isNotEmpty() }
    .joinToString(" ") { if (endsSentence.containsMatchIn(it)) it else "$it." }
    .spellNumbers()
