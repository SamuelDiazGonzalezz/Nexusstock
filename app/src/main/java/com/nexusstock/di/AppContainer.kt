package com.nexusstock.di

import android.content.Context
import com.nexusstock.BuildConfig
import com.nexusstock.bot.GroqClient
import com.nexusstock.bot.GroqNexus
import com.nexusstock.bot.InventoryTools
import com.nexusstock.bot.NexusBot
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.local.NexusDatabase
import com.nexusstock.data.repository.InventoryRepository
import com.nexusstock.data.repository.InventoryRepositoryImpl
import com.nexusstock.data.repository.SettingsRepository
import com.nexusstock.data.repository.SettingsRepositoryImpl
import com.nexusstock.voice.AndroidSpeechRecognizer
import com.nexusstock.voice.AndroidSpeechSynthesizer
import com.nexusstock.voice.SpeechRecognizerService
import com.nexusstock.voice.SpeechSynthesizer

/** Inyección de dependencias manual: un único punto donde se crean las dependencias. */
class AppContainer(context: Context) {
    private val database = NexusDatabase.create(context)

    val inventoryRepository: InventoryRepository = InventoryRepositoryImpl(database.productDao())

    val settingsRepository: SettingsRepository = SettingsRepositoryImpl(context)

    val nexusBot: NexusBot = NexusBot(
        apiKey = { settingsRepository.groqApiKey.value },
        createAi = { key -> GroqNexus(GroqClient(key), InventoryTools(inventoryRepository), BuildConfig.GROQ_MODEL) },
        local = RuleBasedNexus(inventoryRepository)
    )

    // Voz: se usan las APIs de Android detrás de interfaces para poder sustituirlas en los tests.
    val speechRecognizer: SpeechRecognizerService = AndroidSpeechRecognizer(context)
    val speechSynthesizer: SpeechSynthesizer = AndroidSpeechSynthesizer(context)
}
