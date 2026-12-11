package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            Encabezado(
                titulo = "Mi ruta",
                subtitulo = if (destinos.isEmpty()) null else "${destinos.size} clientes asignados"
            )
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
    Tarjeta(alPulsar = alPulsar) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "%02d · %s".format(destino.orden, destino.clienteNombre),
                fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = GpColores.TextoSecundario, modifier = Modifier.size(22.dp))
        }
        Text(destino.direccion ?: "Dirección no registrada", fontSize = 14.sp, color = GpColores.TextoSecundario)
        val partes = buildList {
            if (destino.pedidos.isNotEmpty()) add("${destino.pedidos.size} ${if (destino.pedidos.size == 1) "pedido" else "pedidos"}")
            if (destino.guias.isNotEmpty()) add("${destino.guias.size} ${if (destino.guias.size == 1) "guía" else "guías"}")
            if (destino.pesoKg > 0) add(Formato.kg(destino.pesoKg))
        }
        if (partes.isNotEmpty()) Text(partes.joinToString(" · "), fontSize = 14.sp)
        EtiquetaEstadoDestino(estado)
    }
}
