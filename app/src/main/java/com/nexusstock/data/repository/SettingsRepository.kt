package com.nexusstock.data.repository

import kotlinx.coroutines.flow.StateFlow

/** Ajustes de la app que elige el usuario. De momento, la clave de la API de Groq. */
interface SettingsRepository {
    /** Clave de Groq guardada en el dispositivo; cadena vacía si no hay ninguna. */
    val groqApiKey: StateFlow<String>

    fun setGroqApiKey(key: String)
    fun clearGroqApiKey()
}
