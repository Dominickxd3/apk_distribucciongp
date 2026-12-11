package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.BuildConfig
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.auth.PermisosSistemas
import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.ui.ds.GpAvatar
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpOverline
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSettingsRow
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpSwitch
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType

/**
 * Perfil: encabezado de cuenta, estado de operación y accesos de configuración.
 * Los datos técnicos (dispositivo, cuenta, privacidad) viven en [PerfilDetalleActivity].
 */
class PerfilFragment : PantallaGp<PerfilFragment.Datos>() {

    data class Datos(
        val operativo: EstadoOperativo,
        val demoDisponible: Boolean,
        val demoActiva: Boolean,
        val puedeSistemas: Boolean,
        val puedeAbrirConfiguracionTecnica: Boolean
    )

    override fun cargar(context: Context): Datos {
        val despachos = DespachoRepository.getInstance(context)
        val sesion = AuthManager.getInstance(context).getCurrentSession()
        val autorizado = PermisosSistemas.puedeAdministrar(sesion)
        return Datos(
            operativo = EstadoOperativo.cargar(context),
            demoDisponible = despachos.demostracionDisponible && autorizado,
            demoActiva = despachos.usarDemostracion,
            puedeSistemas = autorizado,
            puedeAbrirConfiguracionTecnica = PermisosSistemas.puedeAbrirConfiguracionTecnica(sesion)
        )
    }

    private val principal: MainActivity? get() = activity as? MainActivity

    @Composable
    override fun Contenido(datos: Datos) {
        val o = datos.operativo
        val ctx = LocalContext.current
        Column(Modifier.fillMaxSize().background(GpColor.Background)) {
            GpTopBar("Perfil")
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = GpSpace.gutter, vertical = GpSpace.md),
                verticalArrangement = Arrangement.spacedBy(GpSpace.xs)
            ) {
                // Encabezado de cuenta
                GpCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GpAvatar(nombreCorto(o.usuario))
                        Column(Modifier.weight(1f).padding(start = GpSpace.md), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(nombreCorto(o.usuario), style = GpType.subheading, color = GpColor.Foreground,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Cuenta corporativa", style = GpType.caption, color = GpColor.MutedForeground)
                            if (o.rol.isNotBlank()) GpBadge(o.rol, GpBadgeVariant.Secondary, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }

                GpOverline("Operación")
                GpCard(contentPadding = PaddingValues(0.dp)) {
                    GpSettingsRow(
                        R.drawable.lucide_truck, o.placa.ifBlank { "Sin asignar" }, subtitle = "Vehículo asignado",
                        onClick = { PerfilDetalleActivity.abrir(ctx, PerfilDetalleActivity.VEHICULO) }
                    )
                    GpSeparator()
                    GpSettingsRow(
                        R.drawable.lucide_map_pin, "Seguimiento GPS",
                        value = if (o.seguimientoActivo) "Activo" else "Inactivo",
                        valueTone = if (o.seguimientoActivo) GpTone.Success else GpTone.Danger,
                        onClick = if (o.seguimientoActivo) null else ({ principal?.solicitarInicioSeguimiento() })
                    )
                    GpSeparator()
                    val (sync, tono) = when {
                        o.conexion == EstadoOperativo.Conexion.SIN_INTERNET -> "Sin internet" to GpTone.Warning
                        o.conexion == EstadoOperativo.Conexion.ENVIO_DETENIDO -> "Detenida" to GpTone.Danger
                        o.pendientesEnvio > 0 -> "${o.pendientesEnvio} por enviar" to GpTone.Warning
                        else -> "Al día" to GpTone.Success
                    }
                    GpSettingsRow(R.drawable.lucide_refresh_cw, "Sincronización", value = sync, valueTone = tono)
                }

                GpOverline("Configuración")
                GpCard(contentPadding = PaddingValues(0.dp)) {
                    GpSettingsRow(R.drawable.lucide_user, "Información de cuenta",
                        onClick = { PerfilDetalleActivity.abrir(ctx, PerfilDetalleActivity.CUENTA) })
                    GpSeparator()
                    GpSettingsRow(R.drawable.lucide_smartphone, "Información del dispositivo",
                        onClick = { PerfilDetalleActivity.abrir(ctx, PerfilDetalleActivity.DISPOSITIVO) })
                    GpSeparator()
                    GpSettingsRow(R.drawable.lucide_shield_check, "Privacidad y seguimiento",
                        onClick = { PerfilDetalleActivity.abrir(ctx, PerfilDetalleActivity.PRIVACIDAD) })
                    if (datos.puedeAbrirConfiguracionTecnica) {
                        GpSeparator()
                        GpSettingsRow(R.drawable.lucide_settings_2, "Configuración técnica",
                            onClick = { principal?.entrarASistemas() })
                    }
                    if (datos.demoDisponible) {
                        GpSeparator()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = GpSpace.lg, end = GpSpace.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painterResource(R.drawable.lucide_flag), null, tint = GpColor.Foreground, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f).padding(horizontal = GpSpace.md)) {
                                Text("Datos de demostración", style = GpType.bodySm, color = GpColor.Foreground)
                                Text("Solo versión de desarrollo", style = GpType.caption, color = GpColor.MutedForeground)
                            }
                            GpSwitch(datos.demoActiva, { activo ->
                                DespachoRepository.getInstance(requireContext()).usarDemostracion = activo
                                refrescar()
                            })
                        }
                    }
                }

                if (datos.puedeSistemas) {
                    // Solo dortiz o un administrador: el personal de distribución no ve esta opción
                    Spacer(Modifier.height(GpSpace.md))
                    GpCard(contentPadding = PaddingValues(0.dp)) {
                        GpSettingsRow(R.drawable.lucide_log_out, "Cerrar sesión", tint = GpColor.Danger,
                            onClick = { principal?.cerrarSesion() })
                    }
                }

                Text(
                    "GP Rutas · Grupo Pecuario · v${BuildConfig.VERSION_NAME}", style = GpType.caption, color = GpColor.MutedForeground,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = GpSpace.lg)
                )
            }
        }
    }

    /** "Ortiz Castillo, Dominick Salim" -> "Dominick Ortiz". */
    private fun nombreCorto(nombre: String): String {
        if (nombre.isBlank()) return "Usuario"
        val partes = nombre.split(",")
        if (partes.size < 2) return nombre.trim()
        val apellido = partes[0].trim().split(" ").firstOrNull().orEmpty()
        val pila = partes[1].trim().split(" ").firstOrNull().orEmpty()
        return "$pila $apellido".trim()
    }
}
