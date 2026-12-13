package com.nexusstock.data.repository

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Guarda los ajustes en SharedPreferences privadas de la app, así la clave de Groq
 * no se compila dentro del APK: la introduce cada usuario desde la pantalla de Nexus.
 */
class SettingsRepositoryImpl(context: Context) : SettingsRepository {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _groqApiKey = MutableStateFlow(prefs.getString(KEY_GROQ_API_KEY, null).orEmpty())
    override val groqApiKey: StateFlow<String> = _groqApiKey.asStateFlow()

    override fun setGroqApiKey(key: String) {
        val value = key.trim()
        if (value.isEmpty()) return clearGroqApiKey()
        prefs.edit { putString(KEY_GROQ_API_KEY, value) }
        _groqApiKey.value = value
    }

    override fun clearGroqApiKey() {
        prefs.edit { remove(KEY_GROQ_API_KEY) }
        _groqApiKey.value = ""
    }

    companion object {
        /** Nombre del fichero de preferencias (se excluye de las copias de seguridad). */
        const val PREFS_NAME = "nexus_settings"
        private const val KEY_GROQ_API_KEY = "groq_api_key"
    }
}
