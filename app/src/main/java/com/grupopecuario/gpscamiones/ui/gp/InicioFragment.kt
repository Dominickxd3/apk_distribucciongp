package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
                antetitulo = "Grupo Pecuario",
                titulo = datos.placa.ifBlank { "Sin vehículo" },
                subtitulo = Formato.fechaLarga()
            ) {
                Text(
                    datos.conexion.texto,
                    fontSize = 13.sp,
                    color = if (datos.conexion == EstadoOperativo.Conexion.CONECTADO) Color(0xFF86EFAC) else Color(0xFFFCD34D)
                )
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!datos.seguimientoActivo) {
                    Tarjeta {
                        Etiqueta("Seguimiento GPS inactivo", GpColores.Rojo, GpColores.RojoFondo)
                        Text(
                            "El seguimiento corporativo autorizado registra la ubicación del vehículo durante la jornada.",
                            fontSize = 14.sp, color = GpColores.TextoSecundario
                        )
                        BotonPrincipal("Activar seguimiento") { (activity as? MainActivity)?.solicitarInicioSeguimiento() }
                    }
                }
                if (datos.alertasSinResponder > 0) {
                    Tarjeta(alPulsar = { (activity as? MainActivity)?.irAAlertas() }) {
                        Etiqueta("Alertas por responder: ${datos.alertasSinResponder}", GpColores.Ambar, GpColores.AmbarFondo)
                        Text("Indique el motivo de las paradas prolongadas cuando sea seguro hacerlo.",
                            fontSize = 14.sp, color = GpColores.TextoSecundario)
                    }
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
                    is EstadoDespacho.Error -> MensajeEstado(
                        "No se pudo obtener el despacho",
                        d.mensaje,
                        R.drawable.ic_warning
                    )
                    is EstadoDespacho.Disponible -> ResumenDelDespacho(datos, d) { destinoId ->
                        DestinoActivity.abrir(ctx, destinoId)
                    }
                }
            }
        }
    }

    @Composable
    private fun ResumenDelDespacho(datos: EstadoOperativo, d: EstadoDespacho.Disponible, abrir: (String) -> Unit) {
        val r = datos.resumen ?: return
        if (d.despacho.origen == OrigenDespacho.DEMOSTRACION) {
            Etiqueta("Datos de demostración — no son reales", GpColores.Rojo, GpColores.RojoFondo)
        }
        Tarjeta {
            Text("DESPACHO DEL DÍA", fontSize = 12.sp, color = GpColores.TextoSecundario, fontWeight = FontWeight.SemiBold)
            Text(d.despacho.id, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Dato("Clientes", r.clientes.toString(), Modifier.weight(1f))
                Dato("Atendidos", r.atendidos.toString(), Modifier.weight(1f))
                Dato("Pendientes", r.pendientes.toString(), Modifier.weight(1f))
            }
            if (r.cargaInicialKg > 0) {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Dato("Carga inicial", Formato.kg(r.cargaInicialKg), Modifier.weight(1f))
                    Dato("Carga pendiente", Formato.kg(r.cargaPendienteKg), Modifier.weight(1f))
                }
            }
            Text("Avance de entregas · ${r.porcentajeAvance}%", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            LinearProgressIndicator(
                progress = { r.porcentajeAvance / 100f },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = GpColores.Verde,
                trackColor = GpColores.NeutroFondo
            )
        }
        val proximo = r.proximo
        if (proximo != null) {
            Tarjeta {
                Text("Próximo destino", fontSize = 13.sp, color = GpColores.TextoSecundario)
                Text(proximo.clienteNombre, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                proximo.direccion?.let { Text(it, fontSize = 14.sp, color = GpColores.TextoSecundario) }
                val pedidos = proximo.pedidos.size
                if (pedidos > 0) Text("$pedidos ${if (pedidos == 1) "pedido" else "pedidos"} · ${Formato.kg(proximo.pesoKg)}", fontSize = 14.sp)
                BotonPrincipal("Ver cliente", Modifier.padding(top = 6.dp)) { abrir(proximo.id) }
            }
        } else if (r.clientes > 0) {
            Tarjeta {
                Etiqueta("Ruta completada", GpColores.Verde, GpColores.VerdeFondo)
                Text("Todos los clientes del despacho fueron atendidos.", fontSize = 14.sp)
            }
        }
        if (datos.pendientesEnvio > 0) {
            Text(
                "${datos.pendientesEnvio} registros guardados en el celular, pendientes de envío a la web.",
                fontSize = 13.sp, color = GpColores.TextoSecundario, modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}
