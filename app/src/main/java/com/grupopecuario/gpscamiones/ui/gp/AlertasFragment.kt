package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.datos.EstadoRespuesta
import com.grupopecuario.gpscamiones.datos.ParadaRegistrada
import com.grupopecuario.gpscamiones.datos.RegistroOperativo

/** Bandeja de notificaciones operativas: alertas pendientes, respondidas e historial. */
class AlertasFragment : PantallaGp<List<ParadaRegistrada>>() {

    override fun cargar(context: Context) = RegistroOperativo.getInstance(context).paradasConAlerta()

    @Composable
    override fun Contenido(datos: List<ParadaRegistrada>) {
        val ctx = LocalContext.current
        val ahora = System.currentTimeMillis()
        Column(Modifier.fillMaxSize().background(GpColores.Fondo)) {
            val pendientes = datos.count { it.estado == EstadoRespuesta.PENDIENTE || it.estado == EstadoRespuesta.SIN_RESPUESTA }
            Encabezado(
                titulo = "Notificaciones",
                subtitulo = if (pendientes == 0) "Sin alertas por responder" else "$pendientes por responder"
            )
            if (datos.isEmpty()) {
                MensajeEstado("Sin alertas", "Aquí aparecerán las paradas prolongadas y las solicitudes de justificación.", R.drawable.ic_bell)
                return@Column
            }
            LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(datos, key = { it.stopId }) { p ->
                    val porResponder = p.estado != EstadoRespuesta.RESPONDIDA
                    Tarjeta(alPulsar = { ResponderParadaActivity.abrir(ctx, p.stopId) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Parada prolongada", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            when (p.estado) {
                                EstadoRespuesta.PENDIENTE -> Etiqueta("Pendiente", GpColores.Naranja, GpColores.AmbarFondo)
                                EstadoRespuesta.SIN_RESPUESTA -> Etiqueta("Sin respuesta", GpColores.Rojo, GpColores.RojoFondo)
                                EstadoRespuesta.RESPONDIDA -> Etiqueta("Respondida", GpColores.Verde, GpColores.VerdeFondo)
                                EstadoRespuesta.NO_REQUERIDA -> Unit
                            }
                        }
                        val fin = p.finMs?.let { Formato.hora(it) } ?: "en curso"
                        Text("${Formato.fechaHora(p.inicioMs)} – $fin · ${Formato.duracion(p.duracionSegundos(ahora))}",
                            fontSize = 14.sp, color = GpColores.TextoSecundario)
                        Text("Motivo: ${p.motivo?.etiqueta ?: "Desconocido"}${p.observacion?.let { " — $it" } ?: ""}", fontSize = 14.sp)
                        if (porResponder) Text("Toque para indicar el motivo", fontSize = 13.sp, color = GpColores.PetroleoClaro)
                    }
                }
            }
        }
    }
}
