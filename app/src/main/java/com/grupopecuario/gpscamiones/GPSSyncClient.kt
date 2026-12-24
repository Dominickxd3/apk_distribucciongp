package com.grupopecuario.gpscamiones

import android.content.Context
import android.util.Log
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

class GPSSyncClient(context: Context) {
    companion object {
        const val DEFAULT_SERVER_URL =
            "https://distribucionrutas.duckdns.org/api/mobile/positions/batch"

        /** Máximo que acepta la web en durationSeconds (mobile-device.validation.ts). */
        const val DURACION_MAXIMA_SERVIDOR_S = 7L * 24 * 60 * 60

        /** true si la web rechazaría el evento por contrato, sin importar cuántas veces se reintente. */
        fun excedeLimitesServidor(datosJson: String?): Boolean {
            val valor = Regex(""""durationSeconds"\s*:\s*(-?\d+)""").find(datosJson ?: return false)
                ?.groupValues?.get(1)?.toLongOrNull() ?: return false
            return valor > DURACION_MAXIMA_SERVIDOR_S
        }

        /** Tope de lotes por vaciado (50 posiciones c/u ≈ 6 h de recorrido sin señal). */
        private const val MAX_LOTES_POR_VACIADO = 60

        /** Evita dos vaciados en paralelo (llegada de señal + nueva posición). */
        private val vaciando = AtomicBoolean(false)
    }

    private val appContext = context.applicationContext
    private val database = GPSDatabaseHelper.getInstance(appContext)
    private val config = ConfigManager.getInstance(appContext)
    private val authManager = AuthManager.getInstance(appContext)

    private data class Credenciales(val token: String)

    /** Token vigente, o null registrando el motivo exacto por el que no se envía. */
    private fun credenciales(): Credenciales? {
        val session = authManager.getCurrentSession()
        val token = session.token
        val motivo = when {
            session.role == com.grupopecuario.gpscamiones.auth.Role.INVITADO || token.isNullOrBlank() ->
                DiagnosticoSync.Estado.SIN_SESION to "No hay sesión guardada en el celular."
            !session.isAuthenticated ->
                DiagnosticoSync.Estado.SESION_EXPIRADA to "El token venció; hay que iniciar sesión de nuevo."
            DiagnosticoSync.tokenFueRechazado(appContext, token) ->
                DiagnosticoSync.Estado.SESION_RECHAZADA to
                    (DiagnosticoSync.leer(appContext)?.takeIf { it.estado == DiagnosticoSync.Estado.SESION_RECHAZADA }?.detalle
                        ?: "La web rechazó este token; hay que iniciar sesión de nuevo.")
            else -> null
        }
        if (motivo != null) {
            if (database.contarPendientes() > 0 || database.contarEventosPendientes() > 0) {
                DiagnosticoSync.registrar(appContext, motivo.first, motivo.second)
            }
            return null
        }
        return Credenciales(token!!)
    }

    /**
     * Sube todo lo acumulado en el celular (posiciones y eventos), lote por lote,
     * hasta vaciar la cola o perder la conexión. Llamar en hilo de fondo.
     * Devuelve cuántos registros confirmó la web.
     */
    fun vaciarPendientes(): Int {
        if (!vaciando.compareAndSet(false, true)) return 0
        var total = 0
        try {
            total += sincronizarEstadosUbicacion()
            for (lote in 0 until MAX_LOTES_POR_VACIADO) {
                val subidos = sincronizarPendientes()
                total += subidos
                if (subidos == 0) break
            }
            for (lote in 0 until MAX_LOTES_POR_VACIADO) {
                val subidos = sincronizarEventos()
                total += subidos
                if (subidos == 0) break
            }
            for (lote in 0 until MAX_LOTES_POR_VACIADO) {
                val subidas = sincronizarEntregas()
                total += subidas
                if (subidas == 0) break
            }
            for (lote in 0 until MAX_LOTES_POR_VACIADO) {
                val subidas = sincronizarParadas()
                total += subidas
                if (subidas == 0) break
            }
            enviarDiagnosticoEquipo()
        } finally {
            vaciando.set(false)
            // En su propio hilo: las fotos no deben retrasar las posiciones.
            com.grupopecuario.gpscamiones.checklist.ChecklistEnvio.enSegundoPlano(appContext)
            com.grupopecuario.gpscamiones.operacion.EntregaFotosEnvio.enSegundoPlano(appContext)
        }
        if (total > 0) Log.i("GPSCamiones", "Sincronización: $total registros confirmados por la web")
        return total
    }

    /** Al final y sin contar como registro: si falla no afecta a las posiciones. */
    private fun enviarDiagnosticoEquipo() {
        val cred = credenciales() ?: return
        val url = OperacionRepository.urlBase(config) + "/api/mobile/device/diagnostics"
        if (urlPermitida(url)) DiagnosticoEquipo.enviarSiToca(appContext, url, cred.token, database.contarPendientes())
    }

