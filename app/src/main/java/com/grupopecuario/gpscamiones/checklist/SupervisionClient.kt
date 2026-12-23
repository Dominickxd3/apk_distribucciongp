package com.grupopecuario.gpscamiones.checklist

import android.content.Context
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.auth.Role
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

typealias Trazos = List<List<Pair<Float, Float>>>

data class ChecklistRecibido(
    val celular: String, val id: String, val placa: String, val inspector: String, val cerrada: Long,
    val hallazgos: Int, val riesgos: Int, val supervisor: String?, val programado: ChoferProgramado? = null
)
/** A quién puso Distribución en el camión ese día. */
data class ChoferProgramado(val chofer: String, val coincide: Boolean, val esAuxiliar: Boolean) {
    val aviso: String? get() = if (coincide) null
        else "Distribución programó a $chofer." + if (esAuxiliar) " Quien lo hizo figura como auxiliar." else ""
}
/** [numero] es el orden en la lista, igual que en el PDF. */
data class ControlRevisado(
    val numero: Int, val seccion: String, val nombre: String, val criterio: String, val respuesta: String,
    val falla: Boolean, val riesgo: Boolean, val detalle: String, val fotos: List<String>
)
data class ConformidadFirmada(val supervisor: String, val observacion: String, val firmada: Long)
data class ChecklistDetalle(
    val dni: String, val cargo: String, val numero: Int, val motivo: String, val notas: String,
    val controles: List<ControlRevisado>, val firma: Trazos, val fotosRecibidas: Set<String>, val conformidad: ConformidadFirmada?
)
class FallaSupervision(mensaje: String) : IOException(mensaje)

/** Consulta y firma del supervisor. El servidor vuelve a comprobar el rol en cada petición. */
class SupervisionClient(private val context: Context) {

    fun lista(firmados: Boolean): List<ChecklistRecibido> =
        leerLista(texto(pedir("?estado=" + if (firmados) "firmados" else "pendientes")))

    fun detalle(c: ChecklistRecibido): ChecklistDetalle = leerDetalle(texto(pedir("/detalle" + clave(c))))

    fun foto(c: ChecklistRecibido, foto: String): ByteArray = pedir("/foto" + clave(c) + "&foto=" + codificar(foto))

    /** Devuelve el nombre con el que quedó firmada. */
    fun firmar(c: ChecklistRecibido, firma: Trazos, observacion: String): String =
        JSONObject(texto(pedir("/conformidad" + clave(c), cuerpoFirma(firma, observacion)))).getString("supervisor")

    private fun clave(c: ChecklistRecibido) = "?celular=" + codificar(c.celular) + "&inspeccion=" + codificar(c.id)
    private fun codificar(v: String) = URLEncoder.encode(v, "UTF-8")
    private fun texto(b: ByteArray) = String(b, Charsets.UTF_8)

