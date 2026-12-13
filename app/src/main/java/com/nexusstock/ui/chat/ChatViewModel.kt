package com.nexusstock.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexusstock.bot.NexusBot
import com.nexusstock.data.model.ChatMessage
import com.nexusstock.data.model.Sender
import com.nexusstock.voice.BargeInDetector
import com.nexusstock.voice.SpeechError
import com.nexusstock.voice.SpeechEvent
import com.nexusstock.voice.SpeechRecognizerService
import com.nexusstock.voice.SpeechSynthesizer
import com.nexusstock.voice.toSpeakable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Cómo se está usando la voz en el chat. */
enum class VoiceMode {
    /** Sin voz: solo teclado. */
    OFF,

    /** El micrófono escribe en el campo de texto y el usuario decide cuándo enviar. */
    DICTATION,

    /** Manos libres: escuchar, responder en voz alta y volver a escuchar. */
    CONVERSATION
}

/** Fase del modo conversación (patrón State). */
enum class VoicePhase { IDLE, LISTENING, THINKING, SPEAKING }

data class VoiceUiState(
    val mode: VoiceMode = VoiceMode.OFF,
    val phase: VoicePhase = VoicePhase.IDLE,
    /** Lo que se va reconociendo mientras el usuario habla. */
    val partial: String = "",
    /** Volumen de la voz entre 0 y 1, para animar el indicador. */
    val level: Float = 0f
)

data class ChatUiState(
    val messages: List<ChatMessage> = listOf(
        ChatMessage(text = "Hola, soy **Nexus**. Puedo añadir, retirar, consultar o eliminar productos. Escribe \"ayuda\" para ver ejemplos.", sender = Sender.NEXUS)
    ),
    val input: String = "",
    val isTyping: Boolean = false,
    val isAiEnabled: Boolean = false,
    val isVoiceAvailable: Boolean = false,
    val voice: VoiceUiState = VoiceUiState(),
    /** Aviso para el usuario sobre la voz (permiso, red, silencio…). */
    val voiceNotice: String? = null
)

