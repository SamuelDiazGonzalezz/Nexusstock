package com.nexusstock.ui.chat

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
import com.nexusstock.data.model.Sender
import com.nexusstock.ui.csv.CsvFile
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
    private val importer: CsvImporter,
    private val exporter: CsvExporter,
    private val actionsBridge: AppActionsBridge? = null
) : ViewModel(), AppActions {

    private val _uiState = MutableStateFlow(ChatUiState(isAiEnabled = bot.isAiEnabled))
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /**
     * Se pone a true cuando Nexus usa la importación pendiente durante una respuesta.
     * Si la respuesta trata de otra cosa, los botones de la importación desaparecen.
     */
    @Volatile private var importTouched = false

    init {
        // Nexus (reglas o Groq) pide importar/exportar a través de este ViewModel.
        actionsBridge?.target = this
    }

    override fun onCleared() {
        if (actionsBridge?.target === this) actionsBridge.target = null
    }

    fun onInputChange(value: String) = _uiState.update { it.copy(input = value) }

    fun send(text: String = _uiState.value.input) {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.isTyping) return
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
        viewModelScope.launch {
            if (!bot.isAiEnabled) delay(350) // pequeña pausa para que la respuesta se sienta natural
            val answer = runCatching { bot.reply(message) }
                .getOrElse { "Ha ocurrido un error: ${it.message}" }
            _uiState.update {
                it.copy(
                    messages = it.messages + ChatMessage(text = answer, sender = Sender.NEXUS),
                    isTyping = false,
                    // Después de otra operación no se quedan colgados Importar / Cancelar / Ver repetidos.
                    pendingImport = if (importTouched) it.pendingImport else null
                )
            }
        }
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
        const val FORMAT_HELP = "La primera fila tiene que llevar los nombres de las columnas, por ejemplo:\n" +
            "nombre;categorias;cantidad;stock_minimo;precio\n" +
            "Agua 1L;Bebidas|Frío;24;6;0,65"
    }
}
