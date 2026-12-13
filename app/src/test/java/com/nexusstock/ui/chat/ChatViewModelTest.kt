package com.nexusstock.ui.chat

import com.nexusstock.bot.FakeRepository
import com.nexusstock.bot.NexusBot
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.model.Sender
import com.nexusstock.voice.SpeechError
import com.nexusstock.voice.SpeechEvent
import com.nexusstock.voice.SpeechRecognizerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    /** Reconocedor falso: cada escucha reproduce el siguiente guion; sin guion se queda esperando, como un micrófono abierto. */
    private class FakeRecognizer(override val isAvailable: Boolean = true) : SpeechRecognizerService {
        private val scripts = ArrayDeque<List<SpeechEvent>>()
        var listens = 0

        fun enqueue(vararg events: SpeechEvent) = scripts.addLast(events.toList())

        override fun listen(): Flow<SpeechEvent> {
            listens++
            val events = scripts.removeFirstOrNull()
            return flow {
                events?.forEach { emit(it) }
                awaitCancellation()
            }
        }
    }

    private val recognizer = FakeRecognizer()
    private val bot = NexusBot(ai = null, local = RuleBasedNexus(FakeRepository()))

    private fun viewModel(rec: FakeRecognizer = recognizer) = ChatViewModel(bot, rec)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    // --- Dictado ---

    @Test
    fun `el dictado escribe la transcripcion en el campo sin enviarla`() = runTest {
        recognizer.enqueue(SpeechEvent.Ready, SpeechEvent.Partial("añade"), SpeechEvent.Final("añade 10 tornillos"))
        val vm = viewModel()

        vm.toggleDictation()

        val state = vm.uiState.value
        assertEquals("añade 10 tornillos", state.input)
        assertEquals(VoiceMode.OFF, state.voice.mode)
        assertEquals(1, state.messages.size) // solo el saludo: el usuario decide cuándo enviar
    }

    @Test
    fun `el dictado muestra el texto provisional y lo conserva al pararlo`() = runTest {
        recognizer.enqueue(SpeechEvent.Partial("añade diez"))
        val vm = viewModel()

        vm.toggleDictation()
        assertEquals(VoiceMode.DICTATION, vm.uiState.value.voice.mode)
        assertEquals("añade diez", vm.uiState.value.input)

        vm.toggleDictation()
        assertEquals(VoiceMode.OFF, vm.uiState.value.voice.mode)
        assertEquals("añade diez", vm.uiState.value.input)
    }

    @Test
    fun `el dictado se añade a lo que ya habia escrito`() = runTest {
        recognizer.enqueue(SpeechEvent.Final("10 tornillos"))
        val vm = viewModel()
        vm.onInputChange("añade ")

        vm.toggleDictation()

        assertEquals("añade 10 tornillos", vm.uiState.value.input)
    }

    @Test
    fun `si no se oye nada el dictado deja el texto como estaba y avisa`() = runTest {
        recognizer.enqueue(SpeechEvent.Error(SpeechError.NO_MATCH))
        val vm = viewModel()
        vm.onInputChange("hola")

        vm.toggleDictation()

        assertEquals("hola", vm.uiState.value.input)
        assertEquals(SpeechError.NO_MATCH.userMessage, vm.uiState.value.voiceNotice)
    }

    @Test
    fun `denegar el permiso de microfono muestra como activarlo`() = runTest {
        val vm = viewModel()

        vm.onMicPermissionDenied()

        assertEquals(SpeechError.NO_PERMISSION.userMessage, vm.uiState.value.voiceNotice)
    }
}
