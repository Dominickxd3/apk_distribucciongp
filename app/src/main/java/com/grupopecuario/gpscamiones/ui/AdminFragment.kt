package com.grupopecuario.gpscamiones.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import com.grupopecuario.gpscamiones.DBEstadisticas
import com.grupopecuario.gpscamiones.DiagnosticoSync
import com.grupopecuario.gpscamiones.GPSDatabaseHelper
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.VigilanteGPS
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.auth.UserSession
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import com.grupopecuario.gpscamiones.ui.ds.GpDialogo
import com.grupopecuario.gpscamiones.ui.gp.PantallaGp

/** Ajustes (sección técnica): cuenta, celular y camión, envío, almacenamiento y permisos. */
class AdminFragment : PantallaGp<AdminFragment.Datos>() {

    data class Datos(
        val sesion: UserSession,
        val estadoSesion: String,
        val sesionVigente: Boolean,
        val codigoCelular: String,
        val modelo: String,
        val camion: String,
        val asignadoDesdeWeb: Boolean,
        val ruta: String,
        val geocercas: Int,
        val consultaWebMs: Long,
        val errorWeb: String,
        val envio: DiagnosticoSync.Resultado?,
        val ultimaSincronizacionMs: Long,
        val almacen: DBEstadisticas,
        val permisoPreciso: Boolean,
        val permisoSegundoPlano: Boolean,
        val permisoNotificaciones: Boolean,
        val bateriaSinRestriccion: Boolean
    )

    private val principal: MainActivity? get() = activity as? MainActivity

    private val acciones = AccionesAjustes(
        actualizar = ::actualizarDesdeWeb,
        iniciarSesion = { principal?.abrirDialogoLogin() },
        cerrarSesion = { principal?.cerrarSesion() },
        cambiarCamion = ::cambiarCamion,
        abrirAjustesAndroid = {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", requireContext().packageName, null)))
        }
    )

    override fun cargar(context: Context): Datos {
        val config = ConfigManager.getInstance(context)
        val sesion = AuthManager.getInstance(context).getCurrentSession()
        val operacion = OperacionRepository.getInstance(context)
        val cfg = operacion.actual()
        val rechazada = sesion.isAuthenticated && DiagnosticoSync.tokenFueRechazado(context, sesion.token.orEmpty())
        val act = principal
        return Datos(
            sesion = sesion,
            estadoSesion = when {
                !sesion.isAuthenticated && sesion.token.isNullOrBlank() -> "No iniciada"
                !sesion.isAuthenticated -> "Vencida"
                rechazada -> "Rechazada por la web"
                sesion.expiresAtMs > 0 -> "Hasta ${fechaLima(sesion.expiresAtMs, "dd/MM/yyyy HH:mm")}"
                else -> "Vigente"
            },
            sesionVigente = sesion.isAuthenticated && !rechazada,
            codigoCelular = config.androidId,
            modelo = config.modeloHardware,
            camion = config.nombreDispositivo,
            asignadoDesdeWeb = config.asignadoDesdeWeb,
            ruta = cfg.ruta?.let { "${it.nombre} (${it.paradas.size} paradas)" } ?: "Sin ruta asignada",
            geocercas = cfg.geocercas.size,
            consultaWebMs = cfg.descargadaMs,
            errorWeb = operacion.ultimoError,
            envio = DiagnosticoSync.leer(context),
            ultimaSincronizacionMs = config.fechaUltimaSincronizacionMs,
            almacen = GPSDatabaseHelper.getInstance(context).obtenerEstadisticasDB(),
            permisoPreciso = act?.tienePermisoUbicacion() ?: false,
            permisoSegundoPlano = act?.tienePermisoBackground() ?: false,
            permisoNotificaciones = act?.tienePermisoNotificaciones() ?: false,
            bateriaSinRestriccion = VigilanteGPS.sinRestriccionDeBateria(context)
        )
    }

    @Composable
    override fun Contenido(datos: Datos) = PanelAjustes(datos, acciones)

    private fun actualizarDesdeWeb() = forzarConsultaWeb { ok ->
        context?.let { ctx ->
            avisar(if (ok) "Asignación actualizada desde la web"
                else OperacionRepository.getInstance(ctx).ultimoError.ifBlank { "No se pudo consultar la web" })
        }
    }

    /** El nombre manual solo lo cambia un administrador; si la web asignó el camión, se cambia allá. */
    private fun cambiarCamion() {
        val ctx = context ?: return
        val sesion = AuthManager.getInstance(ctx).getCurrentSession()
        val config = ConfigManager.getInstance(ctx)
        when {
            !sesion.isAuthenticated -> principal?.exigirSesionIniciada()
            config.asignadoDesdeWeb -> {
                val nombre = config.nombreVehiculoWeb.takeIf { it.isNotBlank() && it != config.placaAsignadaWeb }?.let { " ($it)" }.orEmpty()
                GpDialogo.Builder(ctx)
                    .setTitle("Asignado desde la web")
                    .setMessage("Este celular está asignado al camión ${config.placaAsignadaWeb}$nombre.\n\n" +
                        "Para cambiarlo, modifica la asignación en la web; el celular la tomará al tener señal.")
                    .setPositiveButton("Actualizar ahora") { _, _ -> actualizarDesdeWeb() }
                    .setNegativeButton("Cerrar", null)
                    .show()
            }
            sesion.role.canEditVehicleConfig() -> VehicleAssignmentDialog.newInstance {
                refrescar()
                avisar("Nombre actualizado")
            }.show(parentFragmentManager, VehicleAssignmentDialog.TAG)
            else -> GpDialogo.Builder(ctx)
                .setTitle("Acceso restringido")
                .setMessage("Solo un administrador puede cambiar el camión de este celular.")
                .setPositiveButton("Entendido", null)
                .show()
        }
    }

    private fun avisar(texto: String) {
        context?.let { Toast.makeText(it, texto, Toast.LENGTH_LONG).show() }
    }
}
