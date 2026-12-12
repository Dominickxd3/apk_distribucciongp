package com.grupopecuario.gpscamiones.auth

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.grupopecuario.gpscamiones.config.ConfigManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class AuthRepository(private val context: Context) {

    private val authManager = AuthManager.getInstance(context)
    private val config = ConfigManager.getInstance(context)

    fun login(
        usuario: String,
        clave: String,
        onResult: (AuthResult) -> Unit
    ) {
        val trimmedUser = usuario.trim()
        val trimmedPass = clave.trim()

        if (trimmedUser.isBlank() || trimmedPass.isBlank()) {
            onResult(AuthResult.Failure("Por favor ingresa usuario y contraseña."))
            return
        }

        val url = loginUrl()
        if (url == null) {
            val resultado = loginLocal(trimmedUser, trimmedPass)
            onResult(resultado)
            return
        }

        Thread {
            val result = requestLogin(trimmedUser, trimmedPass, url)
            Handler(Looper.getMainLooper()).post { onResult(result) }
        }.start()
    }

    /**
     * Validación local para cuando no hay URL de servidor configurada.
     * Permite acceso de demostración con credenciales conocidas; en producción
     * el administrador debe configurar la URL del servidor real.
     */
    private fun loginLocal(usuario: String, clave: String): AuthResult {
        // Las credenciales de demostración solo existen en la compilación de desarrollo
        val credencialesValidas = when {
            !com.grupopecuario.gpscamiones.BuildConfig.DEBUG -> null
            usuario == "admin" && clave == "admin123" -> Role.ADMIN
            usuario == "supervisor" && clave == "super123" -> Role.ADMIN
            else -> null
        }

        if (credencialesValidas == null) {
            return AuthResult.Failure(
                "Usuario o contraseña incorrectos.\n\n" +
                "Sin servidor configurado solo se permite acceso de demostración. " +
                "Configura la URL del servidor en Administración → Configuración."
            )
        }

        val session = UserSession(
            userId = usuario,
            username = usuario,
            email = "",
            displayName = if (usuario == "admin") "Administrador" else "Supervisor",
            role = credencialesValidas,
            token = "",
            loginTimestamp = System.currentTimeMillis(),
            isLocalSession = true,
            expiresAtMs = System.currentTimeMillis() + 8 * 60 * 60 * 1000L // 8 horas
        )
        authManager.saveSession(session)
        return AuthResult.Success(session)
    }

    /**
     * Inicio de sesión con la cuenta Google corporativa (Credential Manager).
     * El idToken de Google solo identifica a la persona: la web debe validarlo y decidir si
     * esa cuenta está AUTORIZADA, y devolver su propio JWT. Entrar con Google no basta.
     * Contrato propuesto en docs/API_GP_RUTAS.md (POST /api/mobile/auth/google).
     */
    fun loginGoogle(idToken: String, onResult: (AuthResult) -> Unit) {
        val url = loginUrl()?.replace("/auth/login", "/auth/google")
        if (url == null || idToken.isBlank()) {
            onResult(AuthResult.Failure("No se pudo iniciar sesión con Google."))
            return
        }
        val body = JSONObject().apply {
            put("idToken", idToken)
            put("deviceId", idDispositivo())
            // Para que la web muestre qué celular pide acceso.
            put("deviceModel", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim().take(120))
        }.toString()
        Thread {
            val result = enviarLogin(url, body, esGoogle = true)
            Handler(Looper.getMainLooper()).post { onResult(result) }
        }.start()
    }

    private fun idDispositivo(): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: config.deviceId

    private fun requestLogin(usuario: String, clave: String, urlStr: String): AuthResult {
        val body = JSONObject().apply {
            put("username", usuario)
            put("password", clave)
            put("deviceId", idDispositivo())
        }.toString()
        return enviarLogin(urlStr, body, esGoogle = false)
    }

    private fun enviarLogin(urlStr: String, body: String, esGoogle: Boolean): AuthResult {
        val url = URL(urlStr)

        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }

        return try {
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                AuthResult.Failure(if (esGoogle) mensajeErrorGoogle(response, code) else mensajeDeError(response, code))
            } else {
                crearSesion(JSONObject(response)).also { resultado ->
                    if (resultado is AuthResult.Success) {
                        // Con el token nuevo: registrar el celular y subir lo acumulado
                        Thread {
                            try {
                                com.grupopecuario.gpscamiones.operacion.OperacionRepository.getInstance(context).refrescar()
                                com.grupopecuario.gpscamiones.GPSSyncClient(context).vaciarPendientes()
                            } catch (e: Exception) {
                                android.util.Log.w("GPSCamiones", "Sincronización tras el login falló", e)
                            }
                        }.start()
                    }
                }
            }
        } catch (error: Exception) {
            AuthResult.Failure(
                "No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo."
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun crearSesion(json: JSONObject): AuthResult {
        val user = json.getJSONObject("user")
        val username = user.optString("username").trim()
        val fullName = user.optString("fullName").trim().ifBlank { username }

        val session = UserSession(
            userId = username,
            username = username,
            email = user.optString("email"),
            displayName = fullName,
            // Las cuentas de Google traen el rol elegido al aprobarlas en la web.
            role = when {
                user.optBoolean("isAdmin") -> Role.ADMIN
                user.optString("role").trim().equals("supervisor", ignoreCase = true) -> Role.SUPERVISOR
                else -> Role.CONDUCTOR
            },
            token = json.getString("token"),
            loginTimestamp = System.currentTimeMillis(),
            isLocalSession = false,
            expiresAtMs = fechaExpiracionMs(json.optString("expiresAt"))
        )

        authManager.saveSession(session)
        return AuthResult.Success(session)
    }

    private fun fechaExpiracionMs(valor: String): Long {
        if (valor.isBlank()) return 0L

        return try {
            java.time.Instant.parse(valor).toEpochMilli()
        } catch (error: Exception) {
            0L
        }
    }

    private fun mensajeErrorGoogle(response: String, code: Int): String = when (code) {
        404 -> "El acceso con Google todavía no está habilitado en el servidor. Ingrese con su usuario del ERP."
        401, 403 -> try { JSONObject(response).optString("message") } catch (e: Exception) { "" }
            .ifBlank { "Esta cuenta de Google no está autorizada para usar GP Rutas. Comuníquese con Sistemas." }
        else -> mensajeDeError(response, code)
    }

    private fun mensajeDeError(response: String, code: Int): String {
        val message = try {
            JSONObject(response).optString("message")
        } catch (error: Exception) {
            ""
        }

        return when {
            message.isNotBlank() -> message
            code == 401 -> "Usuario o contraseña incorrectos."
            code == 429 -> "Demasiados intentos. Espera un momento antes de volver a intentar."
            else -> "No se pudo iniciar sesión (HTTP $code)."
        }
    }

    /**
     * Construye la URL de login.
     * Prioridad:
     *   1. URL configurada manualmente en Administración → Configuración
     *   2. Servidor corporativo por defecto (distribucionrutas.duckdns.org)
     * Devuelve null solo si no hay ninguna URL disponible.
     */
    private fun loginUrl(): String? {
        val configurado = config.servidorSyncUrl.trim()
        val base = when {
            configurado.isNotBlank() -> configurado
            else -> DEFAULT_BASE_URL
        }

        val raiz = if (base.contains("/api/")) {
            base.substringBefore("/api/")
        } else {
            base.trimEnd('/')
        }
        return "$raiz/api/mobile/auth/login"
    }

    companion object {
        /** Servidor corporativo de producción */
        private const val DEFAULT_BASE_URL = "https://distribucionrutas.duckdns.org"
        private const val INTERVALO_REINTENTO_MS = 5 * 60 * 1000L

        /** Renovar si ya pasó la mitad de la vigencia o si venció. Función pura para pruebas. */
        fun necesitaRenovar(emitidoMs: Long, venceMs: Long, ahoraMs: Long): Boolean {
            if (venceMs <= 0L) return false
            if (ahoraMs >= venceMs) return true
            val vigencia = venceMs - emitidoMs
            return vigencia <= 0L || ahoraMs >= emitidoMs + vigencia / 2
        }
    }

    fun logout() {
        authManager.logout()
    }

    /**
     * Renueva el token sin contraseña cuando ya pasó la mitad de su vigencia (o
     * venció). Así el celular sigue enviando sin que nadie abra la app. Bloqueante:
     * llamar en hilo de fondo. Devuelve true si guardó un token nuevo.
     */
    fun renovarSesionSiHaceFalta(ahora: Long = System.currentTimeMillis()): Boolean {
        val session = authManager.getCurrentSession()
        val token = session.token
        if (token.isNullOrBlank() || session.role == Role.INVITADO || session.isLocalSession) return false
        if (!necesitaRenovar(session.loginTimestamp, session.expiresAtMs, ahora)) return false
        if (com.grupopecuario.gpscamiones.DiagnosticoSync.tokenFueRechazado(context, token)) return false

        val prefs = context.getSharedPreferences("gps_auth_renovacion", Context.MODE_PRIVATE)
        if (ahora - prefs.getLong("ultimo_intento_ms", 0L) < INTERVALO_REINTENTO_MS) return false
        prefs.edit().putLong("ultimo_intento_ms", ahora).apply()

        val url = loginUrl()?.replace("/auth/login", "/auth/refresh") ?: return false
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val texto = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code in 200..299) {
                val json = JSONObject(texto)
                authManager.saveSession(
                    session.copy(
                        token = json.getString("token"),
                        loginTimestamp = ahora,
                        expiresAtMs = fechaExpiracionMs(json.optString("expiresAt"))
                    )
                )
                android.util.Log.i("GPSCamiones", "Sesión renovada automáticamente hasta ${json.optString("expiresAt")}")
                true
            } else {
                val estado = com.grupopecuario.gpscamiones.DiagnosticoSync.clasificarHttp(code)
                if (estado == com.grupopecuario.gpscamiones.DiagnosticoSync.Estado.SESION_RECHAZADA) {
                    com.grupopecuario.gpscamiones.DiagnosticoSync.marcarTokenRechazado(context, token)
                }
                com.grupopecuario.gpscamiones.DiagnosticoSync.registrar(
                    context, estado, "/api/mobile/auth/refresh: ${mensajeDeError(texto, code)}", code
                )
                false
            }
        } catch (e: Exception) {
            android.util.Log.w("GPSCamiones", "No se pudo renovar la sesión ahora: ${e.javaClass.simpleName}")
            false
        } finally {
            connection.disconnect()
        }
    }
}
