package com.grupopecuario.gpscamiones.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import com.grupopecuario.gpscamiones.DiagnosticoSync
import com.grupopecuario.gpscamiones.GPSDatabaseHelper
import com.grupopecuario.gpscamiones.GPSLocationService
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.UltimaUbicacion
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.auth.PermisosSistemas
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import com.grupopecuario.gpscamiones.operacion.OperacionTracker
import com.grupopecuario.gpscamiones.operacion.TipoParada
import com.grupopecuario.gpscamiones.ui.gp.PantallaGp
import java.util.Calendar

/** Diagnóstico (sección técnica): estado del GPS, última posición, envío y jornada. */
class DashboardFragment : PantallaGp<DashboardFragment.Datos>() {

    data class Datos(
        val placa: String,
        val asignadoDesdeWeb: Boolean,
        val codigoCelular: String,
        val gps: EstadoGps,
        val ultimaLecturaMs: Long,
        val ultima: UltimaUbicacion?,
        val total: Int,
        val pendientes: Int,
        val eventosPendientes: Int,
        val ultimoEnvioMs: Long,
        /** Por qué no se envía; null si el envío va bien. */
        val avisoEnvio: String?,
        val ruta: String?,
        val avanceRuta: String?,
        val siguienteParada: String?,
        val paradas: Int,
        val posiblesEntregas: Int,
        val porTrafico: Int,
        val noProgramadas: Int,
        val detenidoDesdeMs: Long?,
        val puedeActivar: Boolean,
        val puedeDetener: Boolean,
        val enMemoria: Boolean,
        val habilitado: Boolean,
        val estadoServicio: String,
        val detalleServicio: String,
        val ultimoIntervaloMs: Long,
        val permisoPreciso: Boolean,
        val permisoSegundoPlano: Boolean,
        val permisoNotificaciones: Boolean
    )

    private val principal: MainActivity? get() = activity as? MainActivity

    private val acciones = AccionesDiagnostico(
        actualizar = {
            forzarConsultaWeb { ok ->
                avisar(if (ok) "Datos actualizados" else "La web no respondió. Se muestran los datos del celular.")
            }
        },
        activar = { principal?.solicitarInicioSeguimiento() },
        detener = ::detener,
        verMapa = { principal?.navegarAMapa() },
        copiar = ::copiar
    )

    override fun cargar(context: Context): Datos {
        val db = GPSDatabaseHelper.getInstance(context)
        val config = ConfigManager.getInstance(context)
        val operacion = OperacionRepository.getInstance(context)
        val prefs = context.getSharedPreferences(GPSLocationService.PREFS, Context.MODE_PRIVATE)

        val habilitado = prefs.getBoolean(GPSLocationService.KEY_ENABLED, false)
        val estado = prefs.getString(GPSLocationService.KEY_ESTADO, null) ?: GPSLocationService.ESTADO_DETENIDO
        val ultimaMs = prefs.getLong(GPSLocationService.KEY_ULTIMA_UBICACION_MS, 0L)
        val enMemoria = GPSLocationService.isServiceRunning
        val ubicacionActivada = GPSLocationService.ubicacionActivada(context)
        val act = principal
        val preciso = act?.tienePermisoUbicacion() ?: false

        val pendientes = db.contarPendientes()
        val envio = DiagnosticoSync.leer(context)
        val ruta = operacion.actual().ruta
        val visitadas = operacion.paradasVisitadas()

        val inicioDia = Calendar.getInstance(ZONA_LIMA).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val conteo = db.contarParadasPorTipo(inicioDia)

        return Datos(
            placa = config.placaVehiculo,
            asignadoDesdeWeb = config.asignadoDesdeWeb,
            codigoCelular = config.androidId,
            gps = EstadoGps.de(preciso, ubicacionActivada, habilitado, enMemoria, estado,
                if (ultimaMs > 0) (System.currentTimeMillis() - ultimaMs) / 1000 else -1L),
            ultimaLecturaMs = ultimaMs,
            ultima = db.obtenerUltimaUbicacion(),
            total = db.contarUbicaciones(),
            pendientes = pendientes,
            eventosPendientes = db.contarEventosPendientes(),
            ultimoEnvioMs = DiagnosticoSync.ultimoOkMs(context),
            avisoEnvio = envio?.takeIf { it.estado.bloqueaEnvio && pendientes > 0 }?.let {
                DiagnosticoSync.mensajeCorto(it) + if (it.codigoHttp > 0) " (HTTP ${it.codigoHttp})" else ""
            },
            ruta = ruta?.nombre,
            avanceRuta = ruta?.let { r -> "${visitadas.count { id -> r.paradas.any { it.id == id } }} de ${r.paradas.size}" },
            siguienteParada = ruta?.paradas?.firstOrNull { it.id !in visitadas }?.let { "${it.orden}. ${it.nombre}" },
            paradas = conteo.values.sum(),
            posiblesEntregas = conteo[TipoParada.POSIBLE_ENTREGA.name] ?: 0,
            porTrafico = conteo[TipoParada.TRAFICO.name] ?: 0,
            noProgramadas = conteo[TipoParada.NO_PROGRAMADA.name] ?: 0,
            detenidoDesdeMs = OperacionTracker.getInstance(context).detenidoDesdeMs,
            puedeActivar = !enMemoria || !ubicacionActivada || estado == GPSLocationService.ESTADO_ERROR_PROVEEDOR,
            puedeDetener = enMemoria || habilitado,
            enMemoria = enMemoria,
            habilitado = habilitado,
            estadoServicio = estado,
            detalleServicio = prefs.getString(GPSLocationService.KEY_ESTADO_DETALLE, "").orEmpty(),
            ultimoIntervaloMs = prefs.getLong(GPSLocationService.KEY_ULTIMO_INTERVALO_SIN_GPS_MS, 0L),
            permisoPreciso = preciso,
            permisoSegundoPlano = act?.tienePermisoBackground() ?: false,
            permisoNotificaciones = act?.tienePermisoNotificaciones() ?: false
        )
    }

    @Composable
    override fun Contenido(datos: Datos) = PanelDiagnostico(datos, acciones)

    /** Detener exige sesión con permiso de administración y confirmación. */
    private fun detener() {
        val act = principal ?: return
        val sesion = AuthManager.getInstance(act).getCurrentSession()
        when {
            !sesion.isAuthenticated -> act.exigirSesionIniciada()
            PermisosSistemas.puedeAdministrar(sesion) -> act.confirmarYDetenerSeguimiento()
            else -> act.mostrarDialogoAutorizacionDetencion()
        }
    }

    private fun copiar(coordenadas: String) {
        val portapapeles = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        portapapeles.setPrimaryClip(ClipData.newPlainText("Coordenadas GPS", coordenadas))
        avisar("Coordenadas copiadas")
    }

    private fun avisar(texto: String) {
        context?.let { Toast.makeText(it, texto, Toast.LENGTH_SHORT).show() }
    }
}
