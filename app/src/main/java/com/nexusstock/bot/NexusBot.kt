package com.nexusstock.bot

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Punto de entrada de Nexus para la UI.
 * Usa la IA de Groq si el usuario ha guardado una API key y, si falla la conexión,
 * responde con las reglas locales.
 *
 * La clave se lee en cada mensaje mediante [apiKey], así un cambio en los ajustes
 * se aplica al momento sin reiniciar la app.
 */
class NexusBot(
    private val apiKey: () -> String,
    private val createAi: (key: String) -> GroqNexus,
    private val local: RuleBasedNexus
) : NexusEngine {

    private var currentKey = ""
    private var currentAi: GroqNexus? = null

    val isAiEnabled: Boolean get() = apiKey().isNotBlank()

    /** Devuelve el motor de IA para la clave actual; lo recrea solo si la clave cambió. */
    private fun ai(): GroqNexus? {
        val key = apiKey().trim()
        if (key.isEmpty()) {
            currentKey = ""
            currentAi = null
        } else if (key != currentKey || currentAi == null) {
            currentKey = key
            currentAi = createAi(key)
        }
        return currentAi
    }

    override suspend fun reply(input: String): String {
        val ai = ai() ?: return local.reply(input)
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
