package com.nexusstock.ui.components

import java.text.NumberFormat
import java.util.Locale

private val spanish: Locale = Locale.forLanguageTag("es-ES")

private val suffixes = listOf(
    1_000_000_000L to "MM",
    1_000_000L to "M",
    1_000L to "k"
)

/**
 * Formatea una cantidad de forma compacta para que quepa en una línea:
 * 994 -> "994", 1030 -> "1k", 12500 -> "12,5k", 1000000 -> "1M", 5000000 -> "5M".
 *
 * Se trunca a un decimal (nunca redondea hacia arriba), así 999999 se muestra
 * "999,9k" y no "1000k", y el usuario nunca ve más stock del que tiene.
 */
fun formatCompact(value: Long): String {
    if (value < 0) return "-" + formatCompact(-value)
    for ((divisor, suffix) in suffixes) {
        if (value >= divisor) {
            val tenths = value * 10 / divisor
            val whole = tenths / 10
            val decimal = tenths % 10
            return if (decimal == 0L || whole >= 100) "$whole$suffix" else "$whole,$decimal$suffix"
        }
    }
    return value.toString()
}

fun formatCompact(value: Int): String = formatCompact(value.toLong())

/** Número completo con separador de miles en español: 1000000 -> "1.000.000". */
fun formatFull(value: Long): String = NumberFormat.getIntegerInstance(spanish).format(value)

fun formatFull(value: Int): String = formatFull(value.toLong())

/** Importe en euros; a partir de 100.000 € se compacta ("5,2M €") para que quepa en la tarjeta. */
fun formatCompactCurrency(value: Double): String =
    if (value >= 100_000) "${formatCompact(value.toLong())} €"
    else NumberFormat.getCurrencyInstance(spanish).format(value)