    private fun pedir(ruta: String, cuerpo: String? = null): ByteArray {
        val sesion = AuthManager.getInstance(context).getCurrentSession()
        if (!sesion.isAuthenticated || sesion.token.isNullOrBlank()) throw FallaSupervision(mensajeDeFalla(401, null))
        val url = URL(OperacionRepository.urlBase(ConfigManager.getInstance(context)) + "/api/mobile/checklist/supervision" + ruta)
        check(url.protocol == "https") { "Se requiere HTTPS" }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer ${sesion.token}")
        }
        try {
            if (cuerpo != null) {
                conn.requestMethod = "POST"; conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(cuerpo.toByteArray()) }
            }
            val codigo = conn.responseCode
            if (codigo == 200) return conn.inputStream.use { it.readBytes() }
            val mensaje = runCatching { JSONObject(texto(conn.errorStream.use { it.readBytes() })).getString("message") }.getOrNull()
            throw FallaSupervision(mensajeDeFalla(codigo, mensaje))
        } finally { conn.disconnect() }
    }

    companion object {
        fun puedeRevisar(rol: Role): Boolean = rol == Role.SUPERVISOR || rol == Role.ADMIN

        fun mensajeDeFalla(codigo: Int, servidor: String?): String = when (codigo) {
            401 -> "Tu sesión venció. Vuelve a iniciar sesión."
            403 -> "Tu cuenta no tiene el rol de supervisor. Pide a Sistemas que lo asigne."
            404 -> if (servidor == null || servidor.startsWith("Cannot ")) "La revisión del supervisor aún no está activada en el servidor." else servidor
            409 -> servidor ?: "Este checklist ya fue firmado por otro supervisor."
            413 -> "La firma es demasiado larga. Bórrala y firma de nuevo."
            else -> "El servidor no pudo responder (código $codigo). Reintenta."
        }

        fun leerLista(json: String): List<ChecklistRecibido> {
            val filas = JSONObject(json).getJSONArray("checklists")
            return (0 until filas.length()).map { i ->
                val f = filas.getJSONObject(i)
                ChecklistRecibido(f.getString("celular"), f.getString("id"), f.getString("placa"), f.getString("inspector"),
                    f.getLong("cerrada"), f.getInt("hallazgos"), f.getInt("riesgos"),
                    if (f.isNull("supervisor")) null else f.getString("supervisor"),
                    f.optJSONObject("programado")?.let { ChoferProgramado(it.getString("chofer"), it.getBoolean("coincide"), it.optBoolean("esAuxiliar")) })
            }
        }

        fun leerDetalle(json: String): ChecklistDetalle {
            val o = JSONObject(json)
            val r = o.getJSONObject("registro")
            val persona = r.getJSONObject("inspector")
            val respuestas = r.getJSONObject("answers")
            val catalogo = r.optJSONArray("catalog") ?: JSONArray()
            val controles = (0 until catalogo.length()).map { i ->
                val c = catalogo.getJSONObject(i)
                val n = c.getInt("number")
                val a = respuestas.optJSONObject(n.toString()) ?: JSONObject()
                val falla = a.optString("answer") == "NO"
                ControlRevisado(
                    i + 1, c.optString("section"), c.getString("name"), c.optString("criterion"),
                    when {
                        n == 16 && !falla -> r.optString("padlocks").ifBlank { "0" } + " candados"
                        falla -> "No"
                        a.optString("answer") == "YES" -> "Sí"
                        a.optString("answer") == "NA" -> "No aplica"
                        else -> "Sin respuesta"
                    },
                    falla, a.optBoolean("risk"),
                    (textos(a.optJSONArray("reasons")) + a.optString("observation") +
                        a.optString("reading").let { if (it.isBlank()) "" else "Temperatura: $it °C" })
                        .filter { it.isNotBlank() }.joinToString(". "),
                    textos(a.optJSONArray("photos")).map { it.lowercase() }
                )
            }
            val c = o.optJSONObject("conformidad")
            return ChecklistDetalle(
                persona.getString("dni"), persona.optString("cargo"), r.optInt("numeroDelDia", 1), r.optString("motivo"), r.optString("notes"),
                controles, leerTrazos(r.optJSONArray("signature")), textos(o.optJSONArray("fotosRecibidas")).toSet(),
                c?.let { ConformidadFirmada(it.getString("supervisor"), it.optString("observacion"), it.getLong("firmada")) }
            )
        }

        fun cuerpoFirma(firma: Trazos, observacion: String): String = JSONObject()
            .put("observacion", observacion.trim())
            .put("firma", JSONArray(firma.map { t -> JSONArray(t.map { p -> JSONArray(listOf(p.first.toDouble(), p.second.toDouble())) }) }))
            .toString()

        private fun textos(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }

        private fun leerTrazos(a: JSONArray?): Trazos = if (a == null) emptyList() else (0 until a.length()).map { i ->
            val t = a.getJSONArray(i)
            (0 until t.length()).map { j -> t.getJSONArray(j).let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() } }
        }
    }
}
