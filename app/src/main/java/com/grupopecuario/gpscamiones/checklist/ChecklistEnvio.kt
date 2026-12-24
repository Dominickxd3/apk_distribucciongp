package com.grupopecuario.gpscamiones.checklist

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.mutableIntStateOf
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** Avance del envío de una inspección cerrada. */
data class EstadoEnvio(val recibida: Boolean = false, val fotosPendientes: List<String> = emptyList(),
                       /** Fotos que ya no existen en el celular: no se pueden enviar. */
                       val fotosPerdidas: Int = 0, val rechazo: String = "") {
    val completo get() = recibida && fotosPendientes.isEmpty()
    fun texto(): String = when {
        completo && fotosPerdidas > 0 -> "Enviado al servidor · $fotosPerdidas fotos ya no estaban en el celular"
        completo -> "Enviado al servidor"
        rechazo.isNotBlank() -> "El servidor no lo aceptó: $rechazo"
        recibida -> "Enviando fotos · faltan ${fotosPendientes.size}"
        else -> "Guardado en el celular · pendiente de envío"
    }
}

/**
 * Sube las inspecciones cerradas y sus fotos. La copia del celular nunca se borra; lo que no
 * llega se reintenta con el mismo pulso que el GPS, sin ocupar su hilo ni alterar su diagnóstico.
 */
object ChecklistEnvio {
    /** Cambia con cada avance para que las pantallas lo muestren. */
    val revision = mutableIntStateOf(0)

    internal const val MAX_FOTO_BYTES = 5_500_000L
    private const val ESPERA_CORTA_MS = 60_000L
    private const val ESPERA_LARGA_MS = 30 * 60_000L
    private val enviando = AtomicBoolean(false)
    val ocupado: Boolean get() = enviando.get()
    @Volatile private var noAntesDe = 0L
    private val esperaPorArchivo = ConcurrentHashMap<String, Long>()

    /** Tras un fallo: true si solo afecta a ese registro y los demás pueden continuar. */
    fun soloEsteRegistro(codigo: Int) = codigo == 400 || codigo == 409 || codigo == 413 || codigo == 415
    /** 404: el servidor aún no tiene esta función publicada. */
    fun espera(codigo: Int) = if (codigo == 404 || soloEsteRegistro(codigo)) ESPERA_LARGA_MS else ESPERA_CORTA_MS

    fun estado(context: Context, identity: ChecklistIdentity): EstadoEnvio =
        leerEstado(ChecklistStore.archivo(context, identity))

    fun enSegundoPlano(context: Context, forzar: Boolean = false) {
        val app = context.applicationContext
        if (app.packageName.endsWith(".piloto")) return
        if (forzar) { noAntesDe = 0; esperaPorArchivo.clear() }
        if (System.currentTimeMillis() < noAntesDe || !enviando.compareAndSet(false, true)) return
        thread(name = "checklist-envio") {
            try { enviarPendientes(app) }
            catch (e: Exception) {
                noAntesDe = System.currentTimeMillis() + ESPERA_CORTA_MS
                Log.w("GPSCamiones", "Envío del checklist pendiente: ${e.javaClass.simpleName}")
            } finally { enviando.set(false); avisar() }
        }
    }

    internal class Respuesta(val codigo: Int, val cuerpo: String) {
        val ok get() = codigo in 200..299
        val mensaje get() = runCatching { JSONObject(cuerpo).optString("message") }.getOrDefault("").ifBlank { "código $codigo" }
    }
    private class DetenerEnvio(val codigo: Int) : IOException("HTTP $codigo")

    private fun cerradasSinEnviar(app: Context): List<Pair<File, JSONObject>> =
        ChecklistStore.carpeta(app).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .filter { !leerEstado(it).completo }
            .sortedBy { it.lastModified() }
            .mapNotNull { f -> runCatching { JSONObject(AtomicFile(f).readFully().toString(Charsets.UTF_8)) }.getOrNull()
                ?.takeIf { it.optLong("completedAt") > 0 }?.let { f to it } }

    fun hayPendientes(app: Context): Boolean = !app.packageName.endsWith(".piloto") && cerradasSinEnviar(app).isNotEmpty()

    private fun enviarPendientes(app: Context) {
        val ahora = System.currentTimeMillis()
        val cerradas = cerradasSinEnviar(app).filter { (f, _) -> (esperaPorArchivo[f.name] ?: 0L) <= ahora }
        if (cerradas.isEmpty()) return
        val session = AuthManager.getInstance(app).getCurrentSession()
        val token = session.token
        if (!session.isAuthenticated || token.isNullOrBlank()) return
        val base = OperacionRepository.urlBase(ConfigManager.getInstance(app)) + "/api/mobile/checklist"
        check(base.startsWith("https://")) { "Se requiere HTTPS" }
        try {
            for ((archivo, registro) in cerradas) enviarUna(app, archivo, registro, base, token)
        } catch (e: DetenerEnvio) {
            noAntesDe = System.currentTimeMillis() + espera(e.codigo)
            Log.w("GPSCamiones", "Envío del checklist detenido: ${e.message}")
        }
    }

