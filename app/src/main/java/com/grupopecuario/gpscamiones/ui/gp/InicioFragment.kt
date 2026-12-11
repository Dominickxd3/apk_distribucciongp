package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.OrigenDespacho

/** Inicio operativo: vehículo, despacho del día, avance y próximo destino. */
class InicioFragment : PantallaGp<EstadoOperativo>() {

    override fun cargar(context: Context) = EstadoOperativo.cargar(context)

    @Composable
    override fun Contenido(datos: EstadoOperativo) {
        val ctx = LocalContext.current
        Column(Modifier.fillMaxSize().background(GpColores.Fondo).verticalScroll(rememberScrollState())) {
            Encabezado(
                antetitulo = "Grupo Pecuario · GP Rutas",
                titulo = datos.placa.ifBlank { "Sin vehículo" },
                subtitulo = Formato.fechaLarga()
            ) { ChipConexion(datos.conexion) }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!datos.seguimientoActivo) {
                    Aviso(
                        icono = R.drawable.ic_warning,
                        titulo = "Seguimiento GPS inactivo",
                        detalle = "Actívelo para registrar el recorrido del vehículo durante la jornada.",
                        color = GpColores.Rojo, fondo = GpColores.RojoFondo,
                        accion = "Activar seguimiento"
                    ) { (activity as? MainActivity)?.solicitarInicioSeguimiento() }
                }
                if (datos.alertasSinResponder > 0) {
                    val n = datos.alertasSinResponder
                    Aviso(
                        icono = R.drawable.ic_bell,
                        titulo = if (n == 1) "1 alerta por responder" else "$n alertas por responder",
                        detalle = "Indique el motivo de la parada cuando sea seguro hacerlo.",
                        color = GpColores.Ambar, fondo = GpColores.AmbarFondo,
                        accion = null
                    ) { (activity as? MainActivity)?.irAAlertas() }
                }
                when (val d = datos.despacho) {
                    is EstadoDespacho.SinVehiculo -> MensajeEstado(
                        "Sin vehículo asignado",
                        "Este celular aún no está asignado a un vehículo. Comuníquese con el área de Distribución.",
                        R.drawable.ic_truck
                    )
                    is EstadoDespacho.SinDespacho -> MensajeEstado(
                        "Sin despacho asignado",
                        "Todavía no hay clientes asignados para hoy. La información se actualiza automáticamente.",
                        R.drawable.ic_route
                    )
                    is EstadoDespacho.Error -> MensajeEstado("No se pudo obtener el despacho", d.mensaje, R.drawable.ic_warning)
                    is EstadoDespacho.Disponible -> ResumenDelDespacho(datos, d) { destinoId ->
                        DestinoActivity.abrir(ctx, destinoId)
                    }
                }
            }
        }
    }

    /** Aviso con franja de color: ícono, título, explicación y acción opcional. */
    @Composable
    private fun Aviso(
        icono: Int, titulo: String, detalle: String, color: Color, fondo: Color,
        accion: String?, alPulsar: () -> Unit
    ) {
        Column(
            Modifier.fillMaxWidth().background(fondo, RoundedCornerShape(14.dp))
                .let { if (accion == null) it.clickable(onClick = alPulsar) else it }
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icono), null, tint = color, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(titulo, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.weight(1f))
                if (accion == null) Icon(painterResource(R.drawable.ic_chevron_right), null, tint = color, modifier = Modifier.size(22.dp))
            }
            Text(detalle, fontSize = 14.sp, color = GpColores.Texto)
            if (accion != null) {
                Button(
                    onClick = alPulsar,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = color)
                ) { Text(accion, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    @Composable
    private fun ResumenDelDespacho(datos: EstadoOperativo, d: EstadoDespacho.Disponible, abrir: (String) -> Unit) {
        val r = datos.resumen ?: return
        if (d.despacho.origen == OrigenDespacho.DEMOSTRACION) {
            Etiqueta("Datos de demostración — no son reales", GpColores.Rojo, GpColores.RojoFondo)
        }

        val proximo = r.proximo
        if (proximo != null) {
            // Lo más importante para el conductor: a dónde ir ahora
            Column(
                Modifier.fillMaxWidth().background(GpColores.Petroleo, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumeroOrden(proximo.orden, color = Color.White, fondo = Color.White.copy(alpha = .16f))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("PRÓXIMO DESTINO", fontSize = 12.sp, color = Color.White.copy(alpha = .75f), fontWeight = FontWeight.SemiBold)
                        Text(proximo.clienteNombre, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                proximo.direccion?.let {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(painterResource(R.drawable.ic_place), null, tint = Color.White.copy(alpha = .8f),
                            modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(it, fontSize = 14.sp, color = Color.White.copy(alpha = .9f))
                    }
                }
                val pedidos = proximo.pedidos.size
                if (pedidos > 0) {
                    Text("$pedidos ${if (pedidos == 1) "pedido" else "pedidos"} · ${Formato.kg(proximo.pesoKg)}",
                        fontSize = 14.sp, color = Color.White.copy(alpha = .9f))
                }
                Button(
                    onClick = { abrir(proximo.id) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(top = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = GpColores.Petroleo)
                ) { Text("Ver cliente", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
        } else if (r.clientes > 0) {
            Aviso(R.drawable.ic_route, "Ruta completada", "Todos los clientes del despacho fueron atendidos.",
                GpColores.Verde, GpColores.VerdeFondo, accion = null) { }
        }

        Tarjeta {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Despacho del día", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(d.despacho.id, fontSize = 12.sp, color = GpColores.TextoSecundario)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BloqueCifra("Clientes", r.clientes.toString(), Modifier.weight(1f))
                BloqueCifra("Atendidos", r.atendidos.toString(), Modifier.weight(1f), GpColores.Verde, GpColores.VerdeFondo)
                BloqueCifra("Pendientes", r.pendientes.toString(), Modifier.weight(1f), GpColores.Ambar, GpColores.AmbarFondo)
            }
            if (r.cargaInicialKg > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BloqueCifra("Carga inicial", Formato.kg(r.cargaInicialKg), Modifier.weight(1f), GpColores.Texto, GpColores.NeutroFondo)
                    BloqueCifra("Por entregar", Formato.kg(r.cargaPendienteKg), Modifier.weight(1f), GpColores.Texto, GpColores.NeutroFondo)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text("Avance de entregas", fontSize = 14.sp, color = GpColores.TextoSecundario, modifier = Modifier.weight(1f))
                Text("${r.atendidos} de ${r.clientes} · ${r.porcentajeAvance}%", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            BarraAvance(r.porcentajeAvance / 100f)
        }

        if (datos.pendientesEnvio > 0) {
            Text(
                "${datos.pendientesEnvio} registros guardados en el celular, pendientes de envío.",
                fontSize = 13.sp, color = GpColores.TextoSecundario, modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}
