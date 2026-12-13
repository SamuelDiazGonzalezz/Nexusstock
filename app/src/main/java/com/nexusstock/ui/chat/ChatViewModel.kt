package com.nexusstock.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexusstock.bot.NexusBot
import com.nexusstock.data.model.ChatMessage
import com.nexusstock.data.model.Sender
import com.nexusstock.voice.SpeechError
import com.nexusstock.voice.SpeechEvent
import com.nexusstock.voice.SpeechRecognizerService
import kotlinx.coroutines.Job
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
    DICTATION
}

/** Fase de la escucha (patrón State). */
enum class VoicePhase { IDLE, LISTENING }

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
    private val recognizer: SpeechRecognizerService
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ChatUiState(isAiEnabled = bot.isAiEnabled, isVoiceAvailable = recognizer.isAvailable)
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /** Dictado en curso. Solo puede haber uno a la vez. */
    private var voiceJob: Job? = null

    fun onInputChange(value: String) = _uiState.update { it.copy(input = value) }

    fun send(text: String = _uiState.value.input) {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.isTyping) return
        _uiState.update {
            it.copy(messages = it.messages + ChatMessage(text = message, sender = Sender.USER), input = "", isTyping = true)
        }
        viewModelScope.launch {
            if (!bot.isAiEnabled) delay(350) // pequeña pausa para que la respuesta se sienta natural
            val answer = runCatching { bot.reply(message) }
                .getOrElse { "Ha ocurrido un error: ${it.message}" }
            _uiState.update {
                it.copy(messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS), isTyping = false)
            }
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
                }.copy(voice = VoiceUiState())
            }
        }
    }

    /** Termina el dictado. */
    fun stopVoice() {
        voiceJob?.cancel()
        voiceJob = null
        // Si se para un dictado, el campo conserva lo que ya se había transcrito.
        setVoice(VoiceUiState())
    }

    fun onMicPermissionDenied() {
        _uiState.update { it.copy(voiceNotice = SpeechError.NO_PERMISSION.userMessage) }
    }

    fun dismissVoiceNotice() = _uiState.update { it.copy(voiceNotice = null) }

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

    /** Escucha una frase completa y la devuelve, actualizando el estado mientras tanto. */
    private suspend fun listenOnce(onPartial: (String) -> Unit = {}): Heard {
        val last = recognizer.listen()
            .onEach { event ->
                when (event) {
                    is SpeechEvent.Level -> updateVoice { it.copy(level = event.value) }
                    is SpeechEvent.Partial -> {
                        updateVoice { it.copy(partial = event.text) }
                        onPartial(event.text)
                    }

                    else -> Unit
                }
            }
            .firstOrNull { it is SpeechEvent.Final || it is SpeechEvent.Error }
        return when (last) {
            is SpeechEvent.Final -> if (last.text.isBlank()) Heard.Silence else Heard.Text(last.text.trim())
            is SpeechEvent.Error -> if (last.reason == SpeechError.NO_MATCH) Heard.Silence else Heard.Failure(last.reason)
            else -> Heard.Silence
        }
    }

    private fun setVoice(voice: VoiceUiState) = _uiState.update { it.copy(voice = voice) }
    private inline fun updateVoice(change: (VoiceUiState) -> VoiceUiState) = _uiState.update { it.copy(voice = change(it.voice)) }

    private fun join(base: String, spoken: String) = listOf(base, spoken.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    private sealed interface Heard {
        data class Text(val text: String) : Heard
        data object Silence : Heard
        data class Failure(val reason: SpeechError) : Heard
    }
}
