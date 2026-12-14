package com.nexusstock.ui.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexusstock.data.model.Product

@Composable
fun ProductEditorDialog(
    product: Product?,
    availableCategories: List<String>,
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit,
    onDelete: (Product) -> Unit,
    errorMessage: String? = null,
    onOpenInChat: (Product) -> Unit = {}
) {
    var name by remember { mutableStateOf(product?.name.orEmpty()) }
    var nameTouched by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf(product?.categories.orEmpty()) }
    var quantity by remember { mutableStateOf(product?.quantity?.toString() ?: "0") }
    var minStock by remember { mutableStateOf(product?.minStock?.toString() ?: "0") }
    var price by remember { mutableStateOf(product?.price?.toString() ?: "0") }
    var confirmingDelete by remember { mutableStateOf(false) }

    if (confirmingDelete && product != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("¿Eliminar producto?") },
            text = { Text("Se eliminará «${product.name}» del inventario.") },
            confirmButton = {
                TextButton(onClick = { onDelete(product) }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text("Cancelar") }
            }
        )
        return
    }

    // Se valida mientras se escribe para explicar el problema antes de pulsar Guardar.
    val quantityError = wholeNumberError(quantity)
    val minStockError = wholeNumberError(minStock)
    val priceError = priceError(price)
    val isValid = name.isNotBlank() && quantityError == null && minStockError == null && priceError == null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (product == null) "Nuevo producto" else "Editar producto", Modifier.weight(1f))
                if (product != null) {
                    TextButton(onClick = { onOpenInChat(product) }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, Modifier.size(18.dp))
                        Text("Nexus", Modifier.padding(start = 6.dp))
                    }
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                // El aviso del nombre solo aparece si el usuario lo ha borrado, no al abrir un producto nuevo.
                val showNameError = nameTouched && name.isBlank()
                OutlinedTextField(
                    name, { name = it; nameTouched = true },
                    label = { Text("Nombre") },
                    singleLine = true,
                    isError = showNameError,
                    supportingText = if (showNameError) { { Text("Escribe el nombre del producto") } } else null,
                    modifier = Modifier.fillMaxWidth()
                )
                CategorySelector(
                    available = availableCategories,
                    selected = categories,
                    onSelectedChange = { categories = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Cantidad", quantity, { quantity = it }, Modifier.weight(1f), error = quantityError)
                    NumberField(
                        "Mínimo",
                        minStock,
                        { minStock = it },
                        Modifier.weight(1f),
                        error = minStockError,
                        supportingText = "0 = sin aviso"
                    )
                }
                NumberField("Precio (€)", price, { price = it }, Modifier.fillMaxWidth(), decimal = true, error = priceError)
                if (errorMessage != null) {
                    Text(
                        errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = isValid,
                onClick = {
                    onSave(
                        (product ?: Product(name = "")).copy(
                            name = name.trim(),
                            categories = categories,
                            quantity = quantity.trim().toInt(),
                            minStock = minStock.trim().toInt(),
                            price = price.trim().replace(',', '.').toDouble()
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (product != null) {
                    TextButton(onClick = { confirmingDelete = true }) {
                        Text("Eliminar", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier,
    decimal: Boolean = false,
    error: String? = null,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        // El error manda; si no hay, se muestra la ayuda (p. ej. "0 = sin aviso").
        supportingText = (error ?: supportingText)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier
    )
}

/** Mensaje para el usuario si [value] no es un número entero de 0 en adelante; null si es válido. */
private fun wholeNumberError(value: String): String? {
    val number = value.trim().toIntOrNull()
    return when {
        value.isBlank() -> "Escribe un número"
        number == null -> "Solo números enteros, sin decimales"
        number < 0 -> "No puede ser negativo"
        else -> null
    }
}

/** Mensaje para el usuario si [value] no es un precio válido; null si es válido. */
private fun priceError(value: String): String? {
    val number = value.trim().replace(',', '.').toDoubleOrNull()
    return when {
        value.isBlank() -> "Escribe un precio (puede ser 0)"
        number == null -> "Escribe solo el número, por ejemplo 2,50"
        number < 0 -> "No puede ser negativo"
        else -> null
    }
}
