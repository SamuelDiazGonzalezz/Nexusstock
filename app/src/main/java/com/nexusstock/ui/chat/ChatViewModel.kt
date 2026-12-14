package com.nexusstock.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexusstock.bot.AppActions
import com.nexusstock.bot.AppActionsBridge
import com.nexusstock.bot.ExportedCsv
import com.nexusstock.bot.NexusBot
import com.nexusstock.data.csv.CsvExport
import com.nexusstock.data.csv.CsvExporter
import com.nexusstock.data.csv.CsvFormatException
import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.csv.ImportPlan
import com.nexusstock.data.model.ChatMessage
import com.nexusstock.data.model.Product
import com.nexusstock.data.model.Sender
import com.nexusstock.data.repository.SettingsRepository
import com.nexusstock.voice.SpeechError
import com.nexusstock.voice.SpeechEvent
import com.nexusstock.voice.SpeechRecognizerService
import com.nexusstock.voice.SpeechSynthesizer
import com.nexusstock.voice.toSpeakable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import com.nexusstock.ui.csv.CsvFile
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
    DICTATION,

    /** Manos libres: escuchar, responder en voz alta y volver a escuchar. */
    CONVERSATION
}

/** Fase del modo conversación (patrón State). */
enum class VoicePhase { IDLE, LISTENING, THINKING, SPEAKING }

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
    /** Clave guardada con solo los últimos caracteres visibles, o null si no hay ninguna. */
    val maskedApiKey: String? = null,
    val isVoiceAvailable: Boolean = false,
    val voice: VoiceUiState = VoiceUiState(),
    /** Aviso para el usuario sobre la voz (permiso, red, silencio…). */
    val voiceNotice: String? = null,
    /** Producto con el que se ha abierto el chat desde el inventario, si lo hay. */
    val focusedProduct: Product? = null,
    /** Importación leída y pendiente de que el usuario pulse Importar o Cancelar. */
    val pendingImport: ImportPlan? = null,
    /** CSV generado: la pantalla ofrece los botones Guardar archivo y Compartir. */
    val export: CsvExport? = null,
    /** El usuario ha pedido importar escribiendo: la pantalla ofrece un botón para elegir el archivo. */
    val offerCsvPicker: Boolean = false,
    /** Ya se ha enseñado la lista de repetidos de la importación pendiente: el botón deja de salir. */
    val repeatedShown: Boolean = false
)

