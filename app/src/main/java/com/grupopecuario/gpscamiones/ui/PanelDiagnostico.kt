package com.grupopecuario.gpscamiones.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.ui.ds.GpAlert
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpIconButton
import com.grupopecuario.gpscamiones.ui.ds.GpOverline
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpStat
import com.grupopecuario.gpscamiones.ui.ds.GpStatusDot
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpType
import com.grupopecuario.gpscamiones.ui.gp.Formato
import java.util.Locale

/* Dibujo de Diagnóstico. La lectura de datos y las acciones están en [DashboardFragment]. */

internal class AccionesDiagnostico(
    val actualizar: () -> Unit,
    val activar: () -> Unit,
    val detener: () -> Unit,
    val verMapa: () -> Unit,
    val copiar: (String) -> Unit
)

@Composable
internal fun PanelDiagnostico(d: DashboardFragment.Datos, a: AccionesDiagnostico) = PantallaTecnica(
    "Diagnóstico",
    subtitulo = "Camión ${d.placa}" + if (d.asignadoDesdeWeb) "" else " · sin asignar en la web",
    acciones = { GpIconButton(R.drawable.lucide_refresh_cw, "Actualizar", a.actualizar, variant = GpButtonVariant.Ghost) }
) {
    if (d.avisoEnvio != null) GpAlert(
        "${d.pendientes} posiciones sin enviar", description = d.avisoEnvio,
        tone = GpTone.Danger, icon = R.drawable.lucide_wifi_off
    )
    if (!d.asignadoDesdeWeb) GpAlert(
        "Celular sin camión asignado",
        description = "Regístralo en la web con el código ${d.codigoCelular}.",
        tone = GpTone.Warning, icon = R.drawable.lucide_truck
    )
    Gps(d, a)
    UltimaUbicacion(d, a)
    Envio(d)
    Jornada(d)
    DetalleTecnico(d)
}

@Composable
private fun Gps(d: DashboardFragment.Datos, a: AccionesDiagnostico) = GpCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GpStatusDot(d.gps.tono.fg, pulse = d.gps.tono == GpTone.Success)
        Text(d.gps.titulo, style = GpType.heading, color = GpColor.Foreground,
            modifier = Modifier.weight(1f).padding(start = GpSpace.xs))
        Text(if (d.ultimaLecturaMs > 0) Formato.hace(d.ultimaLecturaMs) else "sin lecturas",
            style = GpType.caption, color = GpColor.MutedForeground)
    }
    Text(d.gps.detalle, style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.xs))
    GpSeparator(Modifier.padding(vertical = GpSpace.md))
    Row {
        GpStat(d.ultima?.let { "%.1f km/h".format(Locale.US, (it.velocidad ?: 0f) * 3.6f) } ?: "—", "Velocidad", Modifier.weight(1f))
        GpStat(d.ultima?.let { "±%.1f m".format(Locale.US, it.precision) } ?: "—", "Precisión", Modifier.weight(1f))
    }
    Column(Modifier.padding(top = GpSpace.lg), verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
        // Solo se ofrece lo que se puede hacer ahora (antes, un botón apagado con texto ilegible).
        if (d.puedeActivar) GpButton("Activar seguimiento", a.activar, icon = R.drawable.lucide_locate_fixed, fullWidth = true)
        if (d.puedeDetener) GpButton("Detener seguimiento", a.detener,
            variant = GpButtonVariant.Outline, icon = R.drawable.lucide_pause, fullWidth = true)
    }
}

@Composable
private fun UltimaUbicacion(d: DashboardFragment.Datos, a: AccionesDiagnostico) {
    GpOverline("Última ubicación")
    GpCard {
        val u = d.ultima
        if (u == null) {
            Text("Todavía no hay posiciones registradas.", style = GpType.bodySm, color = GpColor.MutedForeground)
        } else {
            val coordenadas = "%.6f, %.6f".format(Locale.US, u.latitud, u.longitud)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(coordenadas, style = GpType.subheading, color = GpColor.Foreground)
                    Text("Latitud, longitud", style = GpType.caption, color = GpColor.MutedForeground)
                }
                GpIconButton(R.drawable.lucide_copy, "Copiar coordenadas", { a.copiar(coordenadas) }, variant = GpButtonVariant.Ghost)
            }
            GpSeparator(Modifier.padding(vertical = GpSpace.sm))
            FilaDato("Hora del GPS", fechaLima(u.fechaGPS))
            FilaDato("Guardada", fechaLima(u.fechaRegistro))
            FilaDato("Origen", if (u.esSimulada) "Simulada" else "GPS real", if (u.esSimulada) GpTone.Danger else GpTone.Success)
            GpButton("Ver en el mapa", a.verMapa, Modifier.padding(top = GpSpace.sm),
                variant = GpButtonVariant.Outline, icon = R.drawable.lucide_map, fullWidth = true)
        }
    }
}

