package com.nexusstock.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexusstock.bot.NexusBot
import com.nexusstock.data.model.ChatMessage
import com.nexusstock.data.model.Sender
import com.nexusstock.data.repository.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiState(
    val messages: List<ChatMessage> = listOf(
        ChatMessage(text = "Hola, soy **Nexus**. Puedo añadir, retirar, consultar o eliminar productos. Escribe \"ayuda\" para ver ejemplos.", sender = Sender.NEXUS)
    ),
    val input: String = "",
    val isTyping: Boolean = false,
    val isAiEnabled: Boolean = false,
    /** Clave guardada con solo los últimos caracteres visibles, o null si no hay ninguna. */
    val maskedApiKey: String? = null
)

class ChatViewModel(
    private val bot: NexusBot,
    private val settings: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        // Sin clave, Nexus avisa al entrar de dónde se configura la IA.
        if (settings.groqApiKey.value.isBlank()) {
            addNexusMessage("Ahora estoy en **modo básico**. Para que entienda peticiones libres con IA, añade tu clave de Groq en **ajustes** (⚙ arriba a la derecha).")
        }
        // El estado de la IA sigue a la clave guardada en los ajustes.
        viewModelScope.launch {
            settings.groqApiKey.collect { key ->
                _uiState.update { it.copy(isAiEnabled = key.isNotBlank(), maskedApiKey = key.masked()) }
            }
        }
    }

    fun saveApiKey(key: String) {
        if (key.isBlank()) return
        settings.setGroqApiKey(key)
        addNexusMessage("Clave de Groq guardada. A partir de ahora respondo con **IA**.")
    }

    fun clearApiKey() {
        settings.clearGroqApiKey()
        addNexusMessage("Clave de Groq borrada. Sigo en **modo básico** con las reglas locales.")
    }

    private fun addNexusMessage(text: String) = _uiState.update {
        it.copy(messages = it.messages + ChatMessage(text = text, sender = Sender.NEXUS))
    }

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
                .getOrElse {
                    Log.e(TAG, "Nexus no pudo responder a \"$message\"", it)
                    UNEXPECTED_ERROR
                }
            _uiState.update {
                it.copy(messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS), isTyping = false)
            }
        }
    }

    private companion object {
        const val TAG = "ChatViewModel"
        const val UNEXPECTED_ERROR = "No he podido completar la petición por un problema inesperado. Inténtalo de nuevo."
    }
}

/** "gsk_abc…wxyz" → "••••wxyz": sirve para reconocer la clave sin mostrarla. */
private fun String.masked(): String? = takeIf { it.isNotBlank() }?.let { "••••" + it.takeLast(4) }
