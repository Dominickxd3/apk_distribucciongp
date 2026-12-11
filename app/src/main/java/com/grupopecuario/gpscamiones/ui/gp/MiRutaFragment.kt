package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.EstadoDestino

/** Mi ruta: clientes del despacho en orden de visita. */
class MiRutaFragment : PantallaGp<EstadoOperativo>() {

    override fun cargar(context: Context) = EstadoOperativo.cargar(context)

    @Composable
    override fun Contenido(datos: EstadoOperativo) {
        val ctx = LocalContext.current
        val d = datos.despacho
        Column(Modifier.fillMaxSize().background(GpColores.Fondo)) {
            val destinos = (d as? EstadoDespacho.Disponible)?.despacho?.destinos.orEmpty().sortedBy { it.orden }
            val atendidos = destinos.count { (datos.estados[it.id] ?: EstadoDestino.PENDIENTE).atendido }
            Encabezado(
                titulo = "Mi ruta",
                subtitulo = if (destinos.isEmpty()) null else "$atendidos de ${destinos.size} clientes atendidos"
            ) {
                if (destinos.isNotEmpty()) {
                    BarraAvance(atendidos.toFloat() / destinos.size, Modifier.padding(top = 8.dp), Color(0xFF4ADE80), Color.White.copy(alpha = .18f))
                }
            }
            when (d) {
                is EstadoDespacho.Disponible -> LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(destinos, key = { it.id }) { destino ->
                        FilaDestino(destino, datos.estados[destino.id] ?: EstadoDestino.PENDIENTE) {
                            DestinoActivity.abrir(ctx, destino.id)
                        }
                    }
                }
                is EstadoDespacho.SinVehiculo -> MensajeEstado("Sin vehículo asignado",
                    "Comuníquese con el área de Distribución.", R.drawable.ic_truck)
                is EstadoDespacho.SinDespacho -> MensajeEstado("Sin clientes asignados",
                    "Cuando Distribución asigne el despacho, los clientes aparecerán aquí.", R.drawable.ic_route)
                is EstadoDespacho.Error -> MensajeEstado("No se pudo obtener la ruta", d.mensaje, R.drawable.ic_warning)
            }
        }
    }
}

@Composable
fun EtiquetaEstadoDestino(estado: EstadoDestino) {
    when (estado) {
        EstadoDestino.ENTREGADO -> Etiqueta(estado.etiqueta, GpColores.Verde, GpColores.VerdeFondo)
        EstadoDestino.SIGUIENTE -> Etiqueta(estado.etiqueta, GpColores.Naranja, GpColores.AmbarFondo)
        EstadoDestino.LLEGADA_REGISTRADA -> Etiqueta(estado.etiqueta, GpColores.PetroleoClaro, GpColores.Contenedor)
        EstadoDestino.PARCIAL -> Etiqueta(estado.etiqueta, GpColores.Ambar, GpColores.AmbarFondo)
        EstadoDestino.RECHAZADO, EstadoDestino.NO_REALIZADO -> Etiqueta(estado.etiqueta, GpColores.Rojo, GpColores.RojoFondo)
        EstadoDestino.PENDIENTE -> Etiqueta(estado.etiqueta, GpColores.Neutro, GpColores.NeutroFondo)
    }
}

@Composable
private fun FilaDestino(destino: Destino, estado: EstadoDestino, alPulsar: () -> Unit) {
    val siguiente = estado == EstadoDestino.SIGUIENTE
    val atendido = estado.atendido
    Tarjeta(alPulsar = alPulsar) {
        Row(verticalAlignment = Alignment.Top) {
            when {
                atendido -> NumeroOrden(destino.orden, GpColores.Verde, GpColores.VerdeFondo)
                siguiente -> NumeroOrden(destino.orden, Color.White, GpColores.Petroleo)
                else -> NumeroOrden(destino.orden)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    destino.clienteNombre,
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (atendido) GpColores.TextoSecundario else GpColores.Texto
                )
                LineaIcono(R.drawable.ic_place, destino.direccion ?: "Dirección no registrada")
                val partes = buildList {
                    if (destino.pedidos.isNotEmpty()) add("${destino.pedidos.size} ${if (destino.pedidos.size == 1) "pedido" else "pedidos"}")
                    if (destino.guias.isNotEmpty()) add("${destino.guias.size} ${if (destino.guias.size == 1) "guía" else "guías"}")
                    if (destino.pesoKg > 0) add(Formato.kg(destino.pesoKg))
                }
                if (partes.isNotEmpty()) Text(partes.joinToString(" · "), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                EtiquetaEstadoDestino(estado)
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = GpColores.TextoSecundario,
                modifier = Modifier.padding(top = 8.dp).size(22.dp))
        }
    }
}
