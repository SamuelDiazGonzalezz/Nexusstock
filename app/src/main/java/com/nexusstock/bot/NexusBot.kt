package com.nexusstock.bot

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Punto de entrada de Nexus para la UI.
 * Usa la IA de Groq si hay API key y, si falla la conexión, responde con las reglas locales.
 */
class NexusBot(
    private val ai: GroqNexus?,
    private val local: RuleBasedNexus
) : NexusEngine {

    val isAiEnabled: Boolean get() = ai != null

    override suspend fun reply(input: String): String {
        if (ai == null) return local.reply(input)
        return try {
            ai.reply(input)
        } catch (e: Exception) {
            // Si la IA ya tocó el inventario no repetimos la orden, para no aplicarla dos veces.
            if (ai.executedTools > 0) {
                "Se perdió la conexión a mitad de la operación. Revisa el inventario antes de repetirla."
            } else {
                local.reply(input) + "\n\n(Modo sin conexión: ${e.offlineReason()})"
            }
        }
    }
}

/** Motivo del fallo en palabras del usuario, en vez del mensaje técnico de la excepción. */
internal fun Exception.offlineReason(): String = when (this) {
    is UnknownHostException, is ConnectException, is NoRouteToHostException ->
        "no hay conexión a internet, uso las reglas básicas"
    is SocketTimeoutException -> "la conexión va demasiado lenta, uso las reglas básicas"
    else -> message ?: "error de red"
}
