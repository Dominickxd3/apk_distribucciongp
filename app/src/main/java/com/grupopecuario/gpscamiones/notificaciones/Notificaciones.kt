package com.grupopecuario.gpscamiones.notificaciones

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Aviso general para el conductor (no es una alerta de parada). */
data class Notificacion(
    val id: String,
    val titulo: String,
    val detalle: String,
    val fechaMs: Long,
    val leida: Boolean
)

/**
 * Bandeja de notificaciones de la campana de Inicio: avisos de Distribución
 * (camión asignado, ruta nueva, etc.). Se guarda en el celular; conserva las
 * últimas [MAXIMO]. Las alertas de paradas siguen en la pestaña Alertas.
 */
object Notificaciones {

    private const val PREFS = "gp_notificaciones"
    private const val KEY_LISTA = "lista"
    private const val MAXIMO = 50

    @Synchronized
    fun agregar(context: Context, titulo: String, detalle: String) {
        val nueva = Notificacion(UUID.randomUUID().toString(), titulo, detalle, System.currentTimeMillis(), leida = false)
        guardar(context, (listOf(nueva) + lista(context)).take(MAXIMO))
    }

    /** Más recientes primero. */
    @Synchronized
    fun lista(context: Context): List<Notificacion> {
        val texto = prefs(context).getString(KEY_LISTA, null) ?: return emptyList()
        return try {
            val arr = JSONArray(texto)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Notificacion(
                    id = o.optString("id"),
                    titulo = o.optString("titulo"),
                    detalle = o.optString("detalle"),
                    fechaMs = o.optLong("fechaMs"),
                    leida = o.optBoolean("leida")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun sinLeer(context: Context): Int = lista(context).count { !it.leida }

    @Synchronized
    fun marcarLeidas(context: Context) {
        val actual = lista(context)
        if (actual.any { !it.leida }) guardar(context, actual.map { it.copy(leida = true) })
    }

    private fun guardar(context: Context, items: List<Notificacion>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("titulo", it.titulo); put("detalle", it.detalle)
                put("fechaMs", it.fechaMs); put("leida", it.leida)
            })
        }
        prefs(context).edit().putString(KEY_LISTA, arr.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
