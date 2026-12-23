package com.grupopecuario.gpscamiones.operacion

import com.grupopecuario.gpscamiones.CambiosOperativos

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.grupopecuario.gpscamiones.DiagnosticoSync
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.notificaciones.AvisoPedidos
import com.grupopecuario.gpscamiones.notificaciones.Notificaciones
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.OrigenDespacho
import com.grupopecuario.gpscamiones.despacho.Pedido
import com.grupopecuario.gpscamiones.despacho.Producto
import com.grupopecuario.gpscamiones.despacho.Programacion
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Descarga desde la web la configuración operativa de este celular (camión
 * asignado, ruta del día, paradas, geocercas y umbrales) y la guarda en local
 * para seguir funcionando sin señal.
 *
 * Contrato: GET {base}/api/mobile/device/config  (ver docs/API_MOVIL.md)
 */
class OperacionRepository private constructor(context: Context) {

    companion object {
        private const val TAG = "GPSCamiones"
        private const val PREFS = "gps_operacion"
        private const val KEY_JSON = "config_json"
        private const val KEY_DESCARGADA_MS = "config_descargada_ms"
        private const val KEY_ULTIMO_INTENTO_MS = "config_ultimo_intento_ms"
        private const val KEY_ULTIMO_ERROR = "config_ultimo_error"
        private const val KEY_RUTA_VISITADAS = "ruta_visitadas_id"
        private const val KEY_VISITADAS = "ruta_paradas_visitadas"

        /**
         * Cada cuánto se vuelve a consultar la web mientras hay internet. Va junto con el
         * envío de posiciones (cada 30 s), así un cambio de camión o ruta hecho en la web
         * llega al celular en menos de un minuto. Es una consulta pequeña (GET de unos KB).
         */
        const val INTERVALO_REFRESCO_MS = 25_000L

        /** Al abrir una pantalla se consulta la web si la última consulta tiene más de esto. */
        const val INTERVALO_REFRESCO_PANTALLA_MS = 10_000L

        @Volatile
        private var instance: OperacionRepository? = null

        fun getInstance(context: Context): OperacionRepository =
            instance ?: synchronized(this) {
                instance ?: OperacionRepository(context.applicationContext).also { instance = it }
            }

        fun hayInternet(context: Context): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

        /** Aviso para la campana cuando llega un despacho o cambia lo que el chofer necesita saber. */
        fun avisoDespacho(antes: Despacho?, ahora: Despacho?): Pair<String, String>? {
            val previos = antes?.takeIf { ahora == null || it.placa == ahora.placa }?.destinos.orEmpty()
            val actuales = ahora?.destinos.orEmpty()
            val nuevos = actuales.filter { a -> previos.none { it.id == a.id } }
            // Al cambiar de día los anteriores salen solos: no es que Distribución los haya quitado
            val quitados = if (ahora != null && ahora.id != antes?.id) emptyList() else previos.filter { p -> actuales.none { it.id == p.id } }
            fun lista(d: List<Destino>) = d.take(3).joinToString(" · ") { x -> "${x.pedidos.firstOrNull()?.numero.orEmpty()} ${x.clienteNombre}".trim() } +
                if (d.size > 3) " y ${d.size - 3} más" else ""
            val salida = ahora?.programacion?.takeIf { it != antes?.programacion }
            return when {
                nuevos.isNotEmpty() -> (if (nuevos.size == 1) "Pedido nuevo en tu camión" else "${nuevos.size} pedidos nuevos en tu camión") to lista(nuevos)
                quitados.isNotEmpty() -> (if (quitados.size == 1) "Se quitó un pedido de tu camión" else "Se quitaron ${quitados.size} pedidos de tu camión") to lista(quitados)
                salida != null -> "Salida programada: ${salida.salida}" to "Chofer: ${salida.chofer}."
                else -> null
            }
        }

        /** Raíz del API a partir de la URL configurada (o la de producción). */
        fun urlBase(config: ConfigManager): String {
            val configurado = config.servidorSyncUrl.trim()
            val base = configurado.ifBlank { "https://distribucionrutas.duckdns.org" }
            return if (base.contains("/api/")) base.substringBefore("/api/") else base.trimEnd('/')
        }

        /** La web omite "dispatch" cuando no pudo consultarlo: se conserva el que tenía el mismo camión. */
        fun conservarDespacho(nuevo: JSONObject, anterior: JSONObject?) {
            if (nuevo.has("dispatch") || anterior == null) return
            val placa = nuevo.optJSONObject("vehicle")?.optString("plate") ?: return
            if (placa == anterior.optJSONObject("vehicle")?.optString("plate"))
                anterior.optJSONObject("dispatch")?.let { nuevo.put("dispatch", it) }
        }

        fun leerDespacho(o: JSONObject, placa: String): Despacho {
            fun JSONObject.texto(clave: String) = if (isNull(clave)) null else optString(clave).trim().ifBlank { null }
            fun <T> JSONObject.lista(clave: String, leer: (JSONObject, Int) -> T): List<T> =
                (optJSONArray(clave) ?: JSONArray()).let { a -> (0 until a.length()).map { leer(a.getJSONObject(it), it) } }
            return Despacho(
                id = o.getString("id"), fecha = o.getString("date"), placa = placa,
                destinos = o.lista("stops") { d, i ->
                    Destino(
                        id = d.getString("id"), orden = i + 1,
                        clienteId = d.texto("clientId") ?: d.getString("id"),
                        clienteNombre = d.texto("name") ?: "Cliente sin nombre",
                        direccion = d.texto("address"),
                        latitud = if (d.isNull("latitude")) null else d.getDouble("latitude"),
                        longitud = if (d.isNull("longitude")) null else d.getDouble("longitude"),
                        pedidos = d.lista("orders") { p, _ ->
                            Pedido(p.getString("id"), p.optString("number"), p.optDouble("weightKg", 0.0),
                                p.lista("products") { x, _ ->
                                    val unidades = x.optDouble("units", 0.0)
                                    if (unidades > 0) Producto(x.optString("name"), unidades, "und.")
                                    else Producto(x.optString("name"), x.optDouble("weightKg", 0.0), "kg")
                                })
                        },
                        guias = emptyList()
                    )
                },
                origen = OrigenDespacho.WEB,
                programacion = o.texto("driver")?.let { Programacion(it, o.texto("assistant"), o.texto("departure").orEmpty(), o.texto("returnTime")) },
                ordenLibre = true,
                numero = o.texto("number")
            )
        }

        fun parsear(json: JSONObject, descargadaMs: Long): ConfiguracionOperativa {
            val vehiculo = json.optJSONObject("vehicle")?.let {
                VehiculoAsignado(
                    providerUnitId = it.optInt("providerUnitId", 0),
                    placa = it.optString("plate"),
                    nombre = it.optString("name").ifBlank { it.optString("plate") }
                )
            }?.takeIf { it.providerUnitId > 0 }

            val ruta = json.optJSONObject("route")?.let { r ->
                val paradas = r.optJSONArray("stops") ?: JSONArray()
                RutaAsignada(
                    id = r.optLong("id"),
                    nombre = r.optString("name"),
                    fecha = r.optString("date"),
                    paradas = (0 until paradas.length()).map { i ->
                        val p = paradas.getJSONObject(i)
                        ParadaRuta(
                            id = p.optLong("id"),
                            orden = p.optInt("order", i + 1),
                            nombre = p.optString("name"),
                            latitud = p.getDouble("latitude"),
                            longitud = p.getDouble("longitude"),
                            radioMetros = p.optDouble("radiusMeters", 60.0)
                        )
                    }.sortedBy { it.orden }
                )
            }

            val lista = json.optJSONArray("geofences") ?: JSONArray()
            val geocercas = (0 until lista.length()).mapNotNull { i ->
                val g = lista.getJSONObject(i)
                val forma = when (g.optString("shape").lowercase()) {
                    "polygon" -> {
                        val pts = g.optJSONArray("points") ?: return@mapNotNull null
                        Forma.Poligono((0 until pts.length()).map { k ->
                            val par = pts.getJSONArray(k)
                            par.getDouble(0) to par.getDouble(1)
                        }).takeIf { it.vertices.size >= 3 }
                    }
                    else -> if (g.has("latitude") && g.has("longitude")) {
                        Forma.Circulo(
                            g.getDouble("latitude"),
                            g.getDouble("longitude"),
                            g.optDouble("radiusMeters", 100.0)
                        )
                    } else null
                } ?: return@mapNotNull null
                Geocerca(
                    id = g.optString("id"),
                    nombre = g.optString("name"),
                    tipo = TipoGeocerca.desde(g.optString("type")),
                    forma = forma
                )
            }

            val u = json.optJSONObject("thresholds")
            val d = UmbralesParada()
            val umbrales = if (u == null) d else UmbralesParada(
                velocidadDetenidoMps = u.optDouble("stopSpeedMps", d.velocidadDetenidoMps),
                radioParadaMetros = u.optDouble("stopRadiusMeters", d.radioParadaMetros),
                radioSalidaMetros = u.optDouble("stopExitRadiusMeters", d.radioSalidaMetros),
                minimoParadaSegundos = u.optLong("stopMinSeconds", d.minimoParadaSegundos),
                maximoTraficoSegundos = u.optLong("trafficMaxSeconds", d.maximoTraficoSegundos),
                minimoEntregaSegundos = u.optLong("deliveryMinSeconds", d.minimoEntregaSegundos),
                precisionMaximaMetros = u.optDouble("maxAccuracyMeters", d.precisionMaximaMetros)
            )

            return ConfiguracionOperativa(
                asignado = json.optBoolean("assigned", vehiculo != null) && vehiculo != null,
                vehiculo = vehiculo,
                ruta = ruta,
                geocercas = geocercas,
                umbrales = umbrales,
                version = json.optString("configVersion"),
                descargadaMs = descargadaMs,
                // Un despacho mal formado no debe impedir recibir el camión y las geocercas
                despacho = vehiculo?.let { v -> json.optJSONObject("dispatch")?.let { runCatching { leerDespacho(it, v.placa) }.getOrNull() } }
            )
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val config = ConfigManager.getInstance(appContext)
    private val auth = AuthManager.getInstance(appContext)

    @Volatile
    private var cache: ConfiguracionOperativa? = null

    /** Configuración vigente: la última descargada o la guardada en el celular. */
    fun actual(): ConfiguracionOperativa {
        cache?.let { return it }
        val guardada = prefs.getString(KEY_JSON, null)
        val cfg = try {
            if (guardada.isNullOrBlank()) ConfiguracionOperativa.VACIA
            else parsear(JSONObject(guardada), prefs.getLong(KEY_DESCARGADA_MS, 0L))
        } catch (e: Exception) {
            Log.w(TAG, "Configuración operativa local inválida; se ignora", e)
            ConfiguracionOperativa.VACIA
        }
        cache = cfg
        return cfg
    }

    /**
     * IMEI, IMEI 2 y número de serie que Sistemas registró en la web para este
     * celular (Android no deja que la app los lea). null = sin registrar.
     */
    fun identidadRegistrada(): Triple<String?, String?, String?> = try {
        val id = JSONObject(prefs.getString(KEY_JSON, null) ?: "{}").optJSONObject("identity")
        fun texto(campo: String) = id?.optString(campo)?.takeIf { it.isNotBlank() && it != "null" }
        Triple(texto("imei"), texto("imei2"), texto("serialNumber"))
    } catch (e: Exception) {
        Triple(null, null, null)
    }

    val ultimoError: String
        get() = prefs.getString(KEY_ULTIMO_ERROR, "") ?: ""

    /** Token de una sesión que la web todavía acepta, o null. */
    internal fun tokenVigente(): String? = auth.getCurrentSession().let { s ->
        s.token?.takeIf { it.isNotBlank() && s.isAuthenticated && s.role != com.grupopecuario.gpscamiones.auth.Role.INVITADO &&
            !DiagnosticoSync.tokenFueRechazado(appContext, it) }
    }

    fun debeRefrescar(ahora: Long = System.currentTimeMillis(), intervaloMs: Long = INTERVALO_REFRESCO_MS): Boolean =
        ahora - prefs.getLong(KEY_ULTIMO_INTENTO_MS, 0L) >= intervaloMs

    /**
     * Consulta la web. Debe llamarse en un hilo de fondo. Si falla se conserva la
     * configuración anterior, así el celular sigue reconociendo ruta y geocercas.
     */
    @Synchronized
    fun refrescar(): Boolean {
        prefs.edit().putLong(KEY_ULTIMO_INTENTO_MS, System.currentTimeMillis()).apply()
        val session = auth.getCurrentSession()
        val token = session.token
        if (token.isNullOrBlank() || session.role == com.grupopecuario.gpscamiones.auth.Role.INVITADO) {
            registrarError("Sin sesión iniciada")
            return false
        }
        if (!session.isAuthenticated) {
            registrarError("Sesión vencida: vuelve a iniciar sesión")
            return false
        }
        if (DiagnosticoSync.tokenFueRechazado(appContext, token)) {
            registrarError("La web rechazó la sesión: vuelve a iniciar sesión")
            return false
        }
        val url = urlBase(config) + "/api/mobile/device/config?deviceId=" +
            java.net.URLEncoder.encode(config.androidId, "UTF-8")

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-Device-Id", config.androidId)
            setRequestProperty("X-Device-Model", config.modeloHardware)
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val mensaje = try {
                    JSONObject(conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
                        .optString("message")
                } catch (e: Exception) { "" }
                val estado = DiagnosticoSync.clasificarHttp(code)
                if (estado == DiagnosticoSync.Estado.SESION_RECHAZADA) {
                    // Sin cerrar la sesión: se muestra el motivo (antes era un cierre silencioso)
                    DiagnosticoSync.marcarTokenRechazado(appContext, token)
                }
                DiagnosticoSync.registrar(appContext, estado, "/api/mobile/device/config: ${mensaje.ifBlank { "sin detalle" }}", code)
                registrarError("La web respondió HTTP $code${if (mensaje.isNotBlank()) ": $mensaje" else ""}")
                return false
            }
            val texto = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val ahora = System.currentTimeMillis()
            val json = JSONObject(texto)
            conservarDespacho(json, prefs.getString(KEY_JSON, null)?.let { runCatching { JSONObject(it) }.getOrNull() })
            val nueva = parsear(json, ahora)
            avisarCambios(actual(), nueva)
            prefs.edit()
                .putString(KEY_JSON, json.toString())
                .putLong(KEY_DESCARGADA_MS, ahora)
                .putString(KEY_ULTIMO_ERROR, "")
                .apply()
            cache = nueva

            // La asignación de la web manda sobre el nombre escrito en el celular
            val v = nueva.vehiculo
            if (nueva.asignado && v != null) {
                config.guardarAsignacionWeb(v.providerUnitId, v.placa, v.nombre)
            } else {
                config.guardarAsignacionWeb(0, "", "")
            }
            Log.i(TAG, "Configuración operativa actualizada: camión=${v?.placa}, ruta=${nueva.ruta?.nombre}, geocercas=${nueva.geocercas.size}")
            CambiosOperativos.notificar()
            true
        } catch (e: Exception) {
            registrarError("Sin conexión con la web (${e.javaClass.simpleName})")
            false
        } finally {
            conn.disconnect()
        }
    }

    /** Deja una notificación en la campana de Inicio si la web cambió el camión o la ruta. */
    private fun avisarCambios(antes: ConfiguracionOperativa, nueva: ConfiguracionOperativa) {
        val placaAntes = if (config.asignadoDesdeWeb) config.placaAsignadaWeb else ""
        val placaNueva = nueva.vehiculo?.takeIf { nueva.asignado }?.placa?.trim()?.uppercase()?.take(15).orEmpty()
        if (placaNueva != placaAntes) {
            if (placaNueva.isNotBlank()) {
                Notificaciones.agregar(appContext, "Camión asignado: $placaNueva",
                    "Distribución asignó este celular al camión $placaNueva.")
            } else {
                Notificaciones.agregar(appContext, "Sin camión asignado",
                    "Distribución quitó la asignación de camión de este celular.")
            }
        }
        avisoDespacho(antes.despacho, nueva.despacho)?.let { (titulo, detalle) -> AvisoPedidos.mostrar(appContext, titulo, detalle) }
        val ruta = nueva.ruta
        if (ruta != null && ruta.id != antes.ruta?.id) {
            val paradas = ruta.paradas.size
            Notificaciones.agregar(appContext, "Nueva ruta: ${ruta.nombre.ifBlank { "sin nombre" }}",
                "$paradas ${if (paradas == 1) "parada" else "paradas"}${if (ruta.fecha.isNotBlank()) " para el ${ruta.fecha}" else ""}.")
        }
    }

    private fun registrarError(mensaje: String) {
        Log.w(TAG, "Configuración operativa: $mensaje")
        prefs.edit().putString(KEY_ULTIMO_ERROR, mensaje).apply()
    }

    // ---- Avance de la ruta (paradas visitadas) ----

    fun paradasVisitadas(): Set<Long> {
        val ruta = actual().ruta ?: return emptySet()
        if (prefs.getLong(KEY_RUTA_VISITADAS, -1L) != ruta.id) return emptySet()
        return prefs.getStringSet(KEY_VISITADAS, emptySet()).orEmpty()
            .mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun marcarParadaVisitada(paradaId: Long) {
        val ruta = actual().ruta ?: return
        val actuales = paradasVisitadas().map { it.toString() }.toMutableSet()
        actuales += paradaId.toString()
        prefs.edit()
            .putLong(KEY_RUTA_VISITADAS, ruta.id)
            .putStringSet(KEY_VISITADAS, actuales)
            .apply()
    }
}
