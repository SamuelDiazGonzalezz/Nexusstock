package com.nexusstock.ui.chat

import com.nexusstock.bot.FakeRepository
import com.nexusstock.bot.NexusBot
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.csv.CsvExporter
import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.model.Product
import com.nexusstock.data.model.Sender
import com.nexusstock.voice.SpeechEvent
import com.nexusstock.voice.SpeechRecognizerService
import com.nexusstock.voice.SpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatProductFocusTest {
    // El ViewModel escucha la clave de Groq en viewModelScope, que necesita un Main en los tests de JVM.
    init { Dispatchers.setMain(UnconfinedTestDispatcher()) }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val repo = FakeRepository()

    private val viewModel = ChatViewModel(
        NexusBot(apiKey = { "" }, createAi = { error("sin IA en el test") }, local = RuleBasedNexus(repo)),
        FakeSettingsRepository(),
        object : SpeechRecognizerService {
            override val isAvailable = false
            override fun listen(): Flow<SpeechEvent> = emptyFlow()
        },
        object : SpeechSynthesizer {
            override suspend fun speak(text: String) = Unit
            override fun stop() = Unit
        },
        CsvImporter(repo),
        CsvExporter(repo)
    )
    private val tornillos = Product(id = 1, name = "Tornillos", quantity = 12, minStock = 5)

    @Test
    fun abrirConProductoLoDejaEnContextoYLoResume() {
        viewModel.onInputChange("texto a medias")
        viewModel.focusProduct(tornillos)

        val state = viewModel.uiState.value
        assertEquals(tornillos, state.focusedProduct)
        assertEquals("", state.input)
        val last = state.messages.last()
        assertEquals(Sender.NEXUS, last.sender)
        assertTrue(last.text.contains("**Tornillos**"))
        assertTrue(last.text.contains("12 uds."))
    }

    @Test
    fun quitarElProductoVuelveAlChatNormal() {
        viewModel.focusProduct(tornillos)
        viewModel.clearFocusedProduct()

        assertNull(viewModel.uiState.value.focusedProduct)
    }
}
