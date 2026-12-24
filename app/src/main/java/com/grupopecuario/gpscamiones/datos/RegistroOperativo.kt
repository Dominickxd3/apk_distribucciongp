package com.grupopecuario.gpscamiones.datos

import com.grupopecuario.gpscamiones.CambiosOperativos

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.grupopecuario.gpscamiones.GPSDatabaseHelper
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.despacho.AvanceDestino
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.ResultadoEntrega
import com.grupopecuario.gpscamiones.datos.EsquemaGpRutas.COLA
import com.grupopecuario.gpscamiones.datos.EsquemaGpRutas.ENTREGAS
import com.grupopecuario.gpscamiones.datos.EsquemaGpRutas.EVIDENCIAS
import com.grupopecuario.gpscamiones.datos.EsquemaGpRutas.PARADAS
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

enum class MotivoParada(val etiqueta: String) {
    TRAFICO_VEHICULAR("Tráfico vehicular"),
    FALLA_MECANICA("Falla mecánica"),
    OTRO("Otro motivo");

    companion object {
        fun desde(valor: String?): MotivoParada? = entries.firstOrNull { it.name == valor }
    }
}

enum class EstadoRespuesta(val etiqueta: String) {
    /** Parada sin alerta (menos de 10 minutos). */
    NO_REQUERIDA("No requerida"),
    PENDIENTE("Pendiente"),
    RESPONDIDA("Respondida"),
    /** Terminó la parada sin respuesta. Puede responderse después; queda el registro. */
    SIN_RESPUESTA("Sin respuesta");

    companion object {
        fun desde(valor: String?): EstadoRespuesta = entries.firstOrNull { it.name == valor } ?: NO_REQUERIDA
    }
}

data class ParadaRegistrada(
    val stopId: String,
    val inicioMs: Long,
    val finMs: Long?,
    val latitud: Double,
    val longitud: Double,
    val alertaMs: Long?,
    val respuestaMs: Long?,
    val motivo: MotivoParada?,
    val observacion: String?,
    val estado: EstadoRespuesta,
    val placa: String,
    val syncEstado: String
) {
    fun duracionSegundos(ahoraMs: Long = System.currentTimeMillis()): Long =
        ((finMs ?: ahoraMs) - inicioMs).coerceAtLeast(0) / 1000
}

/**
 * Posición GPS disponible al momento de un registro. Si no hay una lectura
 * reciente y confiable, [reciente] es false y NO se guardan coordenadas como si
 * fueran actuales: se registra expresamente la condición.
 */
data class PosicionDisponible(
    val latitud: Double,
    val longitud: Double,
    val precisionMetros: Double,
    val fechaGpsMs: Long,
    val antiguedadSegundos: Long,
    val reciente: Boolean
) {
    companion object {
        /** Una posición de más de 2 minutos o con precisión peor que 50 m no es "actual". */
        const val MAXIMA_ANTIGUEDAD_S = 120L
        const val MAXIMA_PRECISION_M = 50.0
    }
}

data class EvidenciaPorEnviar(val id: String, val entregaId: String, val tipo: String, val ruta: String)

data class EvidenciaRegistrada(
    val id: String,
    val tipo: TipoEvidencia,
    val rutaArchivo: String,
    val sha256: String,
    val capturadaMs: Long,
    val guia: String?
)

/** Entrega ya cerrada, para mostrar su resumen. */
data class EntregaRegistrada(
    val confirmadaMs: Long,
    val receptor: String?,
    val observaciones: String?,
    val rutaFirma: String?,
    val rutasFotos: List<String>,
    /** La web confirmó la entrega, y también cada foto y la firma. */
    val enviada: Boolean,
    val archivosEnviados: Boolean
)

enum class TipoEvidencia(val etiqueta: String) {
    FOTO_PRODUCTO("Fotografía del producto"),
    FOTO_GUIA("Fotografía de guía firmada"),
    FIRMA("Firma de conformidad");

    companion object {
        fun desde(valor: String?): TipoEvidencia = entries.firstOrNull { it.name == valor } ?: FOTO_PRODUCTO
    }
}

/**
 * Almacén local de GP Rutas: paradas, alertas, respuestas, llegadas, entregas,
 * evidencias y la cola de eventos para la web. Todo se guarda primero aquí; la
 * escritura nunca espera a la red.
 */
