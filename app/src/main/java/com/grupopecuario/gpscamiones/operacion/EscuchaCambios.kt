package com.grupopecuario.gpscamiones.operacion

import android.content.Context
import android.util.Log
import com.grupopecuario.gpscamiones.config.ConfigManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Tiempo real: deja una consulta abierta que la web responde en cuanto alguien cambia los
 * pedidos, el camión o las geocercas. Escucha mientras la app está en pantalla o el GPS está
 * activo; las consultas periódicas siguen como respaldo.
 */
object EscuchaCambios {
    private const val TAG = "GPSCamiones"
    private val motivos = mutableSetOf<String>()
    private var hilo: Thread? = null
    @Volatile private var conexion: HttpURLConnection? = null

    @Synchronized
    fun iniciar(context: Context, motivo: String) {
        motivos.add(motivo)
        if (hilo != null) return
        val app = context.applicationContext
        hilo = Thread({ escuchar(app) }, "escucha-cambios").apply { isDaemon = true; start() }
    }

    @Synchronized
    fun detener(motivo: String) {
        motivos.remove(motivo)
        if (motivos.isNotEmpty()) return
        hilo?.interrupt()
        hilo = null
        // Cerrar la conexión puede tocar la red: nunca en el hilo de la pantalla
        conexion?.let { c -> Thread { runCatching { c.disconnect() } }.start() }
    }

    @Synchronized
    private fun vigente() = hilo === Thread.currentThread()

    /** Espera antes de reintentar; un servidor sin esta función (404) se vuelve a probar cada 5 minutos. */
    fun pausaMs(codigo: Int, fallos: Int): Long = when {
        codigo == 404 -> 300_000L
        codigo == 401 || codigo == 403 -> 60_000L
        else -> (3_000L shl fallos.coerceIn(0, 4)).coerceAtMost(45_000L)
    }

    private fun escuchar(app: Context) {
        val operacion = OperacionRepository.getInstance(app)
        var cursor = ""
        var fallos = 0
        try {
            while (vigente()) {
                val token = operacion.tokenVigente()
                if (token == null || !OperacionRepository.hayInternet(app)) { Thread.sleep(5_000); continue }
                var codigo = 0
                try {
                    val r = consultar(app, token, cursor) { codigo = it }
                    if (r != null) {
                        fallos = 0
                        val primera = cursor.isEmpty()
                        // Si falla la lectura no se avanza el cursor: la siguiente vuelta lo intenta otra vez
                        if (!(primera || r.optBoolean("actualizar")) || operacion.refrescar()) { cursor = r.getString("cursor"); continue }
                    }
                } catch (e: Exception) {
                    if (!vigente()) return
                    Log.d(TAG, "Escucha de cambios interrumpida: ${e.javaClass.simpleName}")
                }
                Thread.sleep(pausaMs(codigo, fallos++))
            }
        } catch (_: InterruptedException) {
            // Se dejó de escuchar
        }
    }

    private fun consultar(app: Context, token: String, cursor: String, alResponder: (Int) -> Unit): JSONObject? {
        val config = ConfigManager.getInstance(app)
        val url = OperacionRepository.urlBase(config) + "/api/mobile/device/changes?deviceId=" + URLEncoder.encode(config.androidId, "UTF-8") +
            if (cursor.isEmpty()) "" else "&since=" + URLEncoder.encode(cursor, "UTF-8")
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            // La web responde como máximo a los 50 s
            readTimeout = 65_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-Device-Id", config.androidId)
        }
        conexion = c
        return try {
            alResponder(c.responseCode)
            if (c.responseCode in 200..299) JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }) else null
        } finally {
            conexion = null
            c.disconnect()
        }
    }
}
