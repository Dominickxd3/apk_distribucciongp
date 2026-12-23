package com.grupopecuario.gpscamiones

import android.content.Context
import android.util.Log
import com.grupopecuario.gpscamiones.ui.gp.InfoDispositivo
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

/**
 * Envía a la web el estado técnico del celular (batería, permisos, conexión, versión).
 *
 * Usa su propia petición y no [GPSSyncClient.enviar]: una web que todavía no tiene esta ruta
 * responde 401, y el envío normal lo tomaría como sesión rechazada y detendría las posiciones.
 * Aquí un fallo solo se anota en el log y se reintenta más tarde.
 */
object DiagnosticoEquipo {
    private const val CADA_MS = 5L * 60_000
    private const val TRAS_FALLO_MS = 30L * 60_000

    /** Una posición más antigua ya no describe la precisión actual del GPS. */
    private const val PRECISION_VIGENTE_MS = 10L * 60_000

    private val proximoEnvio = AtomicLong(0)

    /** Llamar en hilo de fondo, después de subir las posiciones. */
    fun enviarSiToca(context: Context, url: String, token: String, pendientes: Int) {
        val ahora = System.currentTimeMillis()
        val previsto = proximoEnvio.get()
        if (ahora < previsto || !proximoEnvio.compareAndSet(previsto, ahora + TRAS_FALLO_MS)) return
        try {
            val datos = campos(InfoDispositivo.leer(context), pendientes, ahora)
            val codigo = publicar(url, token, JSONObject(datos).toString())
            if (codigo in 200..299) proximoEnvio.set(ahora + CADA_MS)
            else Log.i("GPSCamiones", "La web no recibió el diagnóstico del equipo (HTTP $codigo)")
        } catch (error: Exception) {
            Log.i("GPSCamiones", "No se pudo enviar el diagnóstico del equipo", error)
        }
    }

    /** Lo que no se pudo leer no se envía: la web lo muestra como «No disponible». */
    internal fun campos(info: InfoDispositivo, pendientes: Int, ahora: Long): Map<String, Any> {
        val precision = info.ultimaPrecisionM?.takeIf {
            it in 0.0..10_000.0 && ahora - (info.ultimaUbicacionMs ?: 0) < PRECISION_VIGENTE_MS
        }
        return buildMap {
            put("timestamp", ahora)
            info.bateriaPct?.let {
                put("batteryPercent", it.coerceIn(0, 100))
                put("charging", info.cargando)
            }
            put("powerSaveMode", info.ahorroEnergia)
            put("batteryUnrestricted", info.sinRestriccionBateria)
            put("gpsServiceRunning", info.servicioGps)
            put("locationEnabled", info.ubicacionHabilitada)
            put("preciseLocationGranted", info.ubicacionPrecisa)
            put("backgroundLocationGranted", info.ubicacionSegundoPlano)
            precision?.let { put("accuracyMeters", it) }
            when (info.conexionActiva) {
                "WiFi" -> put("connection", "WIFI")
                "Datos móviles" -> put("connection", "DATOS_MOVILES")
                "Cable", "Otra" -> put("connection", "OTRA")
            }
            put("pendingPositions", pendientes)
            info.almacenamientoLibre?.let { put("storageFreeBytes", it) }
            info.almacenamientoTotal?.let { put("storageTotalBytes", it) }
            put("appVersionName", BuildConfig.VERSION_NAME)
            put("appVersionCode", BuildConfig.VERSION_CODE)
        }
    }

    private fun publicar(url: String, token: String, cuerpo: String): Int {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5_000
            readTimeout = 5_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(cuerpo) }
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}