class ChatViewModel(
    private val bot: NexusBot,
    private val settings: SettingsRepository,
    private val recognizer: SpeechRecognizerService,
    private val synthesizer: SpeechSynthesizer,
    private val importer: CsvImporter,
    private val exporter: CsvExporter,
    private val actionsBridge: AppActionsBridge? = null
) : ViewModel(), AppActions {

    private val _uiState = MutableStateFlow(ChatUiState(isVoiceAvailable = recognizer.isAvailable))
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /** Escucha o conversación en curso. Solo puede haber una a la vez. */
    private var voiceJob: Job? = null

    /**
     * Se pone a true cuando Nexus usa la importación pendiente durante una respuesta.
     * Si la respuesta trata de otra cosa, los botones de la importación desaparecen.
     */
    @Volatile private var importTouched = false

    init {
        // Nexus (reglas o Groq) pide importar/exportar a través de este ViewModel.
        actionsBridge?.target = this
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

    /** Pone el chat en contexto de [product] para poder modificarlo rápidamente. */
    fun focusProduct(product: Product) {
        val summary = "Has abierto **${product.name}**: ${product.quantity} uds. (mínimo ${product.minStock}). " +
            "¿Qué quieres cambiar?"
        _uiState.update {
            it.copy(
                messages = it.messages + ChatMessage(text = summary, sender = Sender.NEXUS),
                focusedProduct = product,
                input = ""
            )
        }
    }

    fun clearFocusedProduct() = _uiState.update { it.copy(focusedProduct = null) }

    fun send(text: String = _uiState.value.input) {
        submit(text)
    }

    /**
     * Añade el mensaje al chat y pide la respuesta a Nexus.
     * Va en su propia corrutina para que, si el usuario corta la voz a mitad,
     * la orden no se quede a medias en el inventario.
     */
    private fun submit(text: String): Deferred<String>? {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.isTyping) return null
        _uiState.update {
            it.copy(
                messages = it.messages + ChatMessage(text = message, sender = Sender.USER),
                input = "",
                isTyping = true,
                offerCsvPicker = false,
                export = null
            )
        }
        importTouched = false
        return viewModelScope.async {
            if (!bot.isAiEnabled) delay(350) // pequeña pausa para que la respuesta se sienta natural
            val answer = try {
                bot.reply(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Nexus no pudo responder a \"$message\"", e)
                UNEXPECTED_ERROR
            }
            _uiState.update {
                it.copy(
                    messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS),
                    isTyping = false,
                    // Después de otra operación no se quedan colgados Importar / Cancelar / Ver repetidos.
                    pendingImport = if (importTouched) it.pendingImport else null
                )
            }
            answer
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

    /** Entra en el modo conversación: escucha, responde en voz alta y vuelve a escuchar. */
    fun startConversation() {
        if (!canStartVoice()) return
        setVoice(VoiceUiState(mode = VoiceMode.CONVERSATION, phase = VoicePhase.LISTENING))
        voiceJob = viewModelScope.launch {
            var silences = 0
            while (true) {
                updateVoice { it.copy(phase = VoicePhase.LISTENING, partial = "", level = 0f) }
                when (val heard = listenOnce()) {
                    is Heard.Text -> {
                        silences = 0
                        updateVoice { it.copy(phase = VoicePhase.THINKING, partial = "", level = 0f) }
                        val answer = submit(heard.text)?.await() ?: continue
                        updateVoice { it.copy(phase = VoicePhase.SPEAKING) }
                        synthesizer.speak(answer.toSpeakable())
                    }

                    Heard.Silence -> if (++silences >= MAX_SILENCES) {
                        finishVoice(notice = "Modo conversación en pausa: no te he oído. Pulsa la onda para seguir.")
                        return@launch
                    }

                    is Heard.Failure -> {
                        finishVoice(notice = heard.reason.userMessage)
                        return@launch
                    }
                }
            }
        }
    }

    /** Mientras Nexus habla, tocar el indicador le corta y vuelve a escuchar (control del usuario). */
    fun interruptSpeech() {
        if (_uiState.value.voice.phase == VoicePhase.SPEAKING) synthesizer.stop()
    }

    /** Termina cualquier uso de la voz: dictado o conversación. */
    fun stopVoice() {
        voiceJob?.cancel()
        voiceJob = null
        synthesizer.stop()
        // Si se para un dictado, el campo conserva lo que ya se había transcrito.
        setVoice(VoiceUiState())
    }

    fun onMicPermissionDenied() {
        _uiState.update { it.copy(voiceNotice = SpeechError.NO_PERMISSION.userMessage) }
    }

    fun dismissVoiceNotice() = _uiState.update { it.copy(voiceNotice = null) }

    override fun onCleared() {
        synthesizer.stop()
        if (actionsBridge?.target === this) actionsBridge.target = null
    }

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

    private fun finishVoice(notice: String?) {
        voiceJob = null
        _uiState.update { it.copy(voice = VoiceUiState(), voiceNotice = notice) }
    }

    private fun setVoice(voice: VoiceUiState) = _uiState.update { it.copy(voice = voice) }
    private inline fun updateVoice(change: (VoiceUiState) -> VoiceUiState) = _uiState.update { it.copy(voice = change(it.voice)) }

    private fun join(base: String, spoken: String) = listOf(base, spoken.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    private sealed interface Heard {
        data class Text(val text: String) : Heard
        data object Silence : Heard
        data class Failure(val reason: SpeechError) : Heard
    }

    // ---------- Exportar CSV ----------

    /** Lo piden las reglas o Groq: genera el CSV y la pantalla deja guardarlo o compartirlo. */
    override suspend fun exportCsv(): ExportedCsv? {
        val csv = exporter.export() ?: return null
        _uiState.update { it.copy(export = csv, pendingImport = null, offerCsvPicker = false) }
        return ExportedCsv(csv.fileName, csv.productCount)
    }

    /** El usuario ya ha pulsado Guardar archivo o Compartir. */
    fun onExportHandled() = _uiState.update { it.copy(export = null) }

    // ---------- Importar CSV ----------

    /** Lo piden las reglas o Groq: aparece el botón «Elegir archivo CSV». */
    override fun requestCsvImport() = _uiState.update { it.copy(offerCsvPicker = true, pendingImport = null, export = null) }

    override fun pendingImport(): ImportPlan? = _uiState.value.pendingImport

    override fun keepPendingImport() { importTouched = true }

    override fun updatePendingImport(plan: ImportPlan) {
        importTouched = true
        _uiState.update { it.copy(pendingImport = plan.takeIf { p -> p.hasChanges }) }
    }

    override suspend fun confirmPendingImport(): Int? {
        val plan = _uiState.value.pendingImport ?: return null
        val saved = importer.apply(plan)
        _uiState.update { it.copy(pendingImport = null) }
        return saved
    }

    override fun cancelPendingImport(): Boolean {
        val hadImport = _uiState.value.pendingImport != null
        _uiState.update { it.copy(pendingImport = null) }
        return hadImport
    }

    /** El usuario ha pulsado el botón para elegir el archivo (o ha pasado a otra cosa). */
    fun onCsvPickerOpened() = _uiState.update { it.copy(offerCsvPicker = false) }

    /** El usuario ha elegido un archivo con el botón 📎. Se lee y se enseña el resumen, sin guardar. */
    fun onCsvSelected(file: Result<CsvFile>) {
        val name = file.getOrNull()?.name ?: "archivo"
        _uiState.update {
            it.copy(
                messages = it.messages + ChatMessage(text = "📎 $name", sender = Sender.USER),
                isTyping = true,
                pendingImport = null,
                offerCsvPicker = false,
                export = null
            )
        }
        viewModelScope.launch {
            val plan = file.mapCatching { importer.plan(it.text) }
            val answer = plan.fold(
                onSuccess = { it.summary(name) },
                onFailure = { error ->
                    when (error) {
                        is CsvFormatException -> "No puedo importar **$name**: ${error.message}\n\n$FORMAT_HELP"
                        else -> "No he podido leer el archivo. ${error.message.orEmpty()}".trim()
                    }
                }
            )
            _uiState.update {
                it.copy(
                    messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS),
                    isTyping = false,
                    pendingImport = plan.getOrNull()?.takeIf { p -> p.hasChanges },
                    repeatedShown = false
                )
            }
        }
    }

    fun confirmImport() {
        val plan = _uiState.value.pendingImport ?: return
        _uiState.update { it.copy(pendingImport = null, isTyping = true) }
        viewModelScope.launch {
            val answer = runCatching { importer.apply(plan) }.fold(
                onSuccess = { "Listo, he importado **$it** ${if (it == 1) "producto" else "productos"}." },
                onFailure = { "No se ha importado nada porque ha fallado el guardado. Inténtalo otra vez." }
            )
            _uiState.update {
                it.copy(messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS), isTyping = false)
            }
        }
    }

    /** Botón «Ver repetidos»: enseña qué productos del CSV ya están en el inventario. */
    fun showRepeated() {
        val plan = _uiState.value.pendingImport ?: return
        replyLocally(plan.repeatedSummary())
        _uiState.update { it.copy(repeatedShown = true) }
    }

    private fun replyLocally(text: String) = _uiState.update {
        it.copy(messages = it.messages + ChatMessage(text = text, sender = Sender.NEXUS), isTyping = false)
    }

    fun cancelImport() = _uiState.update {
        it.copy(
            pendingImport = null,
            messages = it.messages + ChatMessage(text = "Importación cancelada. No he cambiado nada.", sender = Sender.NEXUS)
        )
    }

    private companion object {
        /** Silencios seguidos antes de pausar el modo conversación, para no dejar el micrófono abierto. */
        const val MAX_SILENCES = 2
        const val TAG = "ChatViewModel"
        const val UNEXPECTED_ERROR = "No he podido completar la petición por un problema inesperado. Inténtalo de nuevo."
        /** "¿cuáles se repiten?", "¿qué productos ya existen?"… mientras hay una importación pendiente. */
        const val FORMAT_HELP = "La primera fila tiene que llevar los nombres de las columnas, por ejemplo:\n" +
            "nombre;categorias;cantidad;stock_minimo;precio\n" +
            "Agua 1L;Bebidas|Frío;24;6;0,65"
    }
}

/** "gsk_abc…wxyz" → "••••wxyz": sirve para reconocer la clave sin mostrarla. */
private fun String.masked(): String? = takeIf { it.isNotBlank() }?.let { "••••" + it.takeLast(4) }
