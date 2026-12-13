package com.nexusstock.bot

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Abstracción del endpoint de chat para poder sustituirlo en los tests. */
fun interface ChatCompletionApi {
    suspend fun complete(request: JSONObject): JSONObject
}

/** Cliente mínimo de la API de Groq (compatible con OpenAI) sin dependencias externas. */
class GroqClient(private val apiKey: String) : ChatCompletionApi {

    override suspend fun complete(request: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            connection.outputStream.use { it.write(request.toString().toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                // El detalle técnico solo va al log; al usuario le llega un mensaje sencillo.
                Log.w(TAG, "Groq respondió $code: ${body.take(300)}")
                throw GroqHttpException(code)
            }
            JSONObject(body)
        } catch (e: IOException) {
            if (e !is GroqHttpException) Log.w(TAG, "Fallo de red al llamar a Groq", e)
            throw e
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TAG = "GroqClient"
        const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    }
}

/**
 * Respuesta de error de Groq. Su [message] está pensado para el usuario:
 * dice qué pasa sin códigos ni texto técnico.
 */
class GroqHttpException(val code: Int) : IOException(userMessageFor(code)) {
    private companion object {
        fun userMessageFor(code: Int): String = when (code) {
            401, 403 -> "la clave de la IA no es válida, uso las reglas básicas"
            429 -> "la IA ha recibido demasiadas consultas, espera un minuto; mientras, uso las reglas básicas"
            in 500..599 -> "el servicio de IA no está disponible ahora mismo, uso las reglas básicas"
            else -> "la IA no ha podido responder, uso las reglas básicas"
        }
    }
}
