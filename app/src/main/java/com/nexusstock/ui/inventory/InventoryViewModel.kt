package com.nexusstock.ui.inventory

import androidx.lifecycle.SavedStateHandle
import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexusstock.data.csv.CsvExport
import com.nexusstock.data.csv.CsvExporter
import com.nexusstock.data.csv.CsvFormatException
import com.nexusstock.data.csv.CsvImporter
import com.nexusstock.data.csv.ImportPlan
import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.InventoryRepository
import com.nexusstock.ui.csv.CsvFile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InventoryUiState(
    val products: List<Product> = emptyList(),
    val categories: List<String> = emptyList(),
    val editing: Product? = null,
    val isEditorOpen: Boolean = false,
    /** Aviso para el usuario dentro del editor cuando no se puede guardar o eliminar. */
    val editorError: String? = null,
    /** Aviso breve (Snackbar) para fallos fuera del editor. */
    val notice: String? = null,
    /** Productos del inventario completo, sin el filtro de búsqueda. */
    val totalCount: Int = 0
)

/** Estado del diálogo de edición. */
private data class EditorState(val isOpen: Boolean = false, val product: Product? = null, val error: String? = null)

/** Argumento de navegación con el id del producto cuyo editor se abre al entrar en Inventario. */
const val PRODUCT_ID_ARG = "productId"
const val NO_PRODUCT = -1L

/** Qué hacer con el CSV exportado desde Inventario: cada opción tiene su botón. */
enum class ExportTarget { SAVE, SHARE }

data class PendingExport(val csv: CsvExport, val target: ExportTarget)

/** Estado de una importación de CSV lanzada desde Inventario. */
sealed interface InventoryImport {
    /** Archivo leído: se enseña el resumen y se espera a que el usuario confirme. */
    data class Ready(val fileName: String, val plan: ImportPlan) : InventoryImport
    /** No se ha podido leer o guardar: se explica el motivo. */
    data class Failed(val message: String) : InventoryImport
}

