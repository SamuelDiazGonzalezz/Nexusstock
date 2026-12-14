package com.nexusstock.ui.inventory

import androidx.lifecycle.SavedStateHandle
import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.InventoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    val notice: String? = null
)

/** Estado del diálogo de edición. */
private data class EditorState(val isOpen: Boolean = false, val product: Product? = null, val error: String? = null)

/** Argumento de navegación con el id del producto cuyo editor se abre al entrar en Inventario. */
const val PRODUCT_ID_ARG = "productId"
const val NO_PRODUCT = -1L

class InventoryViewModel(
    private val repository: InventoryRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val editor = MutableStateFlow(EditorState())
    private val notice = MutableStateFlow<String?>(null)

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
            .onSuccess { closeEditor() }
            .onFailure { e ->
                Log.e(TAG, "No se pudo eliminar ${product.name}", e)
                editor.update { it.copy(error = "No se ha podido eliminar \"${product.name}\". Inténtalo de nuevo.") }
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
