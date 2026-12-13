package com.nexusstock.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.nexusstock.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

/**
 * Adaptador de [SpeechRecognizer] de Android a [SpeechRecognizerService].
 * Crea un reconocedor nuevo en cada escucha y lo destruye al terminar, así no queda el micrófono abierto.
 */
class AndroidSpeechRecognizer(
    private val context: Context,
    private val languageTag: String = "es-ES"
) : SpeechRecognizerService {

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun listen(): Flow<SpeechEvent> = callbackFlow {
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        // Si el reconocedor ya terminó, no se le cancela: daría "not connected to the recognition service".
        var finished = false
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                trySend(SpeechEvent.Ready)
            }

            override fun onRmsChanged(rmsdB: Float) {
                // El nivel llega aproximadamente entre -2 y 10 dB.
                trySend(SpeechEvent.Level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)))
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults.bestText()?.let {
                    if (BuildConfig.DEBUG) Log.d(TAG, "Parcial: $it")
                    trySend(SpeechEvent.Partial(it))
                }
            }

            override fun onResults(results: Bundle?) {
                finished = true
                val text = results.bestText().orEmpty()
                if (BuildConfig.DEBUG) Log.d(TAG, "Final: $text")
                trySend(SpeechEvent.Final(text))
                close()
            }

            override fun onError(error: Int) {
                finished = true
                val reason = error.toSpeechError()
                if (reason != SpeechError.NO_MATCH) Log.w(TAG, "Error de reconocimiento $error ($reason)")
                trySend(SpeechEvent.Error(reason))
                close()
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        recognizer.startListening(intent)

        awaitClose {
            if (!finished) recognizer.cancel()
            recognizer.destroy()
        }
    }.flowOn(Dispatchers.Main.immediate) // SpeechRecognizer solo se puede usar desde el hilo principal

    private fun Bundle?.bestText(): String? =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()

    private fun Int.toSpeechError(): SpeechError = when (this) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechError.NO_MATCH
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechError.NO_PERMISSION
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER -> SpeechError.NETWORK
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechError.BUSY
        ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> SpeechError.UNAVAILABLE
        else -> SpeechError.OTHER
    }

    private companion object {
        const val TAG = "NexusVoice"

        // Constantes de API 31; se ponen a mano porque minSdk es 26.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