    internal fun sincronizarEstadosUbicacion(apagando: Boolean = false): Int {
        val registro = RegistroOperativo.getInstance(appContext)
        val pendientes = registro.estadosUbicacionPendientes()
        if (pendientes.isEmpty()) return 0
        val cred = credenciales() ?: return 0
        val url = OperacionRepository.urlBase(config) + "/api/mobile/device/location-states"
        if (!urlPermitida(url)) return 0
        val ids = pendientes.map { it.getString("id") }.toSet()
        val body = JSONObject().put("states", JSONArray(pendientes))
        val confirmados = enviar(url, cred, body, tolerarRutaNoPublicada = true, tiempoCorto = apagando)
            ?.distinct()?.filter { it in ids }.orEmpty()
        registro.confirmarEstadosUbicacion(confirmados)
        return confirmados.size
    }

    private fun sincronizarEntregas(): Int {
        val registro = RegistroOperativo.getInstance(appContext)
        val pendientes = registro.entregasPendientes(50)
        if (pendientes.isEmpty()) return 0
        val cred = credenciales() ?: return 0
        val url = OperacionRepository.urlBase(config) + "/api/mobile/deliveries/batch"
        if (!urlPermitida(url)) return 0
        val body = JSONObject().put("deliveries", JSONArray(pendientes))
        val ids = pendientes.map { it.getString("id") }.toSet()
        val confirmados = enviar(url, cred, body)?.distinct()?.filter { it in ids }.orEmpty()
        registro.confirmarEntregas(confirmados)
        return confirmados.size
    }

    /** Paradas de más de 10 minutos con su motivo. Se vuelven a enviar cuando terminan o se responden. */
    private fun sincronizarParadas(): Int {
        val registro = RegistroOperativo.getInstance(appContext)
        val pendientes = registro.paradasPorEnviar(50)
        if (pendientes.isEmpty()) return 0
        val cred = credenciales() ?: return 0
        val url = OperacionRepository.urlBase(config) + "/api/mobile/stops/batch"
        if (!urlPermitida(url)) return 0
        val confirmados = enviar(url, cred, JSONObject().put("stops", JSONArray(pendientes)), tolerarRutaNoPublicada = true).orEmpty().toSet()
        val recibidas = pendientes.filter { it.getString("id") in confirmados }
        registro.confirmarParadas(recibidas)
        return recibidas.size
    }

    /** Sube un lote de posiciones. Devuelve cuántas confirmó la web (0 = nada más que hacer). */
    fun sincronizarPendientes(): Int {
        val cred = credenciales() ?: return 0
        val serverUrl = config.servidorSyncUrl.trim().ifBlank { DEFAULT_SERVER_URL }
        if (!urlPermitida(serverUrl)) {
            DiagnosticoSync.registrar(appContext, DiagnosticoSync.Estado.URL_NO_PERMITIDA, "Solo se permite HTTPS: $serverUrl")
            return 0
        }

        val pending = database.obtenerPendientesSincronizacion(50)
        if (pending.isEmpty()) return 0

        // Un lote por camión: cada posición conserva el camión que tenía el celular al
        // registrarse. Las que no lo tienen no llegan aquí (ver contarHistoricasSinAsignacion).
        val grupos = pending.groupBy { (it.providerUnitId ?: 0) to (it.placa ?: "") }

        var procesados = 0
        for ((vehiculo, items) in grupos) {
            val (providerUnitId, plate) = vehiculo
            if (providerUnitId < 1 || plate.isBlank()) continue

            val points = JSONArray()
            items.forEach { item ->
                points.put(JSONObject().apply {
                    put("id", item.id)
                    put("latitude", item.latitud)
                    put("longitude", item.longitud)
                    put("accuracyMeters", item.precision.toDouble())
                    put("speedMetersPerSecond", item.velocidad?.toDouble() ?: JSONObject.NULL)
                    put("gpsTimestamp", item.fechaGPS)
                    put("recordedTimestamp", item.fechaRegistro)
                    put("mock", item.esSimulada)
                    put("recordedOffline", item.sinConexion)
                })
            }
            val body = JSONObject().apply {
                put("deviceId", config.androidId)
                put("providerUnitId", providerUnitId)
                put("plate", plate)
                put("points", points)
            }

            val respuesta = enviar(serverUrl, cred, body) ?: break
            val confirmados = idsConfirmados(items.map { it.id }, respuesta)
            if (confirmados.isEmpty()) {
                DiagnosticoSync.registrar(
                    appContext, DiagnosticoSync.Estado.SIN_CONFIRMACION,
                    "La web respondió OK pero no devolvió en processedIds ninguno de los ${items.size} ids enviados."
                )
                break
            }
            database.marcarSincronizados(confirmados)
            procesados += confirmados.size
        }
        if (procesados > 0) {
            config.fechaUltimaSincronizacionMs = System.currentTimeMillis()
            val restantes = database.contarPendientes()
            DiagnosticoSync.registrar(
                appContext, DiagnosticoSync.Estado.OK,
                "$procesados posiciones confirmadas por la web, $restantes pendientes." +
                    if (config.asignadoDesdeWeb) "" else " Celular sin asignar en la web: se envía como ${config.nombreDispositivo}."
            )
        }
        return procesados
    }

