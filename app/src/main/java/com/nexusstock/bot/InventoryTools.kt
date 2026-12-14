package com.nexusstock.bot

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import com.nexusstock.data.model.Product
import com.nexusstock.data.repository.InventoryRepository
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Herramientas que el modelo puede invocar (tool calling).
 * El modelo decide qué función llamar; la app la ejecuta contra el repositorio y le devuelve el resultado.
 */
class InventoryTools(
    private val repository: InventoryRepository,
    private val actions: AppActions? = null
) {

    private companion object {
        const val TAG = "InventoryTools"
    }

    /** Definiciones en formato JSON Schema que se envían a Groq. */
    val definitions: JSONArray = JSONArray().apply {
        put(tool("listar_productos", "Devuelve todos los productos del inventario."))
        put(tool("resumen_inventario", "Totales: número de productos, unidades, valor y cuántos están bajo mínimos."))
        put(tool("stock_bajo", "Productos con stock mínimo mayor que 0 cuya cantidad es menor o igual a ese mínimo."))
        put(tool("buscar_productos", "Busca productos cuyo nombre contenga el texto.", required = listOf("consulta")) {
            put("consulta", prop("string", "Texto a buscar"))
        })
        put(tool("consultar_producto", "Devuelve los datos de un producto concreto.", required = listOf("nombre")) {
            put("nombre", prop("string", "Nombre del producto"))
        })
        put(tool(
            "ajustar_stock",
            "Suma o resta unidades a un producto. Cantidad positiva = entrada, negativa = salida. " +
                "Si el producto no existe y la cantidad es positiva, se crea.",
            required = listOf("nombre", "cantidad")
        ) {
            put("nombre", prop("string", "Nombre del producto"))
            put("cantidad", prop("integer", "Unidades a sumar (positivo) o restar (negativo)"))
        })
        put(tool(
            "guardar_producto",
            "Crea un producto o actualiza sus datos. Solo se modifican los campos indicados.",
            required = listOf("nombre")
        ) {
            put("nombre", prop("string", "Nombre del producto"))
            put("nuevo_nombre", prop("string", "Nuevo nombre, si se quiere renombrar"))
            put(
                "categorias",
                prop("array", "Lista completa de categorías del producto (sustituye a las anteriores)")
                    .put("items", JSONObject().put("type", "string"))
            )
            put("cantidad", prop("integer", "Cantidad exacta en stock"))
            put("stock_minimo", prop("integer", "Stock mínimo antes de avisar. 0 = el producto nunca avisa de stock bajo"))
            put("precio", prop("number", "Precio unitario en euros"))
        })
        put(tool("eliminar_producto", "Elimina un producto del inventario de forma permanente.", required = listOf("nombre")) {
            put("nombre", prop("string", "Nombre del producto"))
        })
        if (actions != null) {
            put(tool(
                "importar_csv",
                "Muestra al usuario el botón para elegir un archivo CSV NUEVO del móvil. No la uses si ya hay un CSV pendiente. " +
                    "Úsala cuando quiera importar, cargar o subir productos desde un archivo. " +
                    "Tú no puedes leer el archivo: la app lo abre, enseña un resumen y el usuario confirma."
            ))
            put(tool(
                "exportar_csv",
                "Genera un CSV con todo el inventario. La app muestra los botones Guardar archivo y Compartir."
            ))
            put(tool(
                "ver_repetidos",
                "Lista los productos del CSV pendiente de importar que ya existen en el inventario, " +
                    "con su cantidad antes y después de importar."
            ))
            put(tool("ver_importacion", "Lista todos los productos del CSV pendiente de importar con la cantidad que se guardará."))
            put(tool(
                "modificar_importacion",
                "Cambia el CSV pendiente antes de importarlo: quita productos o fija la cantidad con la que se importarán. " +
                    "Ejemplo: \"importa todo sin 5 tornillos\" = cantidad de tornillos del archivo menos 5. No guarda nada."
            ) {
                put(
                    "excluir",
                    prop("array", "Nombres de productos que no se deben importar").put("items", JSONObject().put("type", "string"))
                )
                put(
                    "cantidades",
                    prop("array", "Cantidad exacta con la que se importará cada producto").put(
                        "items", JSONObject()
                            .put("type", "object")
                            .put(
                                "properties", JSONObject()
                                    .put("nombre", prop("string", "Nombre del producto del archivo"))
                                    .put("cantidad", prop("integer", "Unidades que se guardarán"))
                            )
                            .put("required", JSONArray(listOf("nombre", "cantidad")))
                    )
                )
            })
            put(tool("confirmar_importacion", "Guarda en el inventario el CSV pendiente, con los cambios hechos. Úsala solo si el usuario quiere importar."))
            put(tool("cancelar_importacion", "Descarta el CSV pendiente sin guardar nada."))
        }
    }

    /** Estado de la app que el modelo necesita saber en cada mensaje (p. ej. un CSV pendiente de importar). */
    fun contextNote(): String? = actions?.pendingImport()?.let { plan ->
        "Ahora mismo hay un CSV leído y pendiente de importar. Si el usuario habla de importar, se refiere a este archivo:\n" +
            plan.details()
    }

    /** Ejecuta la herramienta [name] y devuelve el resultado como JSON (texto) para el modelo. */
    suspend fun execute(name: String, rawArguments: String): String {
        val args = runCatching { JSONObject(rawArguments.ifBlank { "{}" }) }.getOrElse { JSONObject() }
        val result = runCatching {
            when (name) {
                "listar_productos" -> ok("productos", repository.getAll().toJson())
                "resumen_inventario" -> summary()
                "stock_bajo" -> ok("productos", repository.getAll().filter { it.isLowStock }.toJson())
                "buscar_productos" -> ok("productos", repository.search(args.getString("consulta")).toJson())
                "consultar_producto" -> resolve(args.getString("nombre"))
                    ?.let { ok("producto", it.toJson()) } ?: notFound(args.getString("nombre"))
                "ajustar_stock" -> adjustStock(args.getString("nombre"), args.getInt("cantidad"))
                "guardar_producto" -> saveProduct(args)
                "eliminar_producto" -> resolve(args.getString("nombre"))?.let {
                    repository.delete(it)
                    ok("eliminado", it.name)
                } ?: notFound(args.getString("nombre"))
                "importar_csv" -> requireActions().let {
                    if (it.pendingImport() != null) {
                        // Con un CSV ya leído, "importa todo…" va sobre ese archivo, no sobre uno nuevo.
                        error(
                            "Ya hay un CSV pendiente de importar. Usa modificar_importacion y confirmar_importacion " +
                                "(o cancelar_importacion si el usuario quiere elegir otro archivo)."
                        )
                    } else {
                        it.requestCsvImport()
                        ok("accion", "La app muestra el botón «Elegir archivo CSV». Pide al usuario que lo pulse.")
                    }
                }
                "exportar_csv" -> requireActions().exportCsv()?.let {
                    ok("archivo", it.fileName)
                        .put("productos", it.productCount)
                        .put("accion", "La app muestra los botones «Guardar archivo» y «Compartir».")
                } ?: error("El inventario está vacío, no hay nada que exportar.")
                "ver_repetidos" -> requireActions().pendingImport()?.let {
                    actions?.keepPendingImport()
                    ok("repetidos", it.repeatedSummary())
                }
                    ?: noPendingImport()
                "ver_importacion" -> requireActions().pendingImport()?.let {
                    actions?.keepPendingImport()
                    ok("importacion", it.details())
                }
                    ?: noPendingImport()
                "modificar_importacion" -> editImport(args)
                "confirmar_importacion" -> requireActions().confirmPendingImport()?.let { ok("importados", it) }
                    ?: noPendingImport()
                "cancelar_importacion" -> if (requireActions().cancelPendingImport()) ok("cancelada", true) else noPendingImport()
                else -> error("Herramienta desconocida: $name")
            }
        }.getOrElse { error(it.toToolMessage(name)) }
        return result.toString()
    }

    /** Aplica los cambios a la importación pendiente. Si un nombre falla no se cambia nada. */
    private fun editImport(args: JSONObject): JSONObject {
        val actions = requireActions()
        var plan = actions.pendingImport() ?: return noPendingImport()
        try {
            args.optJSONArray("excluir")?.let { names ->
                for (i in 0 until names.length()) plan = plan.exclude(names.getString(i))
            }
            args.optJSONArray("cantidades")?.let { items ->
                for (i in 0 until items.length()) {
                    val item = items.getJSONObject(i)
                    plan = plan.withQuantity(item.getString("nombre"), item.getInt("cantidad"))
                }
            }
        } catch (e: IllegalArgumentException) {
            return error(e.message ?: "No se ha podido cambiar la importación")
        }
        actions.updatePendingImport(plan)
        return ok("importacion", plan.details())
    }

    private fun noPendingImport() = error("No hay ninguna importación pendiente. Primero hay que elegir un archivo CSV.")

    private fun requireActions() = actions ?: throw ToolNoticeException("Esta acción no está disponible aquí.")

    private suspend fun saveProduct(args: JSONObject): JSONObject {
        val name = args.getString("nombre").trim()
        // Para crear/editar solo se acepta coincidencia exacta, así nunca se sobrescribe otro producto.
        val base = repository.getAll().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Product(name = name)
        val updated = base.copy(
            name = args.optString("nuevo_nombre").ifBlank { base.name },
            categories = args.optJSONArray("categorias")
                ?.let { array -> List(array.length()) { array.getString(it) } }
                ?: base.categories,
            quantity = if (args.has("cantidad")) args.getInt("cantidad").coerceAtLeast(0) else base.quantity,
            minStock = if (args.has("stock_minimo")) args.getInt("stock_minimo").coerceAtLeast(0) else base.minStock,
            price = if (args.has("precio")) args.getDouble("precio").coerceAtLeast(0.0) else base.price
        )
        repository.save(updated)
        return ok("producto", (resolve(updated.name) ?: updated).toJson())
    }

    private suspend fun adjustStock(name: String, delta: Int): JSONObject {
        val product = resolve(name)
        if (product == null && delta <= 0) return notFound(name)
        val updated = repository.adjustStock(product?.name ?: name.trim(), delta) ?: return notFound(name)
        return ok("producto", updated.toJson())
    }

    /**
     * Busca un producto por nombre exacto. Si solo hay productos parecidos (uno o varios)
     * lanza un error para que el modelo pregunte al usuario en vez de actuar (issue #3).
     */
    private suspend fun resolve(name: String): Product? {
        val query = name.trim()
        repository.getAll().firstOrNull { it.name.equals(query, ignoreCase = true) }?.let { return it }
        val matches = repository.search(query)
        if (matches.size > 1) {
            throw ToolNoticeException("Hay varios productos que coinciden con \"$query\": ${matches.joinToString { it.name }}. Hay que preguntar cuál.")
        }
        matches.singleOrNull()?.let {
            throw ToolNoticeException("No hay ningún producto llamado \"$query\"; el más parecido es \"${it.name}\". Hay que preguntar si se refiere a ese.")
        }
        return null
    }

    private suspend fun summary(): JSONObject {
        val all = repository.getAll()
        return JSONObject()
            .put("ok", true)
            .put("productos", all.size)
            .put("unidades", all.sumOf { it.quantity })
            .put("valor_eur", all.sumOf { it.quantity * it.price })
            .put("bajo_minimos", all.count { it.isLowStock })
    }

    private fun Product.toJson() = JSONObject()
        .put("nombre", name)
        .put("categorias", JSONArray(categories))
        .put("cantidad", quantity)
        .put("stock_minimo", minStock)
        .put("precio", price)
        .put("bajo_minimos", isLowStock)

    private fun List<Product>.toJson() = JSONArray().also { array -> forEach { array.put(it.toJson()) } }

    private fun ok(key: String, value: Any) = JSONObject().put("ok", true).put(key, value)
    private fun notFound(name: String) = error("No existe ningún producto llamado \"$name\"")
    private fun error(message: String) = JSONObject().put("ok", false).put("error", message)

    /**
     * El modelo suele repetir al usuario el texto de error que recibe, así que se le pasa
     * una explicación sencilla en vez del mensaje técnico (que va al Log).
     */
    private fun Throwable.toToolMessage(tool: String): String {
        Log.w(TAG, "Fallo al ejecutar $tool", this)
        return when (this) {
            is ToolNoticeException -> message.orEmpty()
            is SQLiteConstraintException -> "Ya existe otro producto con ese nombre. Hay que elegir un nombre distinto."
            is JSONException -> "Faltan datos para hacer la operación (por ejemplo, el nombre o la cantidad)."
            else -> "No se ha podido completar la operación por un problema inesperado."
        }
    }

    /** Aviso ya redactado para el usuario (nombre ambiguo, producto parecido…): llega al modelo tal cual. */
    private class ToolNoticeException(message: String) : IllegalStateException(message)

    private fun prop(type: String, description: String) = JSONObject().put("type", type).put("description", description)

    private fun tool(
        name: String,
        description: String,
        required: List<String> = emptyList(),
        properties: JSONObject.() -> Unit = {}
    ) = JSONObject()
        .put("type", "function")
        .put(
            "function", JSONObject()
                .put("name", name)
                .put("description", description)
                .put(
                    "parameters", JSONObject()
                        .put("type", "object")
                        .put("properties", JSONObject().apply(properties))
                        .put("required", JSONArray(required))
                )
        )
}
