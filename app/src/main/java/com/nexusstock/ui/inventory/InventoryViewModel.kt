package com.nexusstock.ui.inventory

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InventoryUiState(
    val products: List<Product> = emptyList(),
    val categories: List<String> = emptyList(),
    val editing: Product? = null,
    val isEditorOpen: Boolean = false,
    /** Productos del inventario completo, sin el filtro de búsqueda. */
    val totalCount: Int = 0
)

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
    private val importer: CsvImporter
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val editor = MutableStateFlow<Pair<Boolean, Product?>>(false to null)

    val uiState: StateFlow<InventoryUiState> =
        combine(
            repository.observeProducts(),
            repository.observeCategories(),
            query,
            editor
        ) { products, categories, q, (open, editing) ->
            InventoryUiState(
                products = if (q.isBlank()) products else products.filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.categories.any { category -> category.contains(q, ignoreCase = true) }
                },
                categories = categories,
                totalCount = products.size,
                editing = editing,
                isEditorOpen = open
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryUiState())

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

    fun openEditor(product: Product? = null) { editor.value = true to product }

    fun closeEditor() { editor.value = false to null }

    fun save(product: Product) = viewModelScope.launch {
        runCatching { repository.save(product) }
        closeEditor()
    }

    fun delete(product: Product) = viewModelScope.launch {
        repository.delete(product)
        closeEditor()
    }

    /** Vacía el inventario después de que el usuario lo confirme. */
    fun deleteAll() = viewModelScope.launch {
        runCatching { repository.deleteAll() }
    }

    fun changeStock(product: Product, delta: Int) = viewModelScope.launch {
        repository.save(product.copy(quantity = (product.quantity + delta).coerceAtLeast(0)))
    }
}
