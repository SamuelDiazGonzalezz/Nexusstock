package com.nexusstock.bot

/**
 * Acciones de la app que Nexus puede pedir y que no son datos del inventario:
 * importar y exportar en CSV necesitan la pantalla (selector de archivos, guardar, compartir).
 * Las usan tanto el motor de reglas (frases fijas, sin conexión) como Groq (tool calling).
 */
interface AppActions {
    /** Muestra el botón para elegir el CSV que se quiere importar. */
    fun requestCsvImport()

    /** Genera el CSV y la pantalla ofrece guardarlo o compartirlo. Devuelve el nombre y nº de productos, o null si está vacío. */
    suspend fun exportCsv(): ExportedCsv?

    /** Productos del CSV pendiente de importar que ya existen, o null si no hay ninguna importación pendiente. */
    fun repeatedInPendingImport(): String?
}

data class ExportedCsv(val fileName: String, val productCount: Int)

/**
 * Patrón Proxy: el bot se crea una vez en el AppContainer, pero quien sabe ejecutar las acciones
 * es el ChatViewModel, que se crea después. El ViewModel se engancha aquí al crearse y se suelta al destruirse.
 */
class AppActionsBridge : AppActions {
    @Volatile var target: AppActions? = null

    override fun requestCsvImport() { target?.requestCsvImport() }
    override suspend fun exportCsv(): ExportedCsv? = target?.exportCsv()
    override fun repeatedInPendingImport(): String? = target?.repeatedInPendingImport()
}
