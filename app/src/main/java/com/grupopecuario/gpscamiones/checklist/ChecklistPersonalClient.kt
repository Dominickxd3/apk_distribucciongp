package com.grupopecuario.gpscamiones.checklist

import android.content.Context
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed interface ResultadoDni {
    data class Encontrado(val persona: Inspector) : ResultadoDni
    data object NoAutorizado : ResultadoDni
    data class Error(val mensaje: String) : ResultadoDni
}

/** Identifica a la persona en el servidor. El piloto no tiene internet y usa personas ficticias. */
class ChecklistPersonalClient(private val context: Context) {
    fun buscar(dni: String): ResultadoDni {
        if (context.packageName.endsWith(".piloto"))
            return ChecklistPersonal.buscar(dni)?.let { ResultadoDni.Encontrado(it) } ?: ResultadoDni.NoAutorizado
        return runCatching { consultar(dni) }
            .getOrElse { ResultadoDni.Error("Sin conexión con el servidor. Revisa tu internet y reintenta.") }
    }

    private fun consultar(dni: String): ResultadoDni {
        val session = AuthManager.getInstance(context).getCurrentSession()
        if (!session.isAuthenticated || session.token.isNullOrBlank()) return ResultadoDni.Error("Vuelve a iniciar sesión.")
        val url = URL(OperacionRepository.urlBase(ConfigManager.getInstance(context)) + "/api/mobile/checklist/personal")
        check(url.protocol == "https") { "Se requiere HTTPS" }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 8000; readTimeout = 8000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer ${session.token}")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            conn.outputStream.use { it.write(JSONObject().put("dni", dni).toString().toByteArray()) }
            return when (conn.responseCode) {
                200 -> leer(dni, conn.inputStream.bufferedReader().use { it.readText() })
                401 -> ResultadoDni.Error("Tu sesión venció. Vuelve a iniciar sesión.")
                429 -> ResultadoDni.Error("Demasiadas consultas. Espera 10 minutos.")
                else -> ResultadoDni.Error(mensajeDeFalla(conn.responseCode))
            }
        } finally { conn.disconnect() }
    }

    companion object {
        /** Deja claro que la falla es del servidor y no del DNI escrito. */
        fun mensajeDeFalla(codigo: Int): String =
            if (codigo == 404) "El checklist aún no está activado en el servidor. Tu DNI no tiene ningún problema; avisa a Sistemas."
            else "El servidor no pudo consultar el DNI (código $codigo). No es un error de tu DNI. Reintenta."

        fun leer(dni: String, respuesta: String): ResultadoDni {
            val p = JSONObject(respuesta).optJSONObject("persona") ?: return ResultadoDni.NoAutorizado
            val persona = Inspector(p.getString("dni"), p.getString("nombres"), p.getString("apellidos"),
                p.getString("cargo"), p.getString("area"))
            return if (persona.dni == dni && ChecklistPersonal.autorizado(persona)) ResultadoDni.Encontrado(persona)
            else ResultadoDni.NoAutorizado
        }
    }
}
