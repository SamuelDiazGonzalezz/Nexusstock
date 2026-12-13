package com.nexusstock.voice

/**
 * Cifras dentro de un texto: enteros con o sin separador de miles ("1.000.000", "1,000,000", "1000000")
 * y, opcionalmente, una parte decimal ("1,50", "2.5").
 */
private val numberInText =
    Regex("(?<![\\p{L}\\d])(\\d{1,3}(?:[.,\\u00A0\\u202F]\\d{3})+|\\d+)(?:([.,])(\\d+))?(?![\\p{L}\\d])")

private val units = listOf(
    "", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve",
    "diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho", "diecinueve",
    "veinte", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete",
    "veintiocho", "veintinueve"
)
private val tens = listOf("", "", "", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
private val hundreds = listOf(
    "", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos",
    "seiscientos", "setecientos", "ochocientos", "novecientos"
)

/** A partir de aquí se deja la cifra tal cual (un billón o más). */
private const val LIMIT = 1_000_000_000_000L

/**
 * Escribe con palabras las cifras que el sintetizador leería mal, para que "1.000.000"
 * suene "un millón" y no "uno, cero, cero…".
 *
 * Los enteros menores de 1000 sin decimales se dejan en cifras: la voz ya los lee bien
 * y así acierta el género ("1 unidad" se lee "una unidad").
 */
fun String.spellNumbers(): String = numberInText.replace(this) { match ->
    val after = substring(match.range.last + 1)
    val integerText = match.groupValues[1]
    val decimals = match.groupValues[3]
    val digits = integerText.filter(Char::isDigit)
    val value = digits.toLongOrNull()
    val hasThousandsSeparator = digits.length != integerText.length
    when {
        value == null || value >= LIMIT -> match.value
        decimals.isEmpty() && !hasThousandsSeparator && value < 1000 -> match.value
        // "1.000.000 unidades" → "un millón de unidades"
        decimals.isEmpty() -> spanishNumber(value).let { if (it.endsWith("llón") || it.endsWith("llones")) it + ofBeforeNoun(after) else it }
        else -> "${spanishNumber(value)} coma ${decimalWords(decimals)}"
    }
}

private val nounAfter = Regex("^\\s*(\\p{L}|€)")
private val ofAfter = Regex("^\\s*de\\b")

private fun ofBeforeNoun(after: String): String =
    if (nounAfter.containsMatchIn(after) && !ofAfter.containsMatchIn(after)) " de" else ""

/** Número entero en palabras, en español: 1_000_000 → "un millón". */
fun spanishNumber(n: Long): String {
    require(n in 0 until LIMIT) { "Fuera de rango: $n" }
    if (n == 0L) return "cero"
    val millions = n / 1_000_000
    val thousands = (n % 1_000_000) / 1000
    val rest = (n % 1000).toInt()
    val parts = mutableListOf<String>()
    if (millions > 0) parts += if (millions == 1L) "un millón" else "${shortened(spanishNumber(millions))} millones"
    if (thousands > 0) parts += if (thousands == 1L) "mil" else "${shortened(belowThousand(thousands.toInt()))} mil"
    if (rest > 0) parts += belowThousand(rest)
    return parts.joinToString(" ")
}

private fun belowThousand(n: Int): String {
    val hundred = when {
        n < 100 -> ""
        n == 100 -> "cien"
        else -> hundreds[n / 100]
    }
    val r = n % 100
    val rest = when {
        r == 0 -> ""
        r < 30 -> units[r]
        r % 10 == 0 -> tens[r / 10]
        else -> "${tens[r / 10]} y ${units[r % 10]}"
    }
    return listOf(hundred, rest).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Delante de "mil" y "millones", "uno" pasa a "un": "veintiún mil", "treinta y un millones". */
private fun shortened(words: String): String = when {
    words.endsWith("veintiuno") -> words.dropLast("veintiuno".length) + "veintiún"
    words.endsWith("uno") -> words.dropLast(3) + "un"
    else -> words
}

/** "50" → "cincuenta"; con ceros delante o más de dos cifras se lee cifra a cifra: "05" → "cero cinco". */
private fun decimalWords(decimals: String): String =
    if (decimals.startsWith('0') || decimals.length > 2) decimals.map { spanishNumber(it.digitToInt().toLong()) }.joinToString(" ")
    else spanishNumber(decimals.toLong())
