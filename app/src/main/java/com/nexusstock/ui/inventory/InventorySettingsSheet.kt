package com.nexusstock.ui.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Una opción de los ajustes del inventario. */
private data class SettingsOption(
    val icon: ImageVector,
    val title: String,
    val description: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/** Ajustes del inventario: importar, guardar y compartir en CSV, agrupados en un panel inferior. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventorySettingsSheet(
    hasProducts: Boolean,
    onImport: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val emptyHint = "El inventario está vacío"
    val options = listOf(
        SettingsOption(Icons.Outlined.UploadFile, "Importar desde CSV", "Añade o reemplaza productos desde un archivo", onClick = onImport),
        SettingsOption(
            Icons.Outlined.FileDownload, "Guardar como archivo CSV",
            if (hasProducts) "Elige carpeta: Descargas, Drive…" else emptyHint, hasProducts, onSave
        ),
        SettingsOption(
            Icons.Outlined.Share, "Compartir CSV",
            if (hasProducts) "Correo, WhatsApp, Drive…" else emptyHint, hasProducts, onShare
        )
    )
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                "Ajustes del inventario",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            options.forEach { option ->
                val alpha = if (option.enabled) 1f else 0.4f
                ListItem(
                    headlineContent = { Text(option.title) },
                    supportingContent = { Text(option.description) },
                    leadingContent = { Icon(option.icon, contentDescription = null) },
                    colors = ListItemDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        headlineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                        supportingColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                        leadingIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                    ),
                    modifier = Modifier.clickable(enabled = option.enabled) {
                        onDismiss()
                        option.onClick()
                    }
                )
            }
        }
    }
}