class ChatViewModel(
    private val bot: NexusBot,
    private val recognizer: SpeechRecognizerService,
    private val synthesizer: SpeechSynthesizer
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ChatUiState(isAiEnabled = bot.isAiEnabled, isVoiceAvailable = recognizer.isAvailable)
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /** Escucha o conversación en curso. Solo puede haber una a la vez. */
    private var voiceJob: Job? = null

    fun onInputChange(value: String) = _uiState.update { it.copy(input = value) }

    fun send(text: String = _uiState.value.input) {
        submit(text)
    }

    /**
     * Añade el mensaje al chat y pide la respuesta a Nexus.
     * Va en su propia corrutina para que, si el usuario corta la voz a mitad,
     * la orden no se quede a medias en el inventario.
     */
    private fun submit(text: String): Deferred<String>? {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.isTyping) return null
        _uiState.update {
            it.copy(messages = it.messages + ChatMessage(text = message, sender = Sender.USER), input = "", isTyping = true)
        }
        return viewModelScope.async {
            if (!bot.isAiEnabled) delay(350) // pequeña pausa para que la respuesta se sienta natural
            val answer = try {
                bot.reply(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Ha ocurrido un error: ${e.message}"
            }
            _uiState.update {
                it.copy(messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS), isTyping = false)
            }
            answer
        }
    }

    // --- Voz ---

    /** Pulsar el micrófono: empieza a dictar o, si ya estaba dictando, para. */
    fun toggleDictation() {
        if (_uiState.value.voice.mode == VoiceMode.DICTATION) stopVoice() else startDictation()
    }

    private fun startDictation() {
        if (!canStartVoice()) return
        val base = _uiState.value.input.trim()
        setVoice(VoiceUiState(mode = VoiceMode.DICTATION, phase = VoicePhase.LISTENING))
        voiceJob = viewModelScope.launch {
            val result = listenOnce { partial -> _uiState.update { it.copy(input = join(base, partial)) } }
            _uiState.update { state ->
                when (result) {
                    is Heard.Text -> state.copy(input = join(base, result.text))
                    // Si no se oyó nada, se deja el texto que había antes de dictar.
                    Heard.Silence -> state.copy(input = base, voiceNotice = SpeechError.NO_MATCH.userMessage)
                    is Heard.Failure -> state.copy(input = base, voiceNotice = result.reason.userMessage)
                    Heard.Stopped -> state.copy(input = base)
                }.copy(voice = VoiceUiState())
            }
        }
    }

    /** Entra en el modo conversación: escucha, responde en voz alta y vuelve a escuchar. */
    fun startConversation() {
        if (!canStartVoice()) return
        setVoice(VoiceUiState(mode = VoiceMode.CONVERSATION, phase = VoicePhase.LISTENING))
        voiceJob = viewModelScope.launch {
            var silences = 0
            // Lo que el usuario dijo interrumpiendo a Nexus: se atiende sin volver a escuchar.
            var interruption: Heard? = null
            while (true) {
                val heard = interruption ?: run {
                    updateVoice { it.copy(phase = VoicePhase.LISTENING, partial = "", level = 0f) }
                    listenOnce()
                }
                interruption = null
                when (heard) {
                    is Heard.Text -> {
                        silences = 0
                        updateVoice { it.copy(phase = VoicePhase.THINKING, partial = "", level = 0f) }
                        val answer = submit(heard.text)?.await() ?: continue
                        updateVoice { it.copy(phase = VoicePhase.SPEAKING, partial = "", level = 0f) }
                        interruption = speakListening(answer.toSpeakable())
                    }

                    // El usuario solo pidió que se callara: se le vuelve a escuchar.
                    Heard.Stopped -> silences = 0

                    Heard.Silence -> if (++silences >= MAX_SILENCES) {
                        finishVoice(notice = "Modo conversación en pausa: no te he oído. Pulsa la onda para seguir.")
                        return@launch
                    }

                    is Heard.Failure -> {
                        finishVoice(notice = heard.reason.userMessage)
                        return@launch
                    }
                }
            }
        }
    }

    /**
     * Lee la respuesta en voz alta sin dejar de escuchar, para que el usuario pueda cortar a Nexus
     * hablando, como en una conversación. Devuelve lo que dijo el usuario si habló, o null si no.
     */
    private suspend fun speakListening(text: String): Heard? = coroutineScope {
        // UNDISPATCHED: la voz empieza ya, antes de abrir el micrófono, y no puede quedarse sin arrancar.
        val speech = launch(start = CoroutineStart.UNDISPATCHED) {
            synthesizer.speak(text)
            // Terminó de hablar sin que le cortaran: el micrófono ya está abierto para la respuesta.
            updateVoice { it.copy(phase = VoicePhase.LISTENING) }
        }
        val detector = BargeInDetector(text)
        var heard: Heard? = null
        // El reconocedor se cierra solo tras unos segundos; mientras Nexus siga hablando se vuelve a abrir.
        while (heard == null && speech.isActive) {
            val result = listenOnce(echo = detector, onUserSpeaks = {
                speech.cancel()
                updateVoice { it.copy(phase = VoicePhase.LISTENING) }
            })
            when (result) {
                is Heard.Text, Heard.Stopped -> heard = result
                is Heard.Failure -> break // si no se puede escuchar mientras habla, se le deja terminar
                Heard.Silence -> if (speech.isActive) delay(RELISTEN_DELAY_MS)
            }
        }
        if (heard != null) speech.cancel() else speech.join()
        heard
    }

    /** Mientras Nexus habla, tocar el indicador le corta y vuelve a escuchar (control del usuario). */
    fun interruptSpeech() {
        if (_uiState.value.voice.phase == VoicePhase.SPEAKING) synthesizer.stop()
    }

    /** Termina cualquier uso de la voz: dictado o conversación. */
    fun stopVoice() {
        voiceJob?.cancel()
        voiceJob = null
        synthesizer.stop()
        // Si se para un dictado, el campo conserva lo que ya se había transcrito.
        setVoice(VoiceUiState())
    }

    fun onMicPermissionDenied() {
        _uiState.update { it.copy(voiceNotice = SpeechError.NO_PERMISSION.userMessage) }
    }

    fun dismissVoiceNotice() = _uiState.update { it.copy(voiceNotice = null) }

    override fun onCleared() {
        synthesizer.stop()
    }

    private fun canStartVoice(): Boolean {
        val state = _uiState.value
        if (!state.isVoiceAvailable) {
            _uiState.update { it.copy(voiceNotice = SpeechError.UNAVAILABLE.userMessage) }
            return false
        }
        if (voiceJob?.isActive == true || state.isTyping) return false
        _uiState.update { it.copy(voiceNotice = null) }
        return true
    }

    /**
     * Escucha una frase completa y la devuelve, actualizando el estado mientras tanto.
     *
     * Con [echo], se está escuchando mientras Nexus habla: se ignora lo que sea eco de su voz
     * y se llama a [onUserSpeaks] en cuanto el usuario dice algo de verdad.
     */
    private suspend fun listenOnce(
        echo: BargeInDetector? = null,
        onUserSpeaks: () -> Unit = {},
        onPartial: (String) -> Unit = {}
    ): Heard {
        var userSpoke = echo == null
        val last = recognizer.listen()
            .onEach { event ->
                when (event) {
                    is SpeechEvent.Level -> if (userSpoke) updateVoice { it.copy(level = event.value) }
                    is SpeechEvent.Partial -> {
                        if (!userSpoke) {
                            if (echo?.classify(event.text) == BargeInDetector.Kind.ECHO) return@onEach
                            userSpoke = true
                            onUserSpeaks()
                        }
                        // Mientras Nexus habla, se muestra solo lo que dice el usuario, sin el eco.
                        val text = echo?.userPart(event.text) ?: event.text
                        updateVoice { it.copy(partial = text) }
                        onPartial(text)
                    }

                    else -> Unit
                }
            }
            .firstOrNull { it is SpeechEvent.Final || it is SpeechEvent.Error }
        return when (last) {
            is SpeechEvent.Final -> when {
                last.text.isBlank() -> Heard.Silence
                echo == null -> Heard.Text(last.text.trim())
                else -> when (echo.classify(last.text)) {
                    BargeInDetector.Kind.STOP -> Heard.Stopped
                    BargeInDetector.Kind.ECHO -> if (userSpoke) userOrder(echo, last.text) else Heard.Silence
                    BargeInDetector.Kind.SPEECH -> userOrder(echo, last.text)
                }
            }

            is SpeechEvent.Error -> if (last.reason == SpeechError.NO_MATCH) Heard.Silence else Heard.Failure(last.reason)
            else -> Heard.Silence
        }
    }

    /** La orden del usuario sin el eco de Nexus que se coló delante; si solo pidió silencio, nada. */
    private fun userOrder(echo: BargeInDetector, transcript: String): Heard {
        val order = echo.userPart(transcript)
        return if (echo.classify(order) == BargeInDetector.Kind.STOP) Heard.Stopped else Heard.Text(order)
    }

    private fun finishVoice(notice: String?) {
        voiceJob = null
        _uiState.update { it.copy(voice = VoiceUiState(), voiceNotice = notice) }
    }

    private fun setVoice(voice: VoiceUiState) = _uiState.update { it.copy(voice = voice) }
    private inline fun updateVoice(change: (VoiceUiState) -> VoiceUiState) = _uiState.update { it.copy(voice = change(it.voice)) }

    private fun join(base: String, spoken: String) = listOf(base, spoken.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    private sealed interface Heard {
        data class Text(val text: String) : Heard
        data object Silence : Heard

        /** El usuario cortó a Nexus sin pedir nada más ("para", "espera"…). */
        data object Stopped : Heard
        data class Failure(val reason: SpeechError) : Heard
    }

    private companion object {
        /** Silencios seguidos antes de pausar el modo conversación, para no dejar el micrófono abierto. */
        const val MAX_SILENCES = 2

        /** Pausa antes de reabrir el micrófono mientras Nexus sigue hablando. */
        const val RELISTEN_DELAY_MS = 300L
    }
}
