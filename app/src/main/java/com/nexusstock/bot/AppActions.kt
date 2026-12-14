package com.nexusstock.bot

import com.nexusstock.data.csv.ImportPlan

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

    /** CSV leído y pendiente de confirmar, o null si no hay ninguna importación pendiente. Solo mira, no cambia nada. */
    fun pendingImport(): ImportPlan?

    /** Nexus ha respondido sobre la importación pendiente: sus botones siguen en pantalla tras esta respuesta. */
    fun keepPendingImport()

    /** Sustituye la importación pendiente (p. ej. tras quitar un producto o cambiar una cantidad). */
    fun updatePendingImport(plan: ImportPlan)

    /** Guarda la importación pendiente. Devuelve cuántos productos se han guardado, o null si no había ninguna. */
    suspend fun confirmPendingImport(): Int?

    /** Descarta la importación pendiente. Devuelve false si no había ninguna. */
    fun cancelPendingImport(): Boolean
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
    override fun pendingImport(): ImportPlan? = target?.pendingImport()
    override fun keepPendingImport() { target?.keepPendingImport() }
    override fun updatePendingImport(plan: ImportPlan) { target?.updatePendingImport(plan) }
    override suspend fun confirmPendingImport(): Int? = target?.confirmPendingImport()
    override fun cancelPendingImport(): Boolean = target?.cancelPendingImport() ?: false
}