class InventoryViewModel(
    private val repository: InventoryRepository,
    private val exporter: CsvExporter,
    private val importer: CsvImporter,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val editor = MutableStateFlow(EditorState())
    private val notice = MutableStateFlow<String?>(null)
    private val deleted = MutableSharedFlow<Product>(extraBufferCapacity = 1)

    /** Productos recién borrados, para ofrecer "Deshacer" en un Snackbar. */
    val deletedProducts: SharedFlow<Product> = deleted.asSharedFlow()

    val uiState: StateFlow<InventoryUiState> =
        combine(
            repository.observeProducts(),
            repository.observeCategories(),
            query,
            editor,
            notice
        ) { products, categories, q, editorState, currentNotice ->
            InventoryUiState(
                products = if (q.isBlank()) products else products.filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.categories.any { category -> category.contains(q, ignoreCase = true) }
                },
                categories = categories,
                totalCount = products.size,
                editing = editorState.product,
                isEditorOpen = editorState.isOpen,
                editorError = editorState.error,
                notice = currentNotice
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryUiState())

    init {
        openRequestedProduct()
    }

    /**
     * Si se llegó desde Inicio pulsando un producto, abre su editor una sola vez:
     * el argumento se consume para que no se vuelva a abrir al recrear la pantalla.
     */
    private fun openRequestedProduct() {
        val productId = savedStateHandle.get<Long>(PRODUCT_ID_ARG) ?: NO_PRODUCT
        if (productId == NO_PRODUCT) return
        savedStateHandle[PRODUCT_ID_ARG] = NO_PRODUCT
        viewModelScope.launch {
            repository.observeProducts().first().find { it.id == productId }?.let(::openEditor)
        }
    }

    private val _export = MutableStateFlow<PendingExport?>(null)
    /** CSV generado y lo que el usuario quiere hacer con él (guardar o compartir). */
    val export: StateFlow<PendingExport?> = _export.asStateFlow()

    /** Exporta el inventario completo (no solo lo filtrado por la búsqueda). */
    fun exportCsv(target: ExportTarget) = viewModelScope.launch {
        _export.value = runCatching { exporter.export() }.getOrNull()?.let { PendingExport(it, target) }
    }

    fun onExportHandled() { _export.value = null }

    private val _csvImport = MutableStateFlow<InventoryImport?>(null)
    val csvImport: StateFlow<InventoryImport?> = _csvImport.asStateFlow()

    /** Lee el CSV elegido y prepara el resumen. No guarda nada hasta [confirmImport]. */
    fun onCsvSelected(file: Result<CsvFile>) = viewModelScope.launch {
        _csvImport.value = file.mapCatching { InventoryImport.Ready(it.name, importer.plan(it.text)) }
            .getOrElse { error ->
                InventoryImport.Failed(
                    when (error) {
                        is CsvFormatException -> error.message.orEmpty()
                        else -> "No he podido leer el archivo. ${error.message.orEmpty()}".trim()
                    }
                )
            }
    }

    fun confirmImport() {
        val ready = _csvImport.value as? InventoryImport.Ready ?: return
        _csvImport.value = null
        viewModelScope.launch {
            runCatching { importer.apply(ready.plan) }.onFailure {
                _csvImport.value = InventoryImport.Failed("No se ha importado nada porque ha fallado el guardado. Inténtalo otra vez.")
            }
        }
    }

    fun dismissImport() { _csvImport.value = null }

    /** Se expone aparte para que el TextField no sufra saltos de cursor. */
    val searchQuery: StateFlow<String> = query.asStateFlow()

    fun onQueryChange(value: String) { query.value = value }

    fun openEditor(product: Product? = null) { editor.value = EditorState(isOpen = true, product = product) }

    fun closeEditor() { editor.value = EditorState() }

    /** Si el guardado falla, el diálogo sigue abierto con un aviso para que el usuario no pierda lo que escribió. */
    fun save(product: Product) = viewModelScope.launch {
        editor.update { it.copy(error = null) }
        runCatching { repository.save(product) }
            .onSuccess { closeEditor() }
            .onFailure { e ->
                Log.e(TAG, "No se pudo guardar ${product.name}", e)
                val message = if (e is SQLiteConstraintException) {
                    "Ya existe un producto llamado \"${product.name}\". Usa otro nombre o edita el que ya tienes."
                } else {
                    "No se ha podido guardar el producto. Inténtalo de nuevo."
                }
                editor.update { it.copy(error = message) }
            }
    }

    fun delete(product: Product) = viewModelScope.launch {
        runCatching { repository.delete(product) }
            .onSuccess {
                closeEditor()
                deleted.emit(product)
            }
            .onFailure { e ->
                Log.e(TAG, "No se pudo eliminar ${product.name}", e)
                editor.update { it.copy(error = "No se ha podido eliminar \"${product.name}\". Inténtalo de nuevo.") }
            }
    }

    /** Vuelve a guardar un producto recién eliminado (acción "Deshacer" del Snackbar). */
    fun undoDelete(product: Product) = viewModelScope.launch {
        runCatching { repository.restore(product) }
            .onFailure { e ->
                Log.e(TAG, "No se pudo recuperar ${product.name}", e)
                notice.value = "No se ha podido recuperar \"${product.name}\"."
            }
    }

    /** Vacía el inventario después de que el usuario lo confirme. */
    fun deleteAll() = viewModelScope.launch {
        runCatching { repository.deleteAll() }
            .onFailure { e ->
                Log.e(TAG, "No se pudo vaciar el inventario", e)
                notice.value = "No se ha podido eliminar el inventario. Inténtalo de nuevo."
            }
    }

    fun changeStock(product: Product, delta: Int) = viewModelScope.launch {
        runCatching { repository.save(product.copy(quantity = (product.quantity + delta).coerceAtLeast(0))) }
            .onFailure { e ->
                Log.e(TAG, "No se pudo cambiar el stock de ${product.name}", e)
                notice.value = "No se ha podido cambiar el stock de \"${product.name}\". Inténtalo de nuevo."
            }
    }

    /** La pantalla llama a esto cuando ya ha mostrado el aviso. */
    fun onNoticeShown() { notice.value = null }

    private companion object {
        const val TAG = "InventoryViewModel"
    }
}
