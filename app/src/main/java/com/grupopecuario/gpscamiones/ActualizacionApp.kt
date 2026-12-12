package com.grupopecuario.gpscamiones

import android.net.Uri
import org.json.JSONObject
import java.io.IOException
import javax.net.ssl.HttpsURLConnection
import java.net.URL

internal data class ActualizacionApp(val codigo: Int, val nombre: String, val descarga: Uri) {
    companion object {
        /** Actualización más nueva que la instalada, o null si no hay. */
        fun buscar(base: String): ActualizacionApp? =
            publicada(base)?.takeIf { it.codigo > BuildConfig.VERSION_CODE }

        /** Última versión publicada en el servidor (aunque sea la instalada), o null si no se pudo leer. */
        fun publicada(base: String): ActualizacionApp? {
            val url = Uri.parse(base)
            if (url.scheme != "https" || url.host.isNullOrBlank() || url.userInfo != null) return null
            val carpeta = url.buildUpon().appendPath("rutas-gp-updates")
            val manifiesto = carpeta.appendPath("latest.json").build()
            val conexion = (URL(manifiesto.toString()).openConnection() as HttpsURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                instanceFollowRedirects = false
                useCaches = false
            }
            return try {
                if (conexion.responseCode != 200) return null
                val json = conexion.inputStream.bufferedReader().use { lector ->
                    val buf = CharArray(4097)
                    var leidos = 0
                    while (leidos < buf.size) {
                        val parte = lector.read(buf, leidos, buf.size - leidos)
                        if (parte < 0) break
                        leidos += parte
                    }
                    if (leidos !in 1..4096) return null
                    JSONObject(String(buf, 0, leidos))
                }
                val codigo = json.optInt("versionCode")
                if (codigo <= 0) return null
                val nombre = json.optString("versionName").trim().take(32).ifBlank { codigo.toString() }
                val descarga = url.buildUpon().appendPath("rutas-gp-updates")
                    .appendPath("RUTAS-GP-$codigo.apk").build()
                ActualizacionApp(codigo, nombre, descarga)
            } catch (_: IOException) {
                null
            } catch (_: org.json.JSONException) {
                null
            } finally {
                conexion.disconnect()
            }
        }
    }
}
