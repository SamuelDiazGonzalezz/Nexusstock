package com.nexusstock.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Adaptador de [TextToSpeech] de Android a [SpeechSynthesizer].
 * El motor se crea la primera vez que hace falta hablar, no al abrir la app.
 */
class AndroidSpeechSynthesizer(
    private val context: Context,
    private val locale: Locale = Locale.forLanguageTag("es-ES")
) : SpeechSynthesizer {

    private var tts: TextToSpeech? = null
    private var ready: CompletableDeferred<Boolean>? = null

    /** Locuciones en curso, para despertar a quien espera cuando terminan. */
    private val pending = mutableMapOf<String, () -> Unit>()

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finish(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            Log.w(TAG, "Error al leer en voz alta")
            finish(utteranceId)
        }
    }

    private fun finish(utteranceId: String?) {
        val callback = synchronized(pending) { pending.remove(utteranceId) }
        callback?.invoke()
    }

    private suspend fun engine(): TextToSpeech? {
        val deferred = ready ?: CompletableDeferred<Boolean>().also { deferred ->
            ready = deferred
            tts = TextToSpeech(context.applicationContext) { status ->
                deferred.complete(status == TextToSpeech.SUCCESS)
            }
        }
        if (!deferred.await()) {
            Log.w(TAG, "No se pudo iniciar TextToSpeech")
            return null
        }
        return tts?.apply {
            val result = setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "Idioma $locale no disponible para la voz; se usa el del sistema")
            }
            setOnUtteranceProgressListener(progressListener)
        }
    }

    override suspend fun speak(text: String) {
        if (text.isBlank()) return
        val engine = engine() ?: return
        val id = UUID.randomUUID().toString()
        suspendCancellableCoroutine { continuation ->
            synchronized(pending) { pending[id] = { if (continuation.isActive) continuation.resume(Unit) } }
            continuation.invokeOnCancellation {
                synchronized(pending) { pending.remove(id) }
                engine.stop()
            }
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) {
                Log.w(TAG, "TextToSpeech rechazó la locución")
                finish(id)
            }
        }
    }

    override fun stop() {
        tts?.stop()
    }

    private companion object {
        const val TAG = "NexusVoice"
    }
}
