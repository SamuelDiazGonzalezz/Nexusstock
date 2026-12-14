package com.nexusstock.ui.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * Desplegable de categorías: permite seleccionar varias, buscarlas escribiendo
 * y añadir una nueva si no existe. Las elegidas se muestran como chips que se pueden quitar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategorySelector(
    available: List<String>,
    selected: List<String>,
    onSelectedChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // Al cerrar el desplegable también se cierra el teclado y el campo pierde el foco.
    // Se hace en el fotograma siguiente: si la lista se cierra tocando el propio campo,
    // ese toque le devuelve el foco y volvería a abrir el teclado.
    var closeRequests by remember { mutableIntStateOf(0) }
    LaunchedEffect(closeRequests) {
        if (closeRequests > 0) {
            withFrameNanos { }
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }

    fun setExpanded(value: Boolean) {
        expanded = value
        if (!value) closeRequests++
    }

    // Las elegidas que aún no están guardadas también aparecen en la lista.
    val all = available + selected
    val options = CategorySelection.filter(all, query)
    val candidate = CategorySelection.newCandidate(all, query)

    fun addCandidate() {
        candidate?.let { onSelectedChange(selected + it) }
        query = ""
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { setExpanded(it) }) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    expanded = true
                },
                label = { Text("Categorías") },
                placeholder = { Text("Buscar o añadir categoría") },
                supportingText = {
                    Text(
                        if (selected.isEmpty()) "Sin categoría. Puedes elegir varias."
                        else "${selected.size} seleccionada${if (selected.size == 1) "" else "s"}"
                    )
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { addCandidate() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
            )
            ExposedDropdownMenu(
                expanded = expanded && (options.isNotEmpty() || candidate != null),
                onDismissRequest = { setExpanded(false) }
            ) {
                candidate?.let { name ->
                    DropdownMenuItem(
                        text = { Text("Añadir «$name»") },
                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                        onClick = { addCandidate() },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
                options.forEach { option ->
                    val checked = CategorySelection.isSelected(selected, option)
                    DropdownMenuItem(
                        text = { Text(option) },
                        // La casilla es solo visual; el elemento entero es el que se marca.
                        leadingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
                        onClick = { onSelectedChange(CategorySelection.toggle(selected, option)) },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                        modifier = Modifier.semantics {
                            role = Role.Checkbox
                            toggleableState = ToggleableState(checked)
                        }
                    )
                }
            }
        }
        if (selected.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                selected.forEach { category ->
                    InputChip(
                        selected = true,
                        onClick = { onSelectedChange(CategorySelection.toggle(selected, category)) },
                        label = { Text(category) },
                        trailingIcon = {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Quitar",
                                modifier = Modifier.size(InputChipDefaults.AvatarSize)
                            )
                        }
                    )
                }
            }
        }
    }
}
