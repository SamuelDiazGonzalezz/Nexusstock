package com.nexusstock.ui.csv

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.nexusstock.data.csv.CsvExport
import kotlinx.coroutines.launch

/** Lo que se puede hacer con un CSV exportado: guardarlo como archivo o mandarlo con el menú de compartir. */
class CsvExportActions internal constructor(
    val save: (CsvExport) -> Unit,
    val share: (CsvExport) -> Unit
)

/** Prepara las dos acciones de exportar para usarlas desde cualquier pantalla. */
@Composable
fun rememberCsvExportActions(): CsvExportActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // CSV que espera a que el usuario elija dónde guardarlo en el selector de Android.
    val pending = remember { mutableStateOf<CsvExport?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val export = pending.value
        pending.value = null
        if (uri != null && export != null) {
            scope.launch {
                val saved = runCatching { CsvFiles.save(context, uri, export) }.isSuccess
                Toast.makeText(
                    context,
                    if (saved) "Guardado ${export.fileName}" else "No se ha podido guardar el archivo",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    return remember(saveLauncher) {
        CsvExportActions(
            save = { export ->
                pending.value = export
                saveLauncher.launch(export.fileName)
            },
            share = { export -> scope.launch { runCatching { CsvFiles.share(context, export) } } }
        )
    }
}
