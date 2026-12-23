package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.checklist.SupervisionActivity
import com.grupopecuario.gpscamiones.checklist.accesoChecklist
import com.grupopecuario.gpscamiones.checklist.puedeSupervisar
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.OrigenDespacho
import com.grupopecuario.gpscamiones.despacho.ResumenDespacho
import com.grupopecuario.gpscamiones.ui.ds.GpAlert
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpBottomSheet
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpEmptyState
import com.grupopecuario.gpscamiones.ui.ds.GpIconBox
import com.grupopecuario.gpscamiones.ui.ds.GpIconButton
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
import com.grupopecuario.gpscamiones.ui.ds.GpKeyValue
import com.grupopecuario.gpscamiones.ui.ds.GpProgress
import com.grupopecuario.gpscamiones.ui.ds.GpSectionHeader
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpStat
import com.grupopecuario.gpscamiones.ui.ds.GpStatusDot
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpType

/** Inicio: "Mi jornada" con vehículo, despacho de hoy y próximo destino. */
class InicioFragment : PantallaGp<EstadoOperativo>() {

    override fun cargar(context: Context) = EstadoOperativo.cargar(context)

    private val principal: MainActivity? get() = activity as? MainActivity

    @Composable
    override fun Contenido(datos: EstadoOperativo) {
        Column(Modifier.fillMaxSize().background(GpColor.Background)) {
            BarraSuperior(datos.notificacionesSinLeer)
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(GpSpace.gutter),
                verticalArrangement = Arrangement.spacedBy(GpSpace.md)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mi jornada", style = GpType.display, color = GpColor.Foreground)
                        Text(Formato.fechaLarga(), style = GpType.caption, color = GpColor.MutedForeground)
                    }
                    EstadoGps(datos)
                }
                TarjetaVehiculo(datos)
                if (!datos.seguimientoActivo) {
                    GpAlert(
                        datos.motivoGpsInactivo ?: "Seguimiento GPS inactivo",
                        description = "Actívelo para registrar el recorrido del vehículo durante la jornada.",
                        tone = GpTone.Danger, icon = R.drawable.lucide_triangle_alert,
                        action = { GpButton("Activar seguimiento", { principal?.solicitarInicioSeguimiento() }, fullWidth = true) }
                    )
                }
                Acciones(datos)
                Despacho(datos)
            }
        }
    }

    // ---------- Encabezado ----------

    @Composable
    private fun BarraSuperior(sinLeer: Int) {
        val ctx = LocalContext.current
        Column(Modifier.background(GpColor.Surface)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = GpSpace.gutter, end = GpSpace.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(36.dp).background(GpColor.Foreground, RoundedCornerShape(GpRadius.md)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.lucide_truck), null, tint = GpColor.Surface, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
                    Text("GP Rutas", style = GpType.subheading, color = GpColor.Foreground, maxLines = 1)
                    Text("Grupo Pecuario", style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1)
                }
                GpIconButton(R.drawable.lucide_bell, "Notificaciones", { NotificacionesActivity.abrir(ctx) },
                    variant = GpButtonVariant.Ghost, badge = sinLeer)
            }
            GpSeparator()
        }
    }

    /** Tarjeta con la placa y el horario; al tocarla se ve quién sale y el estado del envío. */
    @Composable
    private fun TarjetaVehiculo(datos: EstadoOperativo) {
        val asignado = datos.placa.isNotBlank()
        val programacion = (datos.despacho as? EstadoDespacho.Disponible)?.despacho?.programacion
        var verDetalle by remember { mutableStateOf(false) }
        GpCard(onClick = { verDetalle = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Vehículo asignado", style = GpType.caption, color = GpColor.MutedForeground)
                    Text(if (asignado) datos.placa else "Sin asignar", style = GpType.metric, color = GpColor.Foreground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                GpIconBox(R.drawable.lucide_truck, tone = GpTone.Neutral, size = 44.dp)
            }
            GpSeparator(Modifier.padding(vertical = GpSpace.md))
            if (!asignado) Text("Comuníquese con Distribución para que asignen un camión a este celular.", style = GpType.caption, color = GpColor.MutedForeground)
            else Row {
                Column(Modifier.weight(1f)) {
                    Text("Salida prevista", style = GpType.caption, color = GpColor.MutedForeground)
                    Text(programacion?.salida ?: "Por definir", style = GpType.heading, color = GpColor.Foreground)
                }
                Column(Modifier.weight(1f)) {
                    Text("Retorno previsto", style = GpType.caption, color = GpColor.MutedForeground)
                    Text(programacion?.retorno ?: "Por definir", style = GpType.heading, color = GpColor.Foreground)
                }
            }
        }
        if (verDetalle) GpBottomSheet({ verDetalle = false }, if (asignado) datos.placa else "Vehículo") {
            GpKeyValue("Chofer programado", programacion?.chofer?.ifBlank { null } ?: "Sin definir")
            programacion?.auxiliar?.let { GpKeyValue("Auxiliar", it) }
            GpKeyValue("Seguimiento GPS", if (datos.seguimientoActivo) "Activo" else datos.motivoGpsInactivo ?: "Inactivo")
            GpKeyValue("Conexión", datos.conexion.texto)
            GpKeyValue("Último envío", if (datos.ultimoEnvioMs > 0) Formato.hace(datos.ultimoEnvioMs) else "Sin envíos")
            GpKeyValue("Por enviar", "${datos.pendientesEnvio}")
        }
    }

    @Composable
    private fun EstadoGps(datos: EstadoOperativo) {
        val (texto, color) = when {
            !datos.seguimientoActivo -> "GPS inactivo" to GpColor.Danger
            datos.conexion == EstadoOperativo.Conexion.SIN_INTERNET -> "Sin internet" to GpColor.Warning
            datos.conexion == EstadoOperativo.Conexion.ENVIO_DETENIDO -> "Envío detenido" to GpColor.Danger
            else -> "GPS activo" to GpColor.Success
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            GpStatusDot(color, size = 6.dp)
            Text(texto, style = GpType.micro, color = color, modifier = Modifier.padding(start = 2.dp))
        }
    }

    // ---------- Acciones pendientes ----------

    /** Alertas y checklist en una sola tarjeta. Lo ya hecho sigue a la mano, pero no se cuenta. */
    @Composable
    private fun Acciones(datos: EstadoOperativo) {
        val ctx = LocalContext.current
        val checklist = accesoChecklist(datos.asignadoDesdeWeb)
        val alertas = datos.alertasSinResponder
        val pendientes = (if (alertas > 0) 1 else 0) + (if (checklist.pendiente && checklist.abrir != null) 1 else 0)
        Column(verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
            GpSectionHeader(if (pendientes > 0) "Acciones pendientes" else "Acciones") {
                if (pendientes > 0) GpBadge("$pendientes ${if (pendientes == 1) "pendiente" else "pendientes"}", GpBadgeVariant.Warning)
            }
            GpCard(contentPadding = PaddingValues(0.dp)) {
                if (alertas > 0) {
                    FilaAccion(R.drawable.lucide_bell, if (alertas == 1) "Alerta de parada" else "Alertas de parada",
                        "Responder cuando sea seguro", true, alertas) { principal?.irAAlertas() }
                    GpSeparator()
                }
                FilaAccion(R.drawable.lucide_clipboard_list, "Checklist pre-uso", checklist.detalle,
                    checklist.pendiente && checklist.abrir != null, alPulsar = checklist.abrir)
                if (puedeSupervisar()) {
                    GpSeparator()
                    FilaAccion(R.drawable.lucide_shield_check, "Conformidad de checklists", "Revisar y firmar", false) { SupervisionActivity.abrir(ctx) }
                }
            }
        }
    }

    @Composable
    private fun FilaAccion(@DrawableRes icono: Int, titulo: String, detalle: String, pendiente: Boolean, cantidad: Int = 0, alPulsar: (() -> Unit)?) {
        Row(
            Modifier.fillMaxWidth().then(if (alPulsar != null) Modifier.clickable(role = Role.Button, onClick = alPulsar) else Modifier)
                .heightIn(min = 64.dp).padding(horizontal = GpSpace.md, vertical = GpSpace.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GpIconBox(icono, tone = if (pendiente) GpTone.Warning else GpTone.Neutral, size = 36.dp)
            Column(Modifier.weight(1f).padding(horizontal = GpSpace.md)) {
                Text(titulo, style = GpType.subheading, color = GpColor.Foreground)
                Text(detalle, style = GpType.caption, color = GpColor.MutedForeground)
            }
            if (cantidad > 0) Box(
                Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).background(GpColor.WarningBg, CircleShape).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) { Text("$cantidad", style = GpType.micro, color = GpColor.Warning) }
            if (alPulsar != null) Icon(painterResource(R.drawable.lucide_chevron_right), null, tint = GpColor.Foreground,
                modifier = Modifier.padding(start = GpSpace.sm).size(18.dp))
        }
    }

    // ---------- Despacho ----------

    @Composable
    private fun Despacho(datos: EstadoOperativo) {
        val d = datos.despacho
        val r = datos.resumen
        val (chip, variante) = when {
            d is EstadoDespacho.Error -> "Sin conexión" to GpBadgeVariant.Danger
            d !is EstadoDespacho.Disponible || r == null || r.clientes == 0 -> "En espera" to GpBadgeVariant.Secondary
            r.pendientes == 0 && r.clientes > 0 -> "Completado" to GpBadgeVariant.Success
            else -> "En curso" to GpBadgeVariant.Info
        }
        val titulo = tituloDespacho((d as? EstadoDespacho.Disponible)?.despacho?.fecha)
        val conPedidos = d is EstadoDespacho.Disponible && r != null && r.clientes > 0
        Column(verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
            if (!conPedidos) GpSectionHeader(titulo) { GpBadge(chip, variante) }
            when {
                d is EstadoDespacho.SinVehiculo -> SinDespacho(
                    "Sin vehículo asignado",
                    "Cuando Distribución asigne un camión a este celular, verás aquí el despacho del día."
                )
                d is EstadoDespacho.Error -> SinDespacho("No se pudo obtener el despacho", d.mensaje)
                d is EstadoDespacho.Disponible && r != null -> {
                    if (d.despacho.origen == OrigenDespacho.DEMOSTRACION) {
                        GpAlert("Datos de demostración", description = "No son reales. Solo para capacitación.",
                            tone = GpTone.Warning, icon = R.drawable.lucide_info)
                    }
                    if (r.clientes > 0) Avance(titulo, d.despacho.numero ?: d.despacho.etiqueta, chip, variante, r)
                    else SinDespacho("Aún no hay pedidos en tu camión", "Aparecerán aquí cuando Distribución los asigne en la web.")
                }
                else -> SinDespacho(
                    "Sin despacho asignado",
                    "Tu ruta estará disponible cuando se publiquen los pedidos."
                )
            }
            if (datos.pendientesEnvio > 0) {
                Text(
                    "${datos.pendientesEnvio} registros guardados en el celular, pendientes de envío.",
                    style = GpType.caption, color = GpColor.MutedForeground
                )
            }
        }

        val proximo = r?.proximo
        if (d is EstadoDespacho.Disponible && r != null) {
            if (proximo != null) {
                val ctx = LocalContext.current
                Column(verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                    GpSectionHeader("Próximo destino")
                    GpCard(onClick = { DestinoActivity.abrir(ctx, proximo.id) }) {
                        Row(verticalAlignment = Alignment.Top) {
                            NumeroOrden(proximo.orden, fondo = GpColor.Muted)
                            Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
                                Text(proximo.clienteNombre, style = GpType.subheading, color = GpColor.Foreground,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(proximo.direccion, Formato.kg(proximo.pesoKg).takeIf { proximo.pesoKg > 0 }).joinToString(" · "),
                                    style = GpType.caption, color = GpColor.MutedForeground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(GpSpace.md))
                        GpButton("Continuar reparto", { DestinoActivity.abrir(ctx, proximo.id) }, trailingIcon = R.drawable.lucide_arrow_right, fullWidth = true)
                    }
                }
            } else if (r.pendientes > 0) {
                GpButton("Elegir un pedido", { principal?.irAMiRuta() }, icon = R.drawable.lucide_route, fullWidth = true)
            } else if (r.clientes > 0) {
                GpAlert("Ruta completada", description = "Todos los pedidos de tu camión están cerrados.",
                    tone = GpTone.Success, icon = R.drawable.lucide_circle_check, onClick = { principal?.irAMiRuta() })
            }
        }
    }

    /** Un despacho guardado sin conexión puede ser de otro día: se dice cuál. */
    private fun tituloDespacho(fecha: String?): String {
        val dia = runCatching { java.time.LocalDate.parse(fecha) }.getOrNull() ?: return "Despacho de hoy"
        return if (dia == java.time.LocalDate.now(java.time.ZoneId.of("America/Lima"))) "Despacho de hoy"
        else "Despacho del %02d/%02d".format(dia.dayOfMonth, dia.monthValue)
    }

    @Composable
    private fun Avance(titulo: String, codigo: String, chip: String, variante: GpBadgeVariant, r: ResumenDespacho) {
        GpCard(onClick = { principal?.irAMiRuta() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titulo, style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
                GpBadge(chip, variante)
            }
            Text(codigo, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.padding(top = GpSpace.sm), verticalAlignment = Alignment.CenterVertically) {
                Text("${r.porcentajeAvance}%", style = GpType.heading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
                Text("${r.atendidos} de ${r.clientes} ${if (r.clientes == 1) "pedido atendido" else "pedidos atendidos"}",
                    style = GpType.caption, color = GpColor.MutedForeground)
            }
            GpProgress(r.porcentajeAvance / 100f, Modifier.padding(top = 6.dp, bottom = GpSpace.md), color = GpColor.Success)
            Row {
                GpStat("${r.clientes}", "Pedidos", Modifier.weight(1f))
                GpStat("${r.atendidos}", "Cerrados", Modifier.weight(1f), valueColor = GpColor.Success)
                GpStat("${r.pendientes}", if (r.pendientes == 1) "Pendiente" else "Pendientes", Modifier.weight(1f))
            }
            if (r.cargaInicialKg > 0) {
                GpSeparator(Modifier.padding(vertical = GpSpace.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Carga pendiente", style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.weight(1f))
                    Text("${Formato.kg(r.cargaPendienteKg).removeSuffix(" kg")} / ${Formato.kg(r.cargaInicialKg)}",
                        style = GpType.numeric, color = GpColor.Foreground)
                }
            }
        }
    }

    @Composable
    private fun SinDespacho(titulo: String, detalle: String) {
        GpCard(contentPadding = PaddingValues(0.dp)) {
            GpEmptyState(R.drawable.lucide_package, titulo, detalle, action = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.lucide_refresh_cw), null, tint = GpColor.MutedForeground, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Actualización automática", style = GpType.caption, color = GpColor.MutedForeground)
                }
            })
        }
    }
}
