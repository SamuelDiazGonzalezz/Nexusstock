package com.nexusstock.ui.inventory

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexusstock.data.model.Product
import com.nexusstock.ui.AppViewModelProvider
import com.nexusstock.ui.components.NexusCard
import com.nexusstock.ui.csv.CsvFiles
import com.nexusstock.ui.csv.rememberCsvExportActions
import com.nexusstock.ui.theme.NexusWarning
import kotlinx.coroutines.launch

@Composable
fun InventoryScreen(viewModel: InventoryViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val export by viewModel.export.collectAsStateWithLifecycle()
    val csvImport by viewModel.csvImport.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.onCsvSelected(runCatching { CsvFiles.read(context, uri) }) }
    }

    var showSettings by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    if (showSettings) {
        val hasProducts = state.totalCount > 0
        InventorySettingsSheet(
            hasProducts = hasProducts,
            onImport = { pickCsv.launch(CsvFiles.MIME_TYPES) },
            onSave = { viewModel.exportCsv(ExportTarget.SAVE) },
            onShare = { viewModel.exportCsv(ExportTarget.SHARE) },
            onDeleteAll = { confirmDeleteAll = true },
            onDismiss = { showSettings = false }
        )
    }
    if (confirmDeleteAll) {
        DeleteAllDialog(
            productCount = state.totalCount,
            onConfirm = {
                confirmDeleteAll = false
                viewModel.deleteAll()
            },
            onDismiss = { confirmDeleteAll = false }
        )
    }

    val exportActions = rememberCsvExportActions()
    LaunchedEffect(export) {
        export?.let {
            when (it.target) {
                ExportTarget.SAVE -> exportActions.save(it.csv)
                ExportTarget.SHARE -> exportActions.share(it.csv)
            }
            viewModel.onExportHandled()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Inventario", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Ajustes del inventario")
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                placeholder = { Text("Buscar producto o categoría") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )
            if (state.products.isEmpty()) {
                Text(
                    "No hay productos. Pulsa + o pídeselo a Nexus.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp)
                )
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                items(state.products, key = { it.id }) { product ->
                    ProductRow(
                        product = product,
                        onClick = { viewModel.openEditor(product) },
                        onIncrease = { viewModel.changeStock(product, 1) },
                        onDecrease = { viewModel.changeStock(product, -1) }
                    )
                }
            }
        }
        FloatingActionButton(
            onClick = { viewModel.openEditor() },
            containerColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        ) { Icon(Icons.Outlined.Add, contentDescription = "Añadir producto") }
    }

    if (state.isEditorOpen) {
        ProductEditorDialog(
            product = state.editing,
            availableCategories = state.categories,
            onDismiss = viewModel::closeEditor,
            onSave = { viewModel.save(it) },
            onDelete = { viewModel.delete(it) }
        )
    }

    csvImport?.let { ImportDialog(it, onConfirm = viewModel::confirmImport, onDismiss = viewModel::dismissImport) }
}

/** Confirmación antes de vaciar el inventario: no se puede deshacer. */
@Composable
private fun DeleteAllDialog(productCount: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text("¿Eliminar todo el inventario?") },
        text = {
            Text(
                "Se borrarán $productCount ${if (productCount == 1) "producto" else "productos"} y no se puede deshacer. " +
                    "Si quieres conservar una copia, guárdala antes como CSV desde los ajustes."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Eliminar todo", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ImportDialog(csvImport: InventoryImport, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val ready = csvImport as? InventoryImport.Ready
    var showRepeated by remember(csvImport) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text(if (ready != null) "Importar CSV" else "No se puede importar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    when (csvImport) {
                        is InventoryImport.Ready -> csvImport.plan.summary(csvImport.fileName).replace("**", "")
                        is InventoryImport.Failed -> csvImport.message
                    }
                )
                if (ready != null && ready.plan.toUpdate.isNotEmpty()) {
                    if (showRepeated) {
                        Text(ready.plan.repeatedSummary().replace("**", ""), Modifier.padding(top = 12.dp))
                    } else {
                        TextButton(onClick = { showRepeated = true }) {
                            Text("Ver cuáles se repiten (${ready.plan.toUpdate.size})")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (ready != null && ready.plan.hasChanges) {
                TextButton(onClick = onConfirm) { Text("Importar ${ready.plan.products.size}") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        },
        dismissButton = {
            if (ready != null && ready.plan.hasChanges) TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun ProductRow(product: Product, onClick: () -> Unit, onIncrease: () -> Unit, onDecrease: () -> Unit) {
    NexusCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    product.categoriesLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDecrease) { Icon(Icons.Outlined.Remove, contentDescription = "Restar") }
            Text(
                product.quantity.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = if (product.isLowStock) NexusWarning else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(44.dp)
            )
            IconButton(onClick = onIncrease) {
                Icon(Icons.Outlined.Add, contentDescription = "Sumar", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
