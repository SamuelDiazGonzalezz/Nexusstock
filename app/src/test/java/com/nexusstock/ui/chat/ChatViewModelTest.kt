package com.nexusstock.ui.chat

import com.nexusstock.bot.FakeRepository
import com.nexusstock.bot.NexusBot
import com.nexusstock.bot.RuleBasedNexus
import com.nexusstock.data.model.Sender
import com.nexusstock.voice.SpeechError
import com.nexusstock.voice.SpeechEvent
import com.nexusstock.voice.SpeechRecognizerService
import com.nexusstock.voice.SpeechSynthesizer
import com.nexusstock.voice.toSpeakable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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

    private class FakeSynthesizer : SpeechSynthesizer {
        val spoken = mutableListOf<String>()
        var stops = 0
        override suspend fun speak(text: String) {
            spoken += text
        }

        override fun stop() {
            stops++
        }
    }

    /** Sintetizador que no termina de hablar hasta que le cortan, para probar las interrupciones. */
    private class EndlessSynthesizer : SpeechSynthesizer {
        val spoken = mutableListOf<String>()
        var interrupted = 0
        override suspend fun speak(text: String) {
            spoken += text
            try {
                awaitCancellation()
            } finally {
                interrupted++
            }
        }

        override fun stop() = Unit
    }

    private val recognizer = FakeRecognizer()
    private val synthesizer = FakeSynthesizer()
    private val bot = NexusBot(ai = null, local = RuleBasedNexus(FakeRepository()))

    private fun viewModel(rec: FakeRecognizer = recognizer) = ChatViewModel(bot, rec, synthesizer)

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

    // --- Modo conversación ---

    @Test
    fun `la conversacion envia lo que oye, lo lee en voz alta y vuelve a escuchar`() = runTest {
        recognizer.enqueue(SpeechEvent.Final("añade 10 tornillos"))
        val vm = viewModel()

        vm.startConversation()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("añade 10 tornillos", state.messages[1].text)
        assertEquals(Sender.USER, state.messages[1].sender)
        val answer = state.messages.last()
        assertEquals(Sender.NEXUS, answer.sender)
        assertEquals(listOf(answer.text.toSpeakable()), synthesizer.spoken)
        assertFalse(synthesizer.spoken.single().contains("**"))
        assertEquals(VoiceMode.CONVERSATION, state.voice.mode)
        assertEquals(VoicePhase.LISTENING, state.voice.phase)
        assertEquals(2, recognizer.listens)

        vm.stopVoice()
        assertEquals(VoiceMode.OFF, vm.uiState.value.voice.mode)
    }

    @Test
    fun `hablar mientras Nexus habla le corta y atiende la nueva orden`() = runTest {
        val endless = EndlessSynthesizer()
        recognizer.enqueue(SpeechEvent.Final("añade 10 tornillos"))
        // Mientras Nexus habla, el micrófono oye primero su eco y luego al usuario.
        recognizer.enqueue(
            SpeechEvent.Partial("hecho he añadido"),
            SpeechEvent.Partial("cuántos tornillos"),
            SpeechEvent.Final("cuántos tornillos hay")
        )
        val vm = ChatViewModel(bot, recognizer, endless)

        vm.startConversation()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, endless.interrupted)
        assertEquals("cuántos tornillos hay", state.messages[3].text)
        assertEquals(Sender.USER, state.messages[3].sender)
        assertEquals(Sender.NEXUS, state.messages.last().sender)
        assertEquals(2, endless.spoken.size) // contesta a la segunda orden
        assertEquals(VoicePhase.SPEAKING, state.voice.phase)

        vm.stopVoice()
    }

    @Test
    fun `el eco de su propia voz no corta a Nexus`() = runTest {
        val endless = EndlessSynthesizer()
        recognizer.enqueue(SpeechEvent.Final("añade 10 tornillos"))
        recognizer.enqueue(SpeechEvent.Partial("hecho he añadido"), SpeechEvent.Final("hecho he añadido"))
        val vm = ChatViewModel(bot, recognizer, endless)

        vm.startConversation()
        advanceUntilIdle()

        assertEquals(0, endless.interrupted)
        assertEquals(VoicePhase.SPEAKING, vm.uiState.value.voice.phase)
        assertEquals("", vm.uiState.value.voice.partial)
        assertEquals(3, vm.uiState.value.messages.size)

        vm.stopVoice()
    }

    @Test
    fun `decir para le calla sin enviar nada y vuelve a escuchar`() = runTest {
        val endless = EndlessSynthesizer()
        recognizer.enqueue(SpeechEvent.Final("añade 10 tornillos"))
        recognizer.enqueue(SpeechEvent.Final("para"))
        val vm = ChatViewModel(bot, recognizer, endless)

        vm.startConversation()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, endless.interrupted)
        assertEquals(3, state.messages.size)
        assertEquals(VoicePhase.LISTENING, state.voice.phase)
        assertEquals(VoiceMode.CONVERSATION, state.voice.mode)

        vm.stopVoice()
    }

    @Test
    fun `la conversacion se pausa tras dos silencios seguidos`() = runTest {
        recognizer.enqueue(SpeechEvent.Error(SpeechError.NO_MATCH))
        recognizer.enqueue(SpeechEvent.Final(""))
        val vm = viewModel()

        vm.startConversation()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(VoiceMode.OFF, state.voice.mode)
        assertNotNull(state.voiceNotice)
        assertEquals(1, state.messages.size)
    }

    @Test
    fun `un error de red termina la conversacion con un aviso claro`() = runTest {
        recognizer.enqueue(SpeechEvent.Error(SpeechError.NETWORK))
        val vm = viewModel()

        vm.startConversation()

        assertEquals(VoiceMode.OFF, vm.uiState.value.voice.mode)
        assertEquals(SpeechError.NETWORK.userMessage, vm.uiState.value.voiceNotice)
    }

    @Test
    fun `terminar mientras Nexus piensa no pierde la respuesta ni la lee`() = runTest {
        recognizer.enqueue(SpeechEvent.Final("lista"))
        val vm = viewModel()

        vm.startConversation()
        assertEquals(VoicePhase.THINKING, vm.uiState.value.voice.phase)
        vm.stopVoice()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(VoiceMode.OFF, state.voice.mode)
        assertFalse(state.isTyping)
        assertEquals(Sender.NEXUS, state.messages.last().sender)
        assertTrue(synthesizer.spoken.isEmpty())
    }

    @Test
    fun `sin reconocimiento de voz en el dispositivo se avisa y no se escucha`() = runTest {
        val unavailable = FakeRecognizer(isAvailable = false)
        val vm = viewModel(unavailable)

        vm.startConversation()

        assertEquals(VoiceMode.OFF, vm.uiState.value.voice.mode)
        assertEquals(SpeechError.UNAVAILABLE.userMessage, vm.uiState.value.voiceNotice)
        assertEquals(0, unavailable.listens)
    }

    @Test
    fun `denegar el permiso de microfono muestra como activarlo`() = runTest {
        val vm = viewModel()

        vm.onMicPermissionDenied()

        assertEquals(SpeechError.NO_PERMISSION.userMessage, vm.uiState.value.voiceNotice)
    }
}
