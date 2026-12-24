package com.grupopecuario.gpscamiones.operacion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.checklist.ChecklistEnvio
import com.grupopecuario.gpscamiones.checklist.ChecklistFotos
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.datos.EsquemaGpRutas
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Sube las fotos y la firma de cada entrega ya recibida por la web. La copia del celular no se borra. */
object EntregaFotosEnvio {
    private val enviando = AtomicBoolean(false)
    val ocupado: Boolean get() = enviando.get()
    @Volatile private var noAntesDe = 0L
    private val esperaPorFoto = ConcurrentHashMap<String, Long>()

    fun enSegundoPlano(context: Context) {
        val app = context.applicationContext
        if (System.currentTimeMillis() < noAntesDe || !enviando.compareAndSet(false, true)) return
        thread(name = "entrega-fotos") {
            try { enviarPendientes(app) }
            catch (e: Exception) {
                noAntesDe = System.currentTimeMillis() + ChecklistEnvio.espera(0)
                Log.w("GPSCamiones", "Fotos de entregas pendientes: ${e.javaClass.simpleName}")
            } finally { enviando.set(false) }
        }
    }

    private fun enviarPendientes(app: Context) {
        val registro = RegistroOperativo.getInstance(app)
        val pendientes = registro.evidenciasPorEnviar().filter { (esperaPorFoto[it.id] ?: 0L) <= System.currentTimeMillis() }
        if (pendientes.isEmpty()) return
        val sesion = AuthManager.getInstance(app).getCurrentSession()
        val token = sesion.token
        if (!sesion.isAuthenticated || token.isNullOrBlank()) return
        val url = OperacionRepository.urlBase(ConfigManager.getInstance(app)) + "/api/mobile/deliveries/photos"
        check(url.startsWith("https://")) { "Se requiere HTTPS" }
        for (foto in pendientes) {
            if (!ChecklistFotos.existe(foto.ruta)) {
                registro.marcarEvidencia(foto.id, EsquemaGpRutas.SYNC_SIN_ARCHIVO)
                continue
            }
            val r = ChecklistEnvio.post("$url?entrega=${foto.entregaId}&foto=${foto.id}&tipo=${foto.tipo}", token, "image/jpeg",
                comoJpeg(File(foto.ruta), app.cacheDir))
            when {
                r.ok -> registro.marcarEvidencia(foto.id, EsquemaGpRutas.SYNC_CONFIRMADO)
                ChecklistEnvio.soloEsteRegistro(r.codigo) -> esperaPorFoto[foto.id] = System.currentTimeMillis() + ChecklistEnvio.espera(r.codigo)
                else -> {
                    noAntesDe = System.currentTimeMillis() + ChecklistEnvio.espera(r.codigo)
                    return Log.w("GPSCamiones", "Fotos de entregas detenidas: HTTP ${r.codigo}").let { }
                }
            }
        }
    }

    /** La firma se guarda en PNG y el servidor recibe JPEG. El archivo original no se modifica. */
    private fun comoJpeg(archivo: File, cache: File): ByteArray {
        if (archivo.extension.equals("png", ignoreCase = true)) {
            val imagen = checkNotNull(BitmapFactory.decodeFile(archivo.path)) { "Firma dañada" }
            return ByteArrayOutputStream().also { imagen.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        }
        if (archivo.length() <= ChecklistEnvio.MAX_FOTO_BYTES) return archivo.readBytes()
        val copia = File.createTempFile("entrega", ".jpg", cache)
        return try { archivo.copyTo(copia, overwrite = true); ChecklistFotos.reducir(copia); copia.readBytes() } finally { copia.delete() }
    }
}
