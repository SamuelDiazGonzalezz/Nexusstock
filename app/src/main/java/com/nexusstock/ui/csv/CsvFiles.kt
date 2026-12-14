package com.nexusstock.ui.csv

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Archivo CSV elegido por el usuario: nombre visible y contenido. */
data class CsvFile(val name: String, val text: String)

/** Acceso a archivos CSV con el selector de Android (Storage Access Framework, sin permisos). */
object CsvFiles {

    /** Tipos que ofrece el selector: los gestores de archivos no se ponen de acuerdo con el CSV. */
    val MIME_TYPES = arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream")

    /** Límite para no cargar en memoria un archivo que claramente no es un inventario. */
    private const val MAX_BYTES = 2 * 1024 * 1024

    suspend fun read(context: Context, uri: Uri): CsvFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "archivo.csv"
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val data = input.readNBytesCompat(MAX_BYTES + 1)
            require(data.size <= MAX_BYTES) { "El archivo es demasiado grande (máximo 2 MB)." }
            data
        } ?: error("No se ha podido abrir el archivo.")
        CsvFile(name, bytes.toString(Charsets.UTF_8))
    }

    /** readNBytes solo existe desde Android 13; esto funciona en todas las versiones. */
    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
