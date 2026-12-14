package com.nexusstock.di

import android.content.Context
import com.nexusstock.BuildConfig
import com.nexusstock.bot.AppActionsBridge
import com.nexusstock.bot.GroqClient
import com.nexusstock.bot.GroqNexus
import com.nexusstock.bot.InventoryTools
import com.nexusstock.bot.NexusBot
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.csv.CsvExporter
import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.local.NexusDatabase
import com.nexusstock.data.repository.InventoryRepository
import com.nexusstock.data.repository.InventoryRepositoryImpl

/** Inyección de dependencias manual: un único punto donde se crean las dependencias. */
class AppContainer(context: Context) {
    private val database = NexusDatabase.create(context)

    val inventoryRepository: InventoryRepository = InventoryRepositoryImpl(database.productDao())

    val csvImporter = CsvImporter(inventoryRepository)
    val csvExporter = CsvExporter(inventoryRepository)

    /** El ChatViewModel se engancha aquí para que Nexus pueda importar y exportar. */
    val appActions = AppActionsBridge()

    val nexusBot: NexusBot = NexusBot(
        ai = BuildConfig.GROQ_API_KEY.takeIf { it.isNotBlank() }?.let { key ->
            GroqNexus(GroqClient(key), InventoryTools(inventoryRepository, appActions), BuildConfig.GROQ_MODEL)
        },
        local = RuleBasedNexus(inventoryRepository, appActions)
    )
}
