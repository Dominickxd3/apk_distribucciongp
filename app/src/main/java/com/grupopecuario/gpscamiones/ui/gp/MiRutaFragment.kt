package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.EstadoDestino
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonSize
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpEmptyState
import com.grupopecuario.gpscamiones.ui.ds.GpIconBox
import com.grupopecuario.gpscamiones.ui.ds.GpIconButton
import com.grupopecuario.gpscamiones.ui.ds.GpProgress
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType

/** Mi ruta: resumen del despacho y clientes en orden de visita, con filtro. */
class MiRutaFragment : PantallaGp<EstadoOperativo>() {

    override fun cargar(context: Context) = EstadoOperativo.cargar(context)

    private val actualizando = mutableStateOf(false)

    private fun actualizar() {
        if (actualizando.value) return
        actualizando.value = true
        forzarConsultaWeb { ok ->
            actualizando.value = false
            context?.let {
                Toast.makeText(it, if (ok) "Ruta actualizada" else motivoFallo(it), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun motivoFallo(context: Context): String =
        if (!OperacionRepository.hayInternet(context)) "Este celular no tiene internet. Revisa el Wi-Fi, el saldo o el plan de datos."
        else OperacionRepository.getInstance(context).ultimoError.ifBlank { "Sin conexión con Distribución. Intenta en un momento." }

    private enum class Filtro(val texto: String) { TODOS("Todos"), PENDIENTES("Pendientes"), ATENDIDOS("Cerrados") }

    @Composable
    override fun Contenido(datos: EstadoOperativo) {
        val ctx = LocalContext.current
        val d = datos.despacho
        val destinos = (d as? EstadoDespacho.Disponible)?.despacho?.destinos.orEmpty().sortedBy { it.orden }
        var filtro by rememberSaveable { mutableStateOf(Filtro.TODOS) }
        val estado = { x: Destino -> datos.estados[x.id] ?: EstadoDestino.PENDIENTE }
        var busqueda by rememberSaveable { mutableStateOf("") }
        val visibles = when (filtro) {
            Filtro.TODOS -> if ((d as? EstadoDespacho.Disponible)?.despacho?.ordenLibre == true) destinos.sortedBy { estado(it).atendido } else destinos
            Filtro.PENDIENTES -> destinos.filter { !estado(it).atendido }
            Filtro.ATENDIDOS -> destinos.filter { estado(it).atendido }
        }.filter { coincide(it, busqueda) }

        Column(Modifier.fillMaxSize().background(GpColor.Background)) {
            GpTopBar("Mi ruta", subtitle = Formato.fechaLarga()) {
                GpIconButton(R.drawable.lucide_refresh_cw, "Actualizar ruta", { actualizar() },
                    variant = GpButtonVariant.Ghost, iconModifier = Modifier.girando())
            }
            LazyColumn(
                Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(GpSpace.gutter),
                verticalArrangement = Arrangement.spacedBy(GpSpace.md)
            ) {
                if (d is EstadoDespacho.Disponible && destinos.isNotEmpty()) {
                    val pendientes = destinos.filter { !estado(it).atendido }
                    item { ResumenRuta(d.despacho.numero ?: d.despacho.etiqueta, datos.placa, destinos.size, pendientes, destinos.all { !estado(it).atendido || estado(it) == EstadoDestino.ENTREGADO }) }
                    item {
                        Filtros(filtro, mapOf(Filtro.TODOS to destinos.size, Filtro.PENDIENTES to pendientes.size,
                            Filtro.ATENDIDOS to destinos.size - pendientes.size)) { filtro = it }
                    }
                    item {
                        CampoTexto(busqueda, { busqueda = it.take(60) }, "Buscar cliente o pedido...", "Buscar cliente o pedido")
                    }
                    if (visibles.isEmpty()) {
                        item {
                            Text(
                                when {
                                    busqueda.isNotBlank() -> "Ningún pedido coincide con la búsqueda."
                                    filtro == Filtro.PENDIENTES -> "No quedan pedidos pendientes."
                                    else -> "Aún no cerraste ningún pedido."
                                },
                                style = GpType.bodySm, color = GpColor.MutedForeground, textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(GpSpace.xxl)
                            )
                        }
                    }
                    items(visibles, key = { it.id }) { destino ->
                        FilaDestino(destino, estado(destino), { DestinoActivity.abrir(ctx, destino.id) }) {
                            if (estado(destino) == EstadoDestino.LLEGADA_REGISTRADA) EntregaActivity.abrir(ctx, destino.id)
                            else DestinoActivity.abrir(ctx, destino.id)
                        }
                    }
                    if (visibles.isNotEmpty()) item {
                        Text("Mostrando pedidos de la jornada", style = GpType.caption, color = GpColor.MutedForeground,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    item { VehiculoEnEspera(datos.placa) }
                    item {
                        when (d) {
                            is EstadoDespacho.SinVehiculo -> SinRuta(
                                "Sin vehículo asignado",
                                "Distribución debe asignar un camión a este celular."
                            )
                            is EstadoDespacho.Disponible -> SinRuta(
                                "Aún no hay pedidos en tu camión",
                                "Tu salida está confirmada. Los pedidos aparecerán aquí cuando Distribución los ponga en el camión."
                            )
                            is EstadoDespacho.Error -> SinRuta("No se pudo obtener la ruta", d.mensaje)
                            else -> SinRuta(
                                "Sin pedidos asignados",
                                "Aparecerán aquí al momento cuando Distribución los ponga en tu camión."
                            )
                        }
                    }
                }
            }
        }
    }

    /** Gira el ícono de actualizar mientras consulta la web. */
    @Composable
    private fun Modifier.girando(): Modifier {
        if (!actualizando.value) return this
        val giro = rememberInfiniteTransition(label = "giro")
        val angulo by giro.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angulo")
        return this.rotate(angulo)
    }

    // ---------- Con ruta ----------

    private fun coincide(d: Destino, busqueda: String): Boolean {
        val texto = simple(busqueda).ifBlank { return true }
        return texto in simple(d.clienteNombre) || d.pedidos.any { texto in simple(it.numero) } || d.guias.any { texto in simple(it.numero) }
    }

    private fun simple(t: String) = java.text.Normalizer.normalize(t.trim(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase()

    @Composable
    private fun ResumenRuta(codigo: String, placa: String, total: Int, pendientes: List<Destino>, soloEntregados: Boolean) {
        val cerrados = total - pendientes.size
        GpCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GpIconBox(R.drawable.lucide_truck, tone = GpTone.Neutral, size = 36.dp)
                Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
                    Text(placa.ifBlank { "Sin placa" }, style = GpType.heading, color = GpColor.Foreground, maxLines = 1)
                    Text(codigo, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("$cerrados/$total", style = GpType.heading, color = GpColor.Foreground)
            }
            GpProgress(if (total == 0) 0f else cerrados.toFloat() / total, Modifier.padding(top = GpSpace.md), color = GpColor.Success)
            Row(Modifier.padding(top = GpSpace.sm)) {
                Text("$cerrados ${if (soloEntregados) "entregado" else "cerrado"}${if (cerrados == 1) "" else "s"}", style = GpType.caption,
                    color = GpColor.Success, modifier = Modifier.weight(1f))
                Text("${pendientes.size} ${if (pendientes.size == 1) "pendiente" else "pendientes"} · ${Formato.kg(pendientes.sumOf { it.pesoKg })}",
                    style = GpType.caption, color = GpColor.MutedForeground)
            }
        }
    }

    @Composable
    private fun Filtros(elegido: Filtro, cantidades: Map<Filtro, Int>, alElegir: (Filtro) -> Unit) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GpSpace.xs)) {
            Filtro.entries.forEach { f ->
                val activo = f == elegido
                Box(
                    Modifier.clip(RoundedCornerShape(24.dp))
                        .background(if (activo) GpColor.Border else GpColor.Background)
                        .clickable { alElegir(f) }
                        .semantics { role = Role.Tab; selected = activo }
                        .heightIn(min = 48.dp).padding(horizontal = GpSpace.md),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${f.texto} ${cantidades[f] ?: 0}", style = GpType.label, maxLines = 1,
                        color = if (activo) GpColor.Foreground else GpColor.MutedForeground)
                }
            }
        }
    }

    @Composable
    private fun FilaDestino(destino: Destino, estado: EstadoDestino, alPulsar: () -> Unit, alActuar: () -> Unit) {
        GpCard(onClick = alPulsar, contentPadding = PaddingValues(GpSpace.md)) {
            Row(verticalAlignment = Alignment.Top) {
                MarcaOrden(destino.orden, estado)
                Column(Modifier.weight(1f).padding(horizontal = GpSpace.sm), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(destino.clienteNombre, style = GpType.subheading, color = GpColor.Foreground,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.lucide_map_pin), null, tint = GpColor.MutedForeground, modifier = Modifier.size(12.dp))
                        Text(destino.direccion ?: "Dirección no registrada", style = GpType.caption, color = GpColor.MutedForeground,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = GpSpace.xs))
                    }
                    Text(tituloPedido(destino).removePrefix("Pedido ") + if (destino.pesoKg > 0) " · ${Formato.kg(destino.pesoKg)}" else "",
                        style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(R.drawable.lucide_chevron_right), null, tint = GpColor.MutedForeground, modifier = Modifier.size(18.dp))
            }
            GpSeparator(Modifier.padding(top = GpSpace.md, bottom = GpSpace.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EtiquetaEstadoDestino(estado)
                Spacer(Modifier.weight(1f))
                val (texto, variante) = when {
                    estado.atendido -> "Ver detalle" to GpButtonVariant.Secondary
                    estado == EstadoDestino.LLEGADA_REGISTRADA -> "Registrar entrega" to GpButtonVariant.Primary
                    else -> "Ver pedido" to GpButtonVariant.Outline
                }
                GpButton(texto, alActuar, variant = variante, size = GpButtonSize.Sm, trailingIcon = R.drawable.lucide_arrow_right)
            }
        }
    }

    /** Número del pedido; los cerrados muestran un ícono de estado (no solo color). */
    @Composable
    private fun MarcaOrden(orden: Int, estado: EstadoDestino) {
        when (estado) {
            EstadoDestino.ENTREGADO -> GpIconBox(R.drawable.lucide_check, tone = GpTone.Success, size = 32.dp)
            EstadoDestino.RECHAZADO, EstadoDestino.NO_REALIZADO -> GpIconBox(R.drawable.lucide_x, tone = GpTone.Danger, size = 32.dp)
            EstadoDestino.PARCIAL -> GpIconBox(R.drawable.lucide_circle_alert, tone = GpTone.Warning, size = 32.dp)
            else -> Box(Modifier.size(32.dp).background(GpColor.Foreground, RoundedCornerShape(GpRadius.md)), contentAlignment = Alignment.Center) {
                Text("%02d".format(orden), style = GpType.numeric, color = GpColor.Surface)
            }
        }
    }

    // ---------- Sin ruta ----------

    @Composable
    private fun VehiculoEnEspera(placa: String) {
        GpCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GpIconBox(R.drawable.lucide_truck)
                Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
                    Text("Vehículo", style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1)
                    Text(placa.ifBlank { "Sin asignar" }, style = GpType.subheading, color = GpColor.Foreground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                GpBadge("En espera", GpBadgeVariant.Secondary, dot = true)
            }
        }
    }

    @Composable
    private fun SinRuta(titulo: String, detalle: String) {
        GpCard(contentPadding = PaddingValues(0.dp)) {
            GpEmptyState(R.drawable.lucide_route, titulo, detalle, action = {
                GpButton(
                    if (actualizando.value) "Actualizando…" else "Actualizar ruta", { actualizar() },
                    icon = R.drawable.lucide_refresh_cw, loading = actualizando.value, size = GpButtonSize.Sm,
                    variant = GpButtonVariant.Outline
                )
            })
        }
    }
}

@Composable
fun EtiquetaEstadoDestino(estado: EstadoDestino) {
    val variante = when (estado) {
        EstadoDestino.ENTREGADO -> GpBadgeVariant.Success
        EstadoDestino.SIGUIENTE -> GpBadgeVariant.Default
        EstadoDestino.LLEGADA_REGISTRADA -> GpBadgeVariant.Info
        EstadoDestino.PARCIAL -> GpBadgeVariant.Warning
        EstadoDestino.RECHAZADO, EstadoDestino.NO_REALIZADO -> GpBadgeVariant.Danger
        EstadoDestino.PENDIENTE -> GpBadgeVariant.Outline
    }
    GpBadge(estado.etiqueta, variante)
}
