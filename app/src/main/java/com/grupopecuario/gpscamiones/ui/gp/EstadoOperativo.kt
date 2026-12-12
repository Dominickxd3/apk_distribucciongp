package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.grupopecuario.gpscamiones.DiagnosticoSync
import com.grupopecuario.gpscamiones.EstadoUbicacionMovil
import com.grupopecuario.gpscamiones.GPSLocationService
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.despacho.AvanceDestino
import com.grupopecuario.gpscamiones.despacho.CalculoDespacho
import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.EstadoDestino
import com.grupopecuario.gpscamiones.despacho.ResumenDespacho
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import java.util.concurrent.Executors

/** Lo que las pantallas operativas necesitan saber del celular y del despacho. */
data class EstadoOperativo(
    val placa: String,
    val asignadoDesdeWeb: Boolean,
    val conexion: Conexion,
    val seguimientoActivo: Boolean,
    val motivoGpsInactivo: String?,
    val despacho: EstadoDespacho,
    val avance: Map<String, AvanceDestino>,
    val estados: Map<String, EstadoDestino>,
    val resumen: ResumenDespacho?,
    val pendientesEnvio: Int,
    val alertasSinResponder: Int,
    val usuario: String,
    val correo: String,
    /** "Cuenta de Google" o "Usuario del ERP" (las sesiones de Google usan el correo como usuario). */
    val tipoCuenta: String,
    val rol: String,
    val notificacionesSinLeer: Int = 0,
    val ultimoEnvioMs: Long = 0L
) {
    enum class Conexion(val texto: String) {
        CONECTADO("Conectado"),
        SIN_INTERNET("Sin internet · se guarda en el celular"),
        ENVIO_DETENIDO("Envío detenido · avise a Sistemas")
    }

    companion object {
        /** Se ejecuta en segundo plano (lee SQLite). */
        fun cargar(context: Context): EstadoOperativo {
            val ctx = context.applicationContext
            val config = ConfigManager.getInstance(ctx)
            val despacho = DespachoRepository.getInstance(ctx).actual()
            val registro = RegistroOperativo.getInstance(ctx)
            val avance = (despacho as? EstadoDespacho.Disponible)?.let { registro.avance(it.despacho.id) }.orEmpty()
            val estados = (despacho as? EstadoDespacho.Disponible)?.let { CalculoDespacho.estados(it.despacho, avance) }.orEmpty()
            val resumen = (despacho as? EstadoDespacho.Disponible)?.let { CalculoDespacho.resumen(it.despacho, avance) }
            val diag = DiagnosticoSync.leer(ctx)
            val conexion = when {
                !OperacionRepository.hayInternet(ctx) -> Conexion.SIN_INTERNET
                diag != null && diag.estado.bloqueaEnvio && diag.estado != DiagnosticoSync.Estado.SIN_INTERNET -> Conexion.ENVIO_DETENIDO
                else -> Conexion.CONECTADO
            }
            val habilitado = ctx.getSharedPreferences(GPSLocationService.PREFS, Context.MODE_PRIVATE)
                .getBoolean(GPSLocationService.KEY_ENABLED, false)
            val sesion = AuthManager.getInstance(ctx).getCurrentSession()
            val motivoGpsInactivo = when (EstadoUbicacionMovil.estadoActual(ctx)) {
                "UBICACION_DESACTIVADA" -> "Ubicación desactivada"
                "PERMISO_UBICACION_FALTANTE" -> "Falta permiso de ubicación"
                else -> if (habilitado && GPSLocationService.isServiceRunning) null else "Seguimiento GPS inactivo"
            }
            val placa = (despacho as? EstadoDespacho.Disponible)?.despacho?.placa
                ?: config.placaAsignadaWeb.takeIf { config.asignadoDesdeWeb }.orEmpty()
            return EstadoOperativo(
                placa = placa,
                asignadoDesdeWeb = config.asignadoDesdeWeb,
                conexion = conexion,
                seguimientoActivo = motivoGpsInactivo == null,
                motivoGpsInactivo = motivoGpsInactivo,
                despacho = despacho,
                avance = avance,
                estados = estados,
                resumen = resumen,
                pendientesEnvio = registro.contarPendientesDeEnvio(),
                alertasSinResponder = registro.contarAlertasSinResponder(),
                usuario = nombreLegible(sesion.displayName.ifBlank { sesion.username }),
                tipoCuenta = if (sesion.username.contains('@')) "Cuenta de Google" else "Usuario del ERP",
                correo = sesion.email,
                rol = if (com.grupopecuario.gpscamiones.auth.PermisosSistemas.esUsuarioSistemas(sesion.username)) "Sistemas" else sesion.role.displayName,
                notificacionesSinLeer = com.grupopecuario.gpscamiones.notificaciones.Notificaciones.sinLeer(ctx),
                ultimoEnvioMs = DiagnosticoSync.ultimoOkMs(ctx)
            )
        }
    }
}