@Composable
private fun Envio(d: DashboardFragment.Datos) {
    GpOverline("Registro y envío")
    GpCard {
        Row {
            GpStat(d.total.toString(), "Posiciones guardadas", Modifier.weight(1f))
            GpStat(d.pendientes.toString(), "Por enviar", Modifier.weight(1f),
                valueColor = if (d.avisoEnvio != null) GpColor.Danger else GpColor.Foreground)
        }
        GpSeparator(Modifier.padding(vertical = GpSpace.sm))
        FilaDato("Último envío", fechaLima(d.ultimoEnvioMs))
        if (d.eventosPendientes > 0) FilaDato("Eventos por enviar", d.eventosPendientes.toString(), GpTone.Warning)
    }
}

@Composable
private fun Jornada(d: DashboardFragment.Datos) {
    GpOverline("Jornada de hoy")
    GpCard {
        FilaDato("Ruta", d.ruta ?: "Sin ruta asignada")
        d.avanceRuta?.let { FilaDato("Paradas visitadas", it) }
        d.siguienteParada?.let { FilaDato("Siguiente", it) }
        d.detenidoDesdeMs?.let { FilaDato("Detenido desde", fechaLima(it, "HH:mm")) }
        GpSeparator(Modifier.padding(vertical = GpSpace.sm))
        FilaDato("Paradas detectadas", d.paradas.toString())
        FilaDato("Posibles entregas", d.posiblesEntregas.toString())
        FilaDato("Por tráfico", d.porTrafico.toString())
        FilaDato("No programadas", d.noProgramadas.toString())
    }
}

@Composable
private fun DetalleTecnico(d: DashboardFragment.Datos) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    GpOverline("Sistema")
    GpCard(contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = if (abierto) "Ocultar" else "Mostrar") { abierto = !abierto }
                .heightIn(min = 52.dp).padding(horizontal = GpSpace.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Detalle técnico", style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
            if (!(d.permisoPreciso && d.permisoSegundoPlano && d.permisoNotificaciones))
                GpBadge("Revisar permisos", GpBadgeVariant.Warning, modifier = Modifier.padding(end = GpSpace.sm))
            Icon(painterResource(if (abierto) R.drawable.lucide_chevron_up else R.drawable.lucide_chevron_down), null,
                tint = GpColor.MutedForeground, modifier = Modifier.size(18.dp))
        }
        if (abierto) {
            GpSeparator()
            Column(Modifier.padding(horizontal = GpSpace.lg, vertical = GpSpace.sm)) {
                FilaDato("Servicio", if (d.enMemoria) "En ejecución" else "Inactivo", if (d.enMemoria) GpTone.Success else GpTone.Neutral)
                FilaDato("Seguimiento", if (d.habilitado) "Habilitado" else "Deshabilitado")
                FilaDato("Estado reportado", d.estadoServicio.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() })
                if (d.detalleServicio.isNotBlank()) FilaDato("Detalle", d.detalleServicio)
                if (d.ultimoIntervaloMs > 0) FilaDato("Último intervalo", "${d.ultimoIntervaloMs / 1000} s")
                GpSeparator(Modifier.padding(vertical = GpSpace.sm))
                FilasPermisos(d.permisoPreciso, d.permisoSegundoPlano, d.permisoNotificaciones)
            }
        }
    }
}

/** Permisos de Android; los usan Diagnóstico y Ajustes. */
@Composable
internal fun FilasPermisos(preciso: Boolean, segundoPlano: Boolean, notificaciones: Boolean) {
    FilaDato("Ubicación precisa", if (preciso) "Concedida" else "Denegada", if (preciso) GpTone.Success else GpTone.Danger)
    FilaDato("Segundo plano", if (segundoPlano) "Todo el tiempo" else "Solo con la app abierta",
        if (segundoPlano) GpTone.Success else GpTone.Warning)
    FilaDato("Notificaciones", if (notificaciones) "Concedidas" else "Sin conceder",
        if (notificaciones) GpTone.Success else GpTone.Warning)
}
