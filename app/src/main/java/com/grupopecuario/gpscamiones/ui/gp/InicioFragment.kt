package com.grupopecuario.gpscamiones.ui.gp

import androidx.compose.foundation.Image
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.OrigenDespacho
import com.grupopecuario.gpscamiones.despacho.ResumenDespacho
import com.grupopecuario.gpscamiones.ui.ds.GpAlert
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpEmptyState
import com.grupopecuario.gpscamiones.ui.ds.GpIconBox
import com.grupopecuario.gpscamiones.ui.ds.GpIconButton
import com.grupopecuario.gpscamiones.ui.ds.GpKeyValue
import com.grupopecuario.gpscamiones.ui.ds.GpProgress
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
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
                verticalArrangement = Arrangement.spacedBy(GpSpace.lg)
            ) {
                Column {
                    Text("Mi jornada", style = GpType.display, color = GpColor.Foreground)
                    Text(Formato.fechaLarga(), style = GpType.caption, color = GpColor.MutedForeground)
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
                if (datos.alertasSinResponder > 0) {
                    val n = datos.alertasSinResponder
                    GpAlert(
                        if (n == 1) "1 alerta por responder" else "$n alertas por responder",
                        description = "Indique el motivo de la parada cuando sea seguro hacerlo.",
                        tone = GpTone.Warning, icon = R.drawable.lucide_bell,
                        onClick = { principal?.irAAlertas() }
                    )
                }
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
                Image(painterResource(R.drawable.logo_gp), "Grupo Pecuario", modifier = Modifier.size(36.dp))
                Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
                    Text("GP Rutas", style = GpType.subheading, color = GpColor.Foreground, maxLines = 1)
                    Text("Grupo Pecuario", style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1)
                }
                GpIconButton(R.drawable.lucide_bell, "Notificaciones", { NotificacionesActivity.abrir(ctx) }, badge = sinLeer)
            }
            GpSeparator()
        }
    }

    @Composable
    private fun TarjetaVehiculo(datos: EstadoOperativo) {
        val asignado = datos.placa.isNotBlank()
        val accion: (() -> Unit)? = if (!datos.seguimientoActivo) ({ principal?.solicitarInicioSeguimiento() }) else null
        GpCard(onClick = accion) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Vehículo asignado", style = GpType.caption, color = GpColor.MutedForeground)
                    Text(
                        if (asignado) datos.placa else "Sin asignar",
                        style = GpType.metric, color = GpColor.Foreground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 2.dp)
                    )
                    EstadoEnvio(datos)
                }
                Icon(painterResource(R.drawable.lucide_truck), null, tint = GpColor.Foreground, modifier = Modifier.size(28.dp))
            }
            if (!asignado) {
                Text(
                    "Comuníquese con Distribución para que asignen un camión a este celular.",
                    style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.sm)
                )
            }
        }
    }

    /** Estado del GPS y del último envío a la web, en una línea discreta. */
    @Composable
    private fun EstadoEnvio(datos: EstadoOperativo) {
        val (color, estado) = when {
            !datos.seguimientoActivo -> GpColor.Danger to (datos.motivoGpsInactivo ?: "Seguimiento GPS inactivo")
            datos.conexion == EstadoOperativo.Conexion.SIN_INTERNET -> GpColor.Warning to "Sin internet"
            datos.conexion == EstadoOperativo.Conexion.ENVIO_DETENIDO -> GpColor.Danger to "Envío detenido"
            else -> GpColor.Success to "GPS activo"
        }
        val detalle = when {
            !datos.seguimientoActivo -> "toca para activar"
            datos.conexion != EstadoOperativo.Conexion.CONECTADO && datos.pendientesEnvio > 0 -> "${datos.pendientesEnvio} por enviar"
            datos.ultimoEnvioMs > 0 -> "enviado ${Formato.hace(datos.ultimoEnvioMs)}"
            else -> null
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            GpStatusDot(color, pulse = color == GpColor.Success, size = 6.dp)
            Text(
                if (detalle != null) "$estado · $detalle" else estado,
                style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }

    // ---------- Despacho ----------

    @Composable
    private fun Despacho(datos: EstadoOperativo) {
        val d = datos.despacho
        val r = datos.resumen
        val (chip, variante) = when {
            d is EstadoDespacho.Error -> "Sin conexión" to GpBadgeVariant.Danger
            d !is EstadoDespacho.Disponible || r == null -> "En espera" to GpBadgeVariant.Secondary
            r.pendientes == 0 && r.clientes > 0 -> "Completado" to GpBadgeVariant.Success
            else -> "En curso" to GpBadgeVariant.Info
        }
        Column(verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
            GpSectionHeader("Despacho de hoy") { GpBadge(chip, variante, dot = true) }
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
                    Avance(d.despacho.id, r)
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
                            NumeroOrden(proximo.orden)
                            Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
                                Text(proximo.clienteNombre, style = GpType.subheading, color = GpColor.Foreground,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                proximo.direccion?.let {
                                    Text(it, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                val pedidos = proximo.pedidos.size
                                if (pedidos > 0) {
                                    Text("$pedidos ${if (pedidos == 1) "pedido" else "pedidos"} · ${Formato.kg(proximo.pesoKg)}",
                                        style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.padding(top = 2.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(GpSpace.md))
                        GpButton("Ver cliente", { DestinoActivity.abrir(ctx, proximo.id) }, icon = R.drawable.lucide_navigation, fullWidth = true)
                    }
                }
            } else if (r.clientes > 0) {
                GpAlert("Ruta completada", description = "Todos los clientes del despacho fueron atendidos.",
                    tone = GpTone.Success, icon = R.drawable.lucide_circle_check, onClick = { principal?.irAMiRuta() })
            }
        }
    }

    @Composable
    private fun Avance(codigo: String, r: ResumenDespacho) {
        GpCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(codigo, style = GpType.numeric, color = GpColor.MutedForeground, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${r.porcentajeAvance}%", style = GpType.numeric, color = GpColor.Foreground, modifier = Modifier.padding(start = GpSpace.sm))
            }
            GpProgress(r.porcentajeAvance / 100f, Modifier.padding(top = GpSpace.sm, bottom = GpSpace.lg))
            Row {
                GpStat("${r.clientes}", "Clientes", Modifier.weight(1f))
                GpStat("${r.atendidos}", "Atendidos", Modifier.weight(1f))
                GpStat("${r.pendientes}", "Pendientes", Modifier.weight(1f))
            }
            if (r.cargaInicialKg > 0) {
                GpSeparator(Modifier.padding(vertical = GpSpace.md))
                GpKeyValue("Carga inicial", Formato.kg(r.cargaInicialKg))
                GpKeyValue("Carga pendiente", Formato.kg(r.cargaPendienteKg))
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