/** "Dominick ortiz castillo" -> "Dominick Ortiz Castillo": solo sube la inicial de palabras en minúscula. */
private fun nombreLegible(nombre: String): String =
    if (nombre.contains('@')) nombre
    else nombre.split(' ').joinToString(" ") { p ->
        if (p.none { it.isUpperCase() }) p.replaceFirstChar { it.titlecase() } else p
    }

/** Pantalla que MainActivity refresca periódicamente mientras está visible. */
interface Refrescable {
    fun refrescar()
}

/**
 * Fragment base de las pantallas GP Rutas: carga los datos en segundo plano y los
 * dibuja con Compose. Así una consulta a SQLite nunca congela la pantalla.
 */
abstract class PantallaGp<T : Any> : Fragment(), Refrescable {

    private val datos = mutableStateOf<T?>(null)
    private val principal = Handler(Looper.getMainLooper())
    private var cargando = false
    private var recargaPendiente = false

    companion object {
        private val lector = Executors.newSingleThreadExecutor()
        /** Consultas a la web aparte, para que una red lenta no retrase la lectura de SQLite. */
        private val red = Executors.newSingleThreadExecutor()
    }

    protected abstract fun cargar(context: Context): T

    @Composable
    protected abstract fun Contenido(datos: T)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GpTema {
                    val actual = datos.value
                    if (actual == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        Contenido(actual)
                    }
                }
            }
        }

    override fun onResume() {
        super.onResume()
        refrescar()
        consultarWeb()
    }

    /** Pide a la web el camión y la ruta al abrir la pantalla, sin esperar al servicio GPS. */
    private fun consultarWeb() {
        val ctx = context?.applicationContext ?: return
        red.execute {
            try {
                val operacion = OperacionRepository.getInstance(ctx)
                if (OperacionRepository.hayInternet(ctx) &&
                    operacion.debeRefrescar(intervaloMs = OperacionRepository.INTERVALO_REFRESCO_PANTALLA_MS) &&
                    operacion.refrescar()
                ) {
                    principal.post { if (isAdded) refrescar() }
                }
            } catch (e: Exception) {
                android.util.Log.w("GPRutas", "No se pudo consultar la web al abrir la pantalla", e)
            }
        }
    }

    /** Consulta la web ya mismo (botón "Actualizar"); devuelve si se obtuvo respuesta. */
    protected fun forzarConsultaWeb(alTerminar: (Boolean) -> Unit) {
        val ctx = context?.applicationContext ?: return
        red.execute {
            val ok = try {
                OperacionRepository.hayInternet(ctx) && OperacionRepository.getInstance(ctx).refrescar()
            } catch (e: Exception) {
                android.util.Log.w("GPRutas", "No se pudo actualizar desde la web", e); false
            }
            principal.post { if (isAdded) { refrescar(); alTerminar(ok) } }
        }
    }

    override fun refrescar() {
        val ctx = context?.applicationContext ?: return
        if (isHidden) return
        if (cargando) {
            recargaPendiente = true
            return
        }
        cargando = true
        lector.execute {
            val nuevo = try { cargar(ctx) } catch (e: Exception) {
                android.util.Log.e("GPRutas", "No se pudo cargar la pantalla", e); null
            }
            principal.post {
                cargando = false
                if (nuevo != null && isAdded) datos.value = nuevo
                if (recargaPendiente) {
                    recargaPendiente = false
                    refrescar()
                }
            }
        }
    }
}
