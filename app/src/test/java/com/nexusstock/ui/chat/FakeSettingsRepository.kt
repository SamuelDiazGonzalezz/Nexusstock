package com.nexusstock.ui.chat

import com.nexusstock.data.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ajustes en memoria para los tests del chat (sin clave de Groq por defecto). */
class FakeSettingsRepository(initialKey: String = "") : SettingsRepository {
    private val key = MutableStateFlow(initialKey)
    override val groqApiKey: StateFlow<String> = key
    override fun setGroqApiKey(key: String) { this.key.value = key }
    override fun clearGroqApiKey() { key.value = "" }
}