class RegistroOperativo private constructor(context: Context) {

    companion object {
        @Volatile
        private var instance: RegistroOperativo? = null

        fun getInstance(context: Context): RegistroOperativo =
            instance ?: synchronized(this) {
                instance ?: RegistroOperativo(context.applicationContext).also { instance = it }
            }

        fun sha256(archivo: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            archivo.inputStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    md.update(buffer, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private val appContext = context.applicationContext
    private val helper = GPSDatabaseHelper.getInstance(appContext)
    private val config = ConfigManager.getInstance(appContext)
    private val db get() = helper.writableDatabase

    private data class Contexto(val providerUnitId: Int, val placa: String, val deviceId: String)

    private fun contexto() = Contexto(
        providerUnitId = config.providerUnitId,
        placa = config.nombreDispositivo.trim().uppercase(),
        deviceId = config.androidId
    )

    // ------------------------------------------------------------------ Posición

    fun posicionDisponible(ahoraMs: Long = System.currentTimeMillis()): PosicionDisponible? {
        val u = helper.obtenerUltimaUbicacion() ?: return null
        return convertirPosicion(u, ahoraMs)
    }

    private fun convertirPosicion(u: com.grupopecuario.gpscamiones.UltimaUbicacion, ahoraMs: Long): PosicionDisponible {
        val antiguedad = ((ahoraMs - u.fechaGPS) / 1000).coerceAtLeast(0)
        return PosicionDisponible(
            latitud = u.latitud,
            longitud = u.longitud,
            precisionMetros = u.precision.toDouble(),
            fechaGpsMs = u.fechaGPS,
            antiguedadSegundos = antiguedad,
            reciente = !u.esSimulada &&
                antiguedad <= PosicionDisponible.MAXIMA_ANTIGUEDAD_S &&
                u.precision <= PosicionDisponible.MAXIMA_PRECISION_M
        )
    }

    private fun PosicionDisponible.referencia() = JSONObject().apply {
        put("latitude", latitud)
        put("longitude", longitud)
        put("accuracyMeters", precisionMetros)
        put("gpsTimestamp", fechaGpsMs)
        put("ageSeconds", antiguedadSegundos)
    }

    /** Coordenadas solo si son recientes; si no, se deja constancia en los datos. */
    private fun ponerPosicion(valores: ContentValues, datos: JSONObject, pos: PosicionDisponible?) {
        if (pos != null && pos.reciente) {
            valores.put("latitud", pos.latitud)
            valores.put("longitud", pos.longitud)
            valores.put("precision_m", pos.precisionMetros)
            valores.put("fecha_gps_ms", pos.fechaGpsMs)
            datos.put("locationStatus", "RECENT")
        } else {
            datos.put("locationStatus", if (pos == null) "NO_POSITION" else "NO_RECENT_POSITION")
            if (pos != null) {
                // Referencia de la última lectura conocida, marcada como antigua: no es la posición actual
                datos.put("lastKnown", JSONObject().apply {
                    put("latitude", pos.latitud)
                    put("longitude", pos.longitud)
                    put("accuracyMeters", pos.precisionMetros)
                    put("gpsTimestamp", pos.fechaGpsMs)
                    put("ageSeconds", pos.antiguedadSegundos)
                })
            }
        }
    }

    // ------------------------------------------------------------------ Cola de eventos

    fun agregarEvento(
        tipo: String,
        fechaMs: Long = System.currentTimeMillis(),
        stopId: String? = null,
        despachoId: String? = null,
        destinoId: String? = null,
        clienteId: String? = null,
        posicion: PosicionDisponible? = null,
        usarPosicion: Boolean = false,
        coordenadas: Triple<Double, Double, Double?>? = null,
        datos: JSONObject = JSONObject()
    ): String {
        val ctx = contexto()
        val id = UUID.randomUUID().toString()
        val v = ContentValues().apply {
            put("id", id)
            put("tipo", tipo)
            put("fecha_ms", fechaMs)
            put("stop_id", stopId)
            put("despacho_id", despachoId)
            put("destino_id", destinoId)
            put("cliente_id", clienteId)
            put("provider_unit_id", ctx.providerUnitId)
            put("placa", ctx.placa)
            put("device_id", ctx.deviceId)
        }
        if (coordenadas != null) {
            v.put("latitud", coordenadas.first)
            v.put("longitud", coordenadas.second)
            coordenadas.third?.let { v.put("precision_m", it) }
        } else if (usarPosicion) {
            ponerPosicion(v, datos, posicion)
        }
        v.put("datos_json", datos.toString())
        db.insertWithOnConflict(COLA, null, v, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
        CambiosOperativos.notificar()
        return id
    }

    /**
     * Registros que esperan conexión para enviarse. No cuenta los PENDIENTE_BACKEND:
     * esos no esperan internet sino una ruta que la web aún no publica (se conservan igual).
     */
    fun contarPendientesDeEnvio(): Int {
        val excluir = arrayOf(EsquemaGpRutas.SYNC_CONFIRMADO, EsquemaGpRutas.SYNC_PENDIENTE_BACKEND)
        return contar("SELECT COUNT(*) FROM $COLA WHERE sync_estado NOT IN (?, ?)", excluir) +
            contar("SELECT COUNT(*) FROM $EVIDENCIAS WHERE entrega_id IS NOT NULL AND sync_estado NOT IN (?, ?)",
                arrayOf(EsquemaGpRutas.SYNC_CONFIRMADO, EsquemaGpRutas.SYNC_SIN_ARCHIVO))
    }

    // ------------------------------------------------------------------ Paradas y alertas

    fun registrarInicioParada(stopId: String, inicioMs: Long, lat: Double, lon: Double, precision: Double, despachoId: String?) {
        val ctx = contexto()
        db.insertWithOnConflict(PARADAS, null, ContentValues().apply {
            put("stop_id", stopId)
            put("inicio_ms", inicioMs)
            put("latitud", lat)
            put("longitud", lon)
            put("precision_m", precision)
            put("estado_respuesta", EstadoRespuesta.NO_REQUERIDA.name)
            put("provider_unit_id", ctx.providerUnitId)
            put("placa", ctx.placa)
            put("device_id", ctx.deviceId)
            put("despacho_id", despachoId)
            put("actualizado_ms", System.currentTimeMillis())
        }, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
        agregarEvento("STOP_STARTED", inicioMs, stopId = stopId, despachoId = despachoId,
            coordenadas = Triple(lat, lon, precision))
    }

    fun registrarAlerta(stopId: String, alertaMs: Long, segundosDetenido: Long, clienteAjeno: String? = null) {
        db.execSQL(
            "UPDATE $PARADAS SET alerta_ms = ?, estado_respuesta = CASE WHEN estado_respuesta = ? THEN ? ELSE estado_respuesta END, actualizado_ms = ?, sync_estado = '${EsquemaGpRutas.SYNC_PENDIENTE}' WHERE stop_id = ? AND alerta_ms IS NULL",
            arrayOf<Any>(alertaMs, EstadoRespuesta.NO_REQUERIDA.name, EstadoRespuesta.PENDIENTE.name, System.currentTimeMillis(), stopId)
        )
        val p = parada(stopId)
        agregarEvento("STOP_ALERT_CREATED", alertaMs, stopId = stopId,
            coordenadas = p?.let { Triple(it.latitud, it.longitud, null) },
            datos = JSONObject().put("secondsStopped", segundosDetenido).put("foreignClient", clienteAjeno))
    }

    /** Pasó de 10 minutos pero no correspondía pedir el motivo: queda la razón para la web. */
    fun registrarAlertaOmitida(stopId: String, fechaMs: Long, segundosDetenido: Long, razon: String) {
        agregarEvento("STOP_ALERT_SKIPPED", fechaMs, stopId = stopId,
            datos = JSONObject().put("secondsStopped", segundosDetenido).put("skipReason", razon))
        db.execSQL("UPDATE $PARADAS SET sync_estado = ?, actualizado_ms = ? WHERE stop_id = ?",
            arrayOf<Any>(EsquemaGpRutas.SYNC_PENDIENTE, System.currentTimeMillis(), stopId))
    }

    /** Las de menos de 10 minutos no van aquí: ya llegan como STOP_START y STOP_END, con la misma hora de inicio. */
    fun paradasPorEnviar(limite: Int): List<JSONObject> = db.rawQuery(
        """
        SELECT p.*, (SELECT e.datos_json FROM $COLA e WHERE e.stop_id = p.stop_id
            AND e.tipo IN ('STOP_ALERT_CREATED','STOP_ALERT_SKIPPED') LIMIT 1) AS decision_json
        FROM $PARADAS p
        WHERE p.sync_estado = '${EsquemaGpRutas.SYNC_PENDIENTE}'
           OR (p.sync_estado = '${EsquemaGpRutas.SYNC_PENDIENTE_BACKEND}' AND p.alerta_ms IS NOT NULL)
        ORDER BY p.inicio_ms LIMIT $limite
        """.trimIndent(), null
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                fun valor(columna: String): Any = c.getColumnIndexOrThrow(columna).let { i ->
                    when (c.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        Cursor.FIELD_TYPE_STRING -> c.getString(i)
                        else -> JSONObject.NULL
                    }
                }
                val decision = JSONObject((valor("decision_json") as? String) ?: "{}")
                fun decidido(clave: String): Any = decision.optString(clave).ifBlank { null } ?: JSONObject.NULL
                add(JSONObject().apply {
                    put("id", valor("stop_id")); put("deviceId", valor("device_id"))
                    put("providerUnitId", valor("provider_unit_id")); put("plate", valor("placa"))
                    put("dispatchId", valor("despacho_id"))
                    put("startTimestamp", valor("inicio_ms")); put("endTimestamp", valor("fin_ms"))
                    put("latitude", valor("latitud")); put("longitude", valor("longitud")); put("accuracyMeters", valor("precision_m"))
                    put("alertTimestamp", valor("alerta_ms"))
                    put("skipReason", decidido("skipReason")); put("foreignClient", decidido("foreignClient"))
                    put("responseStatus", valor("estado_respuesta")); put("reason", valor("motivo"))
                    put("notes", valor("observacion")); put("responseTimestamp", valor("respuesta_ms"))
                    put("updatedTimestamp", valor("actualizado_ms"))
                })
            }
        }
    }

    /** Si la parada cambió mientras se enviaba (terminó o se respondió), sigue pendiente. */
    fun confirmarParadas(enviadas: List<JSONObject>) {
        for (p in enviadas) db.execSQL("UPDATE $PARADAS SET sync_estado = ? WHERE stop_id = ? AND actualizado_ms = ?",
            arrayOf<Any>(EsquemaGpRutas.SYNC_CONFIRMADO, p.getString("id"), p.getLong("updatedTimestamp")))
    }

    /** Cliente que no está en el despacho y donde ocurrió la parada; null si fue en otro lugar. */
    fun clienteAjeno(stopId: String): String? = db.rawQuery(
        "SELECT datos_json FROM $COLA WHERE stop_id = ? AND tipo = 'STOP_ALERT_CREATED' LIMIT 1", arrayOf(stopId)
    ).use { c -> if (c.moveToFirst() && !c.isNull(0)) JSONObject(c.getString(0)).optString("foreignClient").ifBlank { null } else null }

    fun registrarFinParada(stopId: String, finMs: Long, duracionSegundos: Long) {
        db.execSQL(
            "UPDATE $PARADAS SET fin_ms = ?, estado_respuesta = CASE WHEN estado_respuesta = ? THEN ? ELSE estado_respuesta END, actualizado_ms = ?, " +
                "sync_estado = CASE WHEN sync_estado = '${EsquemaGpRutas.SYNC_CONFIRMADO}' THEN '${EsquemaGpRutas.SYNC_PENDIENTE}' ELSE sync_estado END WHERE stop_id = ?",
            arrayOf<Any>(finMs, EstadoRespuesta.PENDIENTE.name, EstadoRespuesta.SIN_RESPUESTA.name, System.currentTimeMillis(), stopId)
        )
        val p = parada(stopId)
        agregarEvento("STOP_ENDED", finMs, stopId = stopId,
            coordenadas = p?.let { Triple(it.latitud, it.longitud, null) },
            datos = JSONObject().put("durationSeconds", duracionSegundos))
    }

    /** Guarda el motivo. La alerta original no se borra: se actualiza su estado. */
    fun registrarRespuesta(stopId: String, motivo: MotivoParada, observacion: String?) {
        val ahora = System.currentTimeMillis()
        db.execSQL(
            "UPDATE $PARADAS SET motivo = ?, observacion = ?, respuesta_ms = ?, estado_respuesta = ?, actualizado_ms = ?, sync_estado = '${EsquemaGpRutas.SYNC_PENDIENTE}' WHERE stop_id = ?",
            arrayOf<Any?>(motivo.name, observacion?.trim()?.takeIf { it.isNotEmpty() }, ahora,
                EstadoRespuesta.RESPONDIDA.name, ahora, stopId)
        )
        agregarEvento("STOP_REASON_SUBMITTED", ahora, stopId = stopId,
            datos = JSONObject().apply {
                put("reason", motivo.name)
                observacion?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it) }
            })
    }

    /** El trabajador cerró la pantalla sin responder: queda pendiente y se deja constancia. */
    fun registrarCierreSinResponder(stopId: String) {
        agregarEvento("STOP_ALERT_DISMISSED", stopId = stopId)
    }

    fun parada(stopId: String): ParadaRegistrada? =
        db.rawQuery("SELECT * FROM $PARADAS WHERE stop_id = ?", arrayOf(stopId)).use { c ->
            if (c.moveToFirst()) leerParada(c) else null
        }

    /** Paradas con alerta (pendientes primero) y el historial reciente. */
    fun paradasConAlerta(limite: Int = 100): List<ParadaRegistrada> =
        db.rawQuery(
            """
            SELECT * FROM $PARADAS WHERE alerta_ms IS NOT NULL
            ORDER BY CASE estado_respuesta WHEN 'PENDIENTE' THEN 0 WHEN 'SIN_RESPUESTA' THEN 1 ELSE 2 END, inicio_ms DESC
            LIMIT $limite
            """.trimIndent(), null
        ).use { c -> buildList { while (c.moveToNext()) add(leerParada(c)) } }

    fun contarAlertasSinResponder(): Int =
        contar("SELECT COUNT(*) FROM $PARADAS WHERE estado_respuesta IN ('PENDIENTE','SIN_RESPUESTA')", null)

    private fun leerParada(c: Cursor): ParadaRegistrada {
        fun s(n: String) = c.getColumnIndexOrThrow(n)
        fun longONull(n: String) = if (c.isNull(s(n))) null else c.getLong(s(n))
        fun texto(n: String) = if (c.isNull(s(n))) null else c.getString(s(n))
        return ParadaRegistrada(
            stopId = c.getString(s("stop_id")),
            inicioMs = c.getLong(s("inicio_ms")),
            finMs = longONull("fin_ms"),
            latitud = c.getDouble(s("latitud")),
            longitud = c.getDouble(s("longitud")),
            alertaMs = longONull("alerta_ms"),
            respuestaMs = longONull("respuesta_ms"),
            motivo = MotivoParada.desde(texto("motivo")),
            observacion = texto("observacion"),
            estado = EstadoRespuesta.desde(texto("estado_respuesta")),
            placa = c.getString(s("placa")),
            syncEstado = c.getString(s("sync_estado"))
        )
    }

    // ------------------------------------------------------------------ Navegación y llegada

    fun registrarNavegacion(despachoId: String, destino: Destino, aplicacion: String) {
        agregarEvento("NAVIGATION_REQUESTED", despachoId = despachoId, destinoId = destino.id,
            clienteId = destino.clienteId,
            datos = JSONObject().apply {
                put("app", aplicacion)
                destino.latitud?.let { put("destinationLatitude", it) }
                destino.longitud?.let { put("destinationLongitude", it) }
                destino.direccion?.let { put("destinationAddress", it) }
            })
    }

    /** Devuelve la posición usada, para que la pantalla solo confirme "Llegada registrada". */
    fun registrarLlegada(despachoId: String, destino: Destino): PosicionDisponible? {
        val pos = posicionDisponible()
        agregarEvento("ARRIVAL_REGISTERED", despachoId = despachoId, destinoId = destino.id,
            clienteId = destino.clienteId, posicion = pos, usarPosicion = true,
            datos = JSONObject().put("registeredTimestamp", System.currentTimeMillis()))
        return pos
    }

    fun avance(despachoId: String): Map<String, AvanceDestino> {
        val llegadas = mutableMapOf<String, Long>()
        db.rawQuery(
            "SELECT destino_id, MIN(fecha_ms) FROM $COLA WHERE despacho_id = ? AND tipo = 'ARRIVAL_REGISTERED' GROUP BY destino_id",
            arrayOf(despachoId)
        ).use { c -> while (c.moveToNext()) llegadas[c.getString(0)] = c.getLong(1) }
        val resultados = mutableMapOf<String, ResultadoEntrega>()
        db.rawQuery(
            "SELECT destino_id, resultado FROM $ENTREGAS WHERE despacho_id = ? ORDER BY confirmada_ms ASC",
            arrayOf(despachoId)
        ).use { c -> while (c.moveToNext()) ResultadoEntrega.desde(c.getString(1))?.let { resultados[c.getString(0)] = it } }
        return (llegadas.keys + resultados.keys).associateWith { AvanceDestino(llegadas[it], resultados[it]) }
    }

    // ------------------------------------------------------------------ Evidencias y entregas

    /** Directorio privado de la app (no visible en la galería ni para otras apps). */
    fun directorioEvidencias(despachoId: String, destinoId: String): File =
        File(appContext.filesDir, "evidencias/${limpiar(despachoId)}/${limpiar(destinoId)}").apply { mkdirs() }

    private fun limpiar(valor: String) = valor.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun registrarEvidencia(
        despachoId: String,
        destinoId: String,
        tipo: TipoEvidencia,
        archivo: File,
        guia: String? = null,
        pedidoId: String? = null
    ): EvidenciaRegistrada {
        val ctx = contexto()
        val id = UUID.randomUUID().toString()
        val ahora = System.currentTimeMillis()
        val hash = sha256(archivo)
        val pos = posicionDisponible(ahora)
        val datos = JSONObject()
        val v = ContentValues().apply {
            put("id", id)
            put("despacho_id", despachoId)
            put("destino_id", destinoId)
            put("pedido_id", pedidoId)
            put("guia", guia)
            put("tipo", tipo.name)
            put("ruta_archivo", archivo.absolutePath)
            put("sha256", hash)
            put("bytes", archivo.length())
            put("capturada_ms", ahora)
            put("provider_unit_id", ctx.providerUnitId)
            put("placa", ctx.placa)
            put("device_id", ctx.deviceId)
        }
        ponerPosicion(v, datos, pos)
        db.insert(EVIDENCIAS, null, v)
        agregarEvento(
            if (tipo == TipoEvidencia.FIRMA) "SIGNATURE_CAPTURED" else "PHOTO_CAPTURED",
            ahora, despachoId = despachoId, destinoId = destinoId, posicion = pos, usarPosicion = true,
            datos = datos.put("evidenceId", id).put("evidenceType", tipo.name).put("sha256", hash)
        )
        return EvidenciaRegistrada(id, tipo, archivo.absolutePath, hash, ahora, guia)
    }

    fun evidencias(despachoId: String, destinoId: String): List<EvidenciaRegistrada> =
        db.rawQuery(
            "SELECT id, tipo, ruta_archivo, sha256, capturada_ms, guia FROM $EVIDENCIAS WHERE despacho_id = ? AND destino_id = ? AND entrega_id IS NULL ORDER BY capturada_ms",
            arrayOf(despachoId, destinoId)
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    EvidenciaRegistrada(c.getString(0), TipoEvidencia.desde(c.getString(1)), c.getString(2),
                        c.getString(3), c.getLong(4), if (c.isNull(5)) null else c.getString(5))
                )
            }
        }

    fun entrega(despachoId: String, destinoId: String): EntregaRegistrada? = db.rawQuery(
        "SELECT id, confirmada_ms, receptor, observaciones, firma_evidencia_id, sync_estado FROM $ENTREGAS " +
            "WHERE despacho_id = ? AND destino_id = ? ORDER BY confirmada_ms DESC LIMIT 1",
        arrayOf(despachoId, destinoId)
    ).use { c ->
        if (!c.moveToFirst()) return null
        var firma: String? = null
        val fotos = mutableListOf<String>()
        var archivosEnviados = true
        db.rawQuery("SELECT id, tipo, ruta_archivo, sync_estado FROM $EVIDENCIAS WHERE entrega_id = ? ORDER BY capturada_ms",
            arrayOf(c.getString(0))).use { e ->
            while (e.moveToNext()) {
                if (e.getString(1) != TipoEvidencia.FIRMA.name) fotos.add(e.getString(2))
                else if (e.getString(0) == c.getString(4)) firma = e.getString(2)
                if (e.getString(3) != EsquemaGpRutas.SYNC_CONFIRMADO) archivosEnviados = false
            }
        }
        EntregaRegistrada(c.getLong(1), c.getString(2), c.getString(3), firma, fotos,
            c.getString(5) == EsquemaGpRutas.SYNC_CONFIRMADO, archivosEnviados)
    }

    fun registrarEntrega(
        despachoId: String,
        destino: Destino,
        resultado: ResultadoEntrega,
        receptor: String?,
        observaciones: String?,
        firmaEvidenciaId: String?,
        /** La que se tomó al tocar Confirmar; si no la hubo, vale la última del recorrido. */
        ubicacion: PosicionDisponible? = null
    ): String {
        val ctx = contexto()
        val id = UUID.randomUUID().toString()
        val ahora = System.currentTimeMillis()
        val pos = ubicacion ?: helper.obtenerUltimaUbicacionParaEntrega(ctx.providerUnitId, ahora, soloEnviada = false)
            ?.let { convertirPosicion(it, ahora) }
        val enviada = helper.obtenerUltimaUbicacionParaEntrega(ctx.providerUnitId, ahora, soloEnviada = true)
            ?.let { convertirPosicion(it, ahora) }
        val datos = JSONObject()
        val v = ContentValues().apply {
            put("id", id)
            put("despacho_id", despachoId)
            put("destino_id", destino.id)
            put("cliente_id", destino.clienteId)
            put("resultado", resultado.name)
            put("receptor", receptor?.trim())
            put("observaciones", observaciones?.trim())
            put("firma_evidencia_id", firmaEvidenciaId)
            put("confirmada_ms", ahora)
            put("ultima_ubicacion_json", pos?.referencia()?.toString())
            put("ultima_enviada_json", enviada?.referencia()?.toString())
            put("provider_unit_id", ctx.providerUnitId)
            put("placa", ctx.placa)
            put("device_id", ctx.deviceId)
        }
        ponerPosicion(v, datos, pos)
        val tx = db
        tx.beginTransaction()
        try {
            tx.insertOrThrow(ENTREGAS, null, v)
            // Las evidencias capturadas para este destino quedan vinculadas a esta entrega
            tx.execSQL(
                "UPDATE $EVIDENCIAS SET entrega_id = ? WHERE despacho_id = ? AND destino_id = ? AND entrega_id IS NULL",
                arrayOf(id, despachoId, destino.id)
            )
            tx.setTransactionSuccessful()
        } finally {
            tx.endTransaction()
        }
        agregarEvento("DELIVERY_CONFIRMED", ahora, despachoId = despachoId, destinoId = destino.id,
            clienteId = destino.clienteId, posicion = pos, usarPosicion = true,
            datos = datos.apply {
                put("deliveryId", id)
                put("result", resultado.name)
                receptor?.trim()?.takeIf { it.isNotEmpty() }?.let { put("receiverName", it) }
                observaciones?.trim()?.takeIf { it.isNotEmpty() }?.let { put("notes", it) }
                put("guides", org.json.JSONArray(destino.guias.map { it.numero }))
                put("orders", org.json.JSONArray(destino.pedidos.map { it.id }))
            })
        return id
    }

    // ------------------------------------------------------------------ util

    fun entregasPendientes(limite: Int): List<JSONObject> {
        val campos = arrayOf(
            "id" to "id", "despacho_id" to "dispatchId", "destino_id" to "destinationId",
            "cliente_id" to "clientId", "resultado" to "result", "receptor" to "receiverName",
            "observaciones" to "notes", "confirmada_ms" to "confirmedTimestamp",
            "latitud" to "latitude", "longitud" to "longitude", "precision_m" to "accuracyMeters",
            "fecha_gps_ms" to "gpsTimestamp", "provider_unit_id" to "providerUnitId",
            "placa" to "plate", "device_id" to "deviceId",
            "ultima_ubicacion_json" to "lastKnown", "ultima_enviada_json" to "lastSent"
        )
        return db.query(ENTREGAS, campos.map { it.first }.toTypedArray(), "sync_estado <> ?",
            arrayOf(EsquemaGpRutas.SYNC_CONFIRMADO), null, null, "confirmada_ms ASC, id ASC", limite.toString()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(JSONObject().apply {
                        for (index in campos.indices) {
                            val campo = campos[index]
                            val valor: Any = when (cursor.getType(index)) {
                                android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                                android.database.Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
                                android.database.Cursor.FIELD_TYPE_STRING ->
                                    if (campo.first.endsWith("_json")) JSONObject(cursor.getString(index)) else cursor.getString(index)
                                else -> JSONObject.NULL
                            }
                            put(campo.second, valor)
                        }
                        put("locationStatus", when {
                            !isNull("gpsTimestamp") -> "RECENT"
                            !isNull("lastKnown") -> "LAST_KNOWN"
                            else -> "NO_POSITION"
                        })
                    })
                }
            }
        }
    }

    /** Fotos y firmas de entregas que la web ya recibió. */
    fun evidenciasPorEnviar(): List<EvidenciaPorEnviar> = db.rawQuery(
        "SELECT v.id, v.entrega_id, v.tipo, v.ruta_archivo FROM $EVIDENCIAS v JOIN $ENTREGAS e ON e.id = v.entrega_id " +
            "WHERE e.sync_estado = ? AND v.sync_estado NOT IN (?, ?) ORDER BY v.capturada_ms LIMIT 200",
        arrayOf(EsquemaGpRutas.SYNC_CONFIRMADO, EsquemaGpRutas.SYNC_CONFIRMADO, EsquemaGpRutas.SYNC_SIN_ARCHIVO)
    ).use { c ->
        buildList { while (c.moveToNext()) add(EvidenciaPorEnviar(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) }
    }

    fun marcarEvidencia(id: String, estado: String) {
        db.update(EVIDENCIAS, ContentValues().apply { put("sync_estado", estado) }, "id = ?", arrayOf(id))
        CambiosOperativos.notificar()
    }

    fun confirmarEntregas(ids: List<String>) {
        if (ids.isEmpty()) return
        val valores = ContentValues().apply { put("sync_estado", EsquemaGpRutas.SYNC_CONFIRMADO) }
        val marcadores = ids.joinToString(",") { "?" }
        db.update(ENTREGAS, valores, "id IN ($marcadores)", ids.toTypedArray())
        CambiosOperativos.notificar()
    }

    @Synchronized
    internal fun registrarEstadoUbicacion(estado: String): Boolean {
        val ctx = contexto()
        val anterior = db.rawQuery(
            "SELECT datos_json FROM $COLA WHERE tipo = 'LOCATION_STATE' AND device_id = ? ORDER BY rowid DESC LIMIT 1",
            arrayOf(ctx.deviceId)
        ).use { cursor -> if (cursor.moveToFirst()) JSONObject(cursor.getString(0)).optString("state") else null }
        if (estado == anterior) return false
        agregarEvento("LOCATION_STATE", datos = JSONObject().put("state", estado))
        return true
    }

    internal fun estadosUbicacionPendientes(): List<JSONObject> =
        db.rawQuery(
            "SELECT id, fecha_ms, placa, device_id, datos_json FROM $COLA " +
                "WHERE tipo = 'LOCATION_STATE' AND sync_estado <> ? ORDER BY rowid LIMIT 50",
            arrayOf(EsquemaGpRutas.SYNC_CONFIRMADO)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(JSONObject().apply {
                        put("id", cursor.getString(0))
                        put("timestamp", cursor.getLong(1))
                        put("plate", cursor.getString(2))
                        put("deviceId", cursor.getString(3))
                        put("state", JSONObject(cursor.getString(4)).getString("state"))
                    })
                }
            }
        }

    internal fun confirmarEstadosUbicacion(ids: List<String>) {
        if (ids.isEmpty()) return
        val valores = ContentValues().apply { put("sync_estado", EsquemaGpRutas.SYNC_CONFIRMADO) }
        val marcadores = ids.joinToString(",") { "?" }
        db.update(COLA, valores, "tipo = 'LOCATION_STATE' AND id IN ($marcadores)", ids.toTypedArray())
        CambiosOperativos.notificar()
    }

    private fun contar(sql: String, args: Array<String>?): Int =
        db.rawQuery(sql, args).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
}