    private fun enviarUna(app: Context, archivo: File, registro: JSONObject, base: String, token: String) {
        val rutas = mutableMapOf<String, File>()
        val cuerpo = paraEnviar(registro, ConfigManager.getInstance(app).androidId, rutas)
        val r = post("$base/inspecciones", token, "application/json; charset=utf-8", cuerpo.toString().toByteArray())
        if (!r.ok) {
            if (!soloEsteRegistro(r.codigo)) throw DetenerEnvio(r.codigo)
            esperaPorArchivo[archivo.name] = System.currentTimeMillis() + espera(r.codigo)
            guardarEstado(archivo, leerEstado(archivo).copy(rechazo = r.mensaje))
            return
        }
        val faltan = JSONObject(r.cuerpo).getJSONArray("fotosPendientes")
            .let { a -> (0 until a.length()).map { a.getString(it) } }
        val (disponibles, perdidas) = faltan.partition { id -> rutas[id]?.let { ChecklistFotos.existe(it.path) } == true }
        var estado = EstadoEnvio(true, disponibles, perdidas.size)
        guardarEstado(archivo, estado)
        val inspeccion = registro.getString("id")
        for (id in disponibles) {
            val foto = rutas.getValue(id)
            if (foto.length() > MAX_FOTO_BYTES) ChecklistFotos.reducir(foto)
            val rf = post("$base/fotos?inspeccion=$inspeccion&foto=$id", token, "image/jpeg", foto.readBytes())
            if (rf.ok) estado = estado.copy(fotosPendientes = estado.fotosPendientes - id)
            else if (soloEsteRegistro(rf.codigo)) {
                esperaPorArchivo[archivo.name] = System.currentTimeMillis() + espera(rf.codigo)
                estado = estado.copy(rechazo = "una foto, ${rf.mensaje}")
            } else throw DetenerEnvio(rf.codigo)
            guardarEstado(archivo, estado)
        }
    }

    /** Copia para el servidor: fotos por identificador (no por ruta del celular) y firma sin decimales de sobra. */
    private fun paraEnviar(registro: JSONObject, deviceId: String, rutas: MutableMap<String, File>): JSONObject {
        val copia = JSONObject(registro.toString()).put("deviceId", deviceId)
        copia.remove("key")
        val answers = copia.getJSONObject("answers")
        answers.keys().forEach { k ->
            val r = answers.getJSONObject(k)
            val fotos = r.optJSONArray("photos") ?: JSONArray()
            r.put("photos", JSONArray((0 until fotos.length()).map { i ->
                File(fotos.getString(i)).let { f -> f.nameWithoutExtension.lowercase().also { rutas[it] = f } }
            }))
        }
        val firma = copia.optJSONArray("signature") ?: JSONArray()
        for (i in 0 until firma.length()) for (j in 0 until firma.getJSONArray(i).length()) {
            val punto = firma.getJSONArray(i).getJSONArray(j)
            for (n in 0 until punto.length()) punto.put(n, (punto.getDouble(n) * 10_000).roundToInt() / 10_000.0)
        }
        return copia
    }

    internal fun post(url: String, token: String, tipo: String, cuerpo: ByteArray): Respuesta {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 15_000; readTimeout = 60_000
            instanceFollowRedirects = false
            setFixedLengthStreamingMode(cuerpo.size)
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", tipo)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(cuerpo) }
            val codigo = conn.responseCode
            val flujo = if (codigo < 400) conn.inputStream else conn.errorStream
            Respuesta(codigo, flujo?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally { conn.disconnect() }
    }

    private fun archivoEstado(registro: File) = AtomicFile(File(registro.path.removeSuffix(".json") + ".envio"))
    private fun leerEstado(registro: File): EstadoEnvio = runCatching {
        val o = JSONObject(archivoEstado(registro).readFully().toString(Charsets.UTF_8))
        val fotos = o.getJSONArray("fotosPendientes")
        EstadoEnvio(o.getBoolean("recibida"), (0 until fotos.length()).map { fotos.getString(it) },
            o.optInt("fotosPerdidas"), o.optString("rechazo"))
    }.getOrDefault(EstadoEnvio())
    private fun guardarEstado(registro: File, e: EstadoEnvio) {
        val f = archivoEstado(registro); val out = f.startWrite()
        try {
            out.write(JSONObject().put("recibida", e.recibida).put("fotosPendientes", JSONArray(e.fotosPendientes))
                .put("fotosPerdidas", e.fotosPerdidas).put("rechazo", e.rechazo).toString().toByteArray())
            f.finishWrite(out)
        } catch (x: Exception) { f.failWrite(out); throw x }
        avisar()
    }
    private fun avisar() { synchronized(revision) { revision.intValue++ } }
}
