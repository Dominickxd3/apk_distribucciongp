package com.grupopecuario.gpscamiones.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.DiagnosticoSync
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.ui.ds.GpAlert
import com.grupopecuario.gpscamiones.ui.ds.GpAvatar
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpIconButton
import com.grupopecuario.gpscamiones.ui.ds.GpOverline
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSettingsRow
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpType

/* Dibujo de Ajustes. La lectura de datos y las acciones están en [AdminFragment]. */

internal class AccionesAjustes(
    val actualizar: () -> Unit,
    val iniciarSesion: () -> Unit,
    val cerrarSesion: () -> Unit,
    val cambiarCamion: () -> Unit,
    val abrirAjustesAndroid: () -> Unit
)

@Composable
internal fun PanelAjustes(d: AdminFragment.Datos, a: AccionesAjustes) = PantallaTecnica(
    "Ajustes", subtitulo = "Cuenta, celular y permisos",
    acciones = { GpIconButton(R.drawable.lucide_refresh_cw, "Actualizar desde la web", a.actualizar, variant = GpButtonVariant.Ghost) }
) {
    if (d.errorWeb.isNotBlank()) GpAlert("Aviso de la web", description = d.errorWeb,
        tone = GpTone.Warning, icon = R.drawable.lucide_triangle_alert)
    Cuenta(d, a)
    Celular(d, a)
    Envio(d)
    Permisos(d, a)
}

@Composable
private fun Cuenta(d: AdminFragment.Datos, a: AccionesAjustes) = GpCard(contentPadding = PaddingValues(0.dp)) {
    val s = d.sesion
    Column(Modifier.padding(GpSpace.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GpAvatar(if (s.isAuthenticated) s.displayName else "?")
            Column(Modifier.weight(1f).padding(start = GpSpace.md), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (s.isAuthenticated) s.displayName else "Sin sesión", style = GpType.subheading,
                    color = GpColor.Foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (s.isAuthenticated) "${s.role.displayName} · ${s.username}" else "Ingresa con tu usuario del ERP",
                    style = GpType.caption, color = GpColor.MutedForeground)
            }
        }
        GpSeparator(Modifier.padding(top = GpSpace.md, bottom = GpSpace.sm))
        FilaDato("Sesión", d.estadoSesion, if (d.sesionVigente) GpTone.Success else GpTone.Danger)
    }
    GpSeparator()
    if (s.isAuthenticated) GpSettingsRow(R.drawable.lucide_log_out, "Cerrar sesión", tint = GpColor.Danger, onClick = a.cerrarSesion)
    else GpSettingsRow(R.drawable.lucide_user, "Iniciar sesión", onClick = a.iniciarSesion)
}

@Composable
private fun Celular(d: AdminFragment.Datos, a: AccionesAjustes) {
    GpOverline("Celular y camión")
    GpCard(contentPadding = PaddingValues(0.dp)) {
        GpSettingsRow(R.drawable.lucide_truck, d.camion,
            subtitle = if (d.asignadoDesdeWeb) "Camión asignado desde la web" else "Nombre manual · sin asignar en la web",
            onClick = a.cambiarCamion)
        GpSeparator()
        Column(Modifier.padding(horizontal = GpSpace.lg, vertical = GpSpace.sm)) {
            FilaDato("Código del celular", d.codigoCelular)
            FilaDato("Modelo", d.modelo)
            FilaDato("Ruta", d.ruta)
            FilaDato("Geocercas recibidas", d.geocercas.toString())
            FilaDato("Consulta a la web", fechaLima(d.consultaWebMs))
        }
    }
}

@Composable
private fun Envio(d: AdminFragment.Datos) {
    GpOverline("Envío y almacenamiento")
    GpCard {
        d.envio?.let { e ->
            FilaDato("Estado", DiagnosticoSync.mensajeCorto(e) + if (e.codigoHttp > 0) " (HTTP ${e.codigoHttp})" else "",
                if (e.estado.bloqueaEnvio) GpTone.Danger else GpTone.Success)
            if (e.detalle.isNotBlank()) Text(e.detalle, style = GpType.caption, color = GpColor.MutedForeground,
                modifier = Modifier.padding(bottom = GpSpace.xs))
        }
        FilaDato("Última sincronización", if (d.ultimaSincronizacionMs > 0) fechaLima(d.ultimaSincronizacionMs) else "Aún ninguna")
        GpSeparator(Modifier.padding(vertical = GpSpace.sm))
        FilaDato("Posiciones guardadas", d.almacen.totalRegistros.toString())
        FilaDato("Por enviar", d.almacen.pendientesSync.toString())
        FilaDato("Primer registro", fechaLima(d.almacen.primerRegistroUtc))
        FilaDato("Último registro", fechaLima(d.almacen.ultimoRegistroUtc))
        FilaDato("Base de datos", if (d.almacen.esModoWAL) "SQLite, modo WAL" else "SQLite, modo estándar")
        Text("Sin conexión, las posiciones quedan en el celular y se envían solas al recuperar la señal.",
            style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.sm))
    }
}

@Composable
private fun Permisos(d: AdminFragment.Datos, a: AccionesAjustes) {
    GpOverline("Permisos de Android")
    GpCard {
        FilasPermisos(d.permisoPreciso, d.permisoSegundoPlano, d.permisoNotificaciones)
        FilaDato("Batería", if (d.bateriaSinRestriccion) "Sin restricción" else "Android puede detener el GPS",
            if (d.bateriaSinRestriccion) GpTone.Success else GpTone.Warning)
        GpButton("Abrir ajustes de Android", a.abrirAjustesAndroid, Modifier.padding(top = GpSpace.sm),
            variant = GpButtonVariant.Outline, icon = R.drawable.lucide_settings_2, fullWidth = true)
    }
}
