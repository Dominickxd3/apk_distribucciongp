package com.grupopecuario.gpscamiones.checklist

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.grupopecuario.gpscamiones.CambiosOperativos
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.notificaciones.Notificaciones
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Avisa al supervisor cuando llega un checklist nuevo al servidor. Para las demás cuentas no hace nada. */
object AvisosSupervisor {

    private const val CANAL = "checklists_supervisor"
    private const val ID_AVISO = 31_000
    private const val PREFS = "avisos_supervisor"
    private const val KEY_USUARIO = "usuario"
    private const val KEY_CONOCIDOS = "conocidos"
    private const val INTERVALO_MS = 30_000L
    private const val MAX_CONOCIDOS = 1_000

    private val consultando = AtomicBoolean(false)
    @Volatile private var ultimaConsultaMs = 0L

    fun aplica(context: Context): Boolean {
        val sesion = AuthManager.getInstance(context).getCurrentSession()
        return sesion.isAuthenticated && SupervisionClient.puedeRevisar(sesion.role)
    }

    /** Consulta en un hilo propio, como mucho cada 30 s. [alTerminar] se llama siempre. */
    fun enSegundoPlano(context: Context, alTerminar: () -> Unit = {}) {
        val app = context.applicationContext
        val ahora = System.currentTimeMillis()
        if (ahora - ultimaConsultaMs in 0 until INTERVALO_MS || !aplica(app) || !OperacionRepository.hayInternet(app) ||
            !consultando.compareAndSet(false, true)) return alTerminar()
        ultimaConsultaMs = ahora
        thread(name = "avisos-supervisor") {
            try {
                val nuevos = registrar(app, SupervisionClient(app).lista(firmados = false))
                if (nuevos.isNotEmpty()) avisar(app, nuevos)
            } catch (e: Exception) {
                Log.w("GPSCamiones", "Avisos del supervisor: ${e.message ?: e.javaClass.simpleName}")
            } finally { consultando.set(false); alTerminar() }
        }
    }

    /** Anota los pendientes como vistos y devuelve los que no se conocían. La primera vez de cada cuenta no devuelve ninguno. */
    @Synchronized
    fun registrar(context: Context, pendientes: List<ChecklistRecibido>): List<ChecklistRecibido> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val usuario = AuthManager.getInstance(context).getCurrentSession().userId
        val conocidos = prefs.getStringSet(KEY_CONOCIDOS, null)?.toSet()?.takeIf { prefs.getString(KEY_USUARIO, null) == usuario }
        val nuevos = nuevos(conocidos, pendientes)
        if (conocidos == null || nuevos.isNotEmpty()) prefs.edit().putString(KEY_USUARIO, usuario)
            .putStringSet(KEY_CONOCIDOS, (pendientes.map(::clave) + conocidos.orEmpty()).take(MAX_CONOCIDOS).toSet()).apply()
        return nuevos
    }

    private fun clave(c: ChecklistRecibido) = c.celular + "|" + c.id

    fun nuevos(conocidos: Set<String>?, pendientes: List<ChecklistRecibido>): List<ChecklistRecibido> =
        if (conocidos == null) emptyList() else pendientes.filter { clave(it) !in conocidos }

    fun texto(nuevos: List<ChecklistRecibido>): Pair<String, String> {
        val c = nuevos.singleOrNull()
            ?: return "${nuevos.size} checklists nuevos" to nuevos.map { it.placa }.distinct().joinToString(", ")
        val resultado = when {
            c.riesgos > 0 -> "Riesgo inmediato"
            c.hallazgos > 0 -> if (c.hallazgos == 1) "1 falla" else "${c.hallazgos} fallas"
            else -> "Sin fallas"
        } + if (c.programado?.coincide == false) ". No es el chofer programado (${c.programado.chofer})" else ""
        return "Checklist nuevo: ${c.placa}" to "${c.inspector} · $resultado. Falta tu conformidad."
    }

    private fun avisar(context: Context, nuevos: List<ChecklistRecibido>) {
        val (titulo, detalle) = texto(nuevos)
        Notificaciones.agregar(context, titulo, detalle)
        CambiosOperativos.notificar()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CANAL, "Checklists por firmar", NotificationManager.IMPORTANCE_HIGH))
        val abrir = PendingIntent.getActivity(context, ID_AVISO,
            Intent(context, SupervisionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Un identificador por checklist: uno nuevo no tapa al anterior.
        NotificationManagerCompat.from(context).notify(ID_AVISO + (clave(nuevos.first()).hashCode() and 0x3FFF),
            NotificationCompat.Builder(context, CANAL)
                .setSmallIcon(R.drawable.lucide_clipboard_list)
                .setContentTitle(titulo).setContentText(detalle)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detalle))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(abrir).setAutoCancel(true)
                .build())
    }
}
