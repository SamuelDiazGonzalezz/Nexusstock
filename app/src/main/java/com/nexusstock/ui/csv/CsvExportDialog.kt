package com.nexusstock.ui.csv

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.nexusstock.data.csv.CsvExport
import kotlinx.coroutines.launch

/**
 * Pregunta qué hacer con el CSV exportado: guardarlo como archivo en el móvil
 * (selector de Android, Descargas, Drive…) o mandarlo con el menú de compartir.
 */
@Composable
fun CsvExportDialog(export: CsvExport, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) {
            onDone()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val saved = runCatching { CsvFiles.save(context, uri, export) }.isSuccess
            Toast.makeText(
                context,
                if (saved) "Guardado ${export.fileName}" else "No se ha podido guardar el archivo",
                Toast.LENGTH_SHORT
            ).show()
            onDone()
        }
    }

    AlertDialog(
        onDismissRequest = onDone,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text("Exportar inventario") },
        text = {
            Text("${export.fileName} · ${export.productCount} ${if (export.productCount == 1) "producto" else "productos"}")
        },
        confirmButton = {
            TextButton(onClick = { saveCsv.launch(export.fileName) }) { Text("Guardar archivo") }
        },
        dismissButton = {
            TextButton(onClick = {
                scope.launch {
                    runCatching { CsvFiles.share(context, export) }
                    onDone()
                }
            }) { Text("Compartir") }
        }
    )
}