    /** Ids locales que la web confirmó (sin distinguir mayúsculas). */
    private fun idsConfirmados(enviados: List<String>, respuesta: List<String>): List<String> {
        val confirmados = respuesta.map { it.lowercase() }.toSet()
        return enviados.filter { it.lowercase() in confirmados }
    }

    /** Sube un lote de eventos de paradas y geocercas. */
    fun sincronizarEventos(): Int {
        val cred = credenciales() ?: return 0
        val serverUrl = OperacionRepository.urlBase(config) + "/api/mobile/events/batch"
        if (!urlPermitida(serverUrl)) return 0

        val todos = database.obtenerEventosPendientes(100)
        if (todos.isEmpty()) return 0
        // La web rechaza todo el lote si un evento excede sus límites; esos eventos se
        // retienen en el celular para no bloquear el envío de los demás.
        val (noEnviables, pendientes) = todos.partition { excedeLimitesServidor(it.datosJson) }
        if (noEnviables.isNotEmpty()) {
            Log.w("GPSCamiones", "${noEnviables.size} eventos exceden los límites de la web; se conservan solo en el celular")
            database.marcarEventosNoEnviables(noEnviables.map { it.id })
        }
        if (pendientes.isEmpty()) return noEnviables.size

        var procesados = 0
        for ((vehiculo, items) in pendientes.groupBy { it.providerUnitId to it.placa }) {
            val events = JSONArray()
            items.forEach { ev ->
                val obj = try { JSONObject(ev.datosJson) } catch (e: Exception) { JSONObject() }
                obj.put("id", ev.id)
                obj.put("type", ev.tipo)
                obj.put("timestamp", ev.fechaUtc)
                obj.put("latitude", ev.latitud)
                obj.put("longitude", ev.longitud)
                obj.put("recordedOffline", ev.sinConexion)
                if (ev.tipoParada != null) obj.put("stopType", ev.tipoParada)
                events.put(obj)
            }
            val body = JSONObject().apply {
                put("deviceId", config.androidId)
                put("providerUnitId", vehiculo.first)
                put("plate", vehiculo.second)
                put("events", events)
            }
            val respuesta = enviar(serverUrl, cred, body) ?: break
            val confirmados = idsConfirmados(items.map { it.id }, respuesta)
            if (confirmados.isEmpty()) break
            database.marcarEventosSincronizados(confirmados)
            procesados += confirmados.size
        }
        return procesados
    }

    /** POST del lote; devuelve los ids confirmados o null si falló la conexión o el servidor. */
    private fun enviar(
        serverUrl: String, cred: Credenciales, body: JSONObject, tolerarRutaNoPublicada: Boolean = false,
        tiempoCorto: Boolean = false
    ): List<String>? {
        val connection = (URL(serverUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = if (tiempoCorto) 2_000 else 15_000
            readTimeout = if (tiempoCorto) 3_000 else 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${cred.token}")
        }
        return try {
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            val code = connection.responseCode
            if (code == 404 && tolerarRutaNoPublicada) return null
            if (code !in 200..299) {
                val mensaje = mensajeServidor(connection)
                val estado = DiagnosticoSync.clasificarHttp(code)
                if (estado == DiagnosticoSync.Estado.SESION_RECHAZADA) {
                    // No se borra la sesión (antes se cerraba sin avisar y el envío
                    // quedaba detenido en silencio). Se deja de usar este token y se
                    // muestra el motivo hasta que el usuario inicie sesión de nuevo.
                    DiagnosticoSync.marcarTokenRechazado(appContext, cred.token)
                }
                DiagnosticoSync.registrar(appContext, estado, "${rutaCorta(serverUrl)}: ${mensaje.ifBlank { "sin detalle" }}", code)
                null
            } else {
                val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val ids = JSONObject(response).optJSONArray("processedIds") ?: JSONArray()
                buildList { for (index in 0 until ids.length()) add(ids.getString(index)) }
            }
        } catch (error: Exception) {
            DiagnosticoSync.registrar(
                appContext, DiagnosticoSync.Estado.ERROR_RED,
                "${rutaCorta(serverUrl)}: ${error.javaClass.simpleName} ${error.message.orEmpty()}".trim()
            )
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun rutaCorta(url: String): String =
        url.substringAfter("://").substringAfter('/', "").let { "/$it" }.substringBefore('?')

    /** Campo "message" del cuerpo de error de NestJS, si existe. */
    private fun mensajeServidor(connection: HttpURLConnection): String = try {
        val texto = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = JSONObject(texto)
        json.optJSONArray("message")?.let { arr -> (0 until arr.length()).joinToString("; ") { arr.getString(it) } }
            ?: json.optString("message")
    } catch (e: Exception) {
        ""
    }

    /**
     * En producción solo se permite HTTPS. En compilaciones de depuración se
     * acepta HTTP para poder probar contra un servidor local con `adb reverse`.
     */
    private fun urlPermitida(serverUrl: String): Boolean {
        if (serverUrl.startsWith("https://")) return true

        val depurable =
            (appContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return depurable && serverUrl.startsWith("http://")
    }
}
