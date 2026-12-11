package com.grupopecuario.gpscamiones.ui.gp

import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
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
                    val (color, fondo, estado) = when (p.estado) {
                        EstadoRespuesta.PENDIENTE -> Triple(GpColores.Naranja, GpColores.AmbarFondo, "Pendiente")
                        EstadoRespuesta.SIN_RESPUESTA -> Triple(GpColores.Rojo, GpColores.RojoFondo, "Sin respuesta")
                        else -> Triple(GpColores.Verde, GpColores.VerdeFondo, "Respondida")
                    }
                    Tarjeta(alPulsar = { ResponderParadaActivity.abrir(ctx, p.stopId) }) {
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(40.dp).background(fondo, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_bell), null, tint = color, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Parada prolongada", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Etiqueta(estado, color, fondo)
                                }
                                val fin = p.finMs?.let { Formato.hora(it) } ?: "en curso"
                                Text("${Formato.fechaHora(p.inicioMs)} – $fin · ${Formato.duracion(p.duracionSegundos(ahora))}",
                                    fontSize = 14.sp, color = GpColores.TextoSecundario)
                                Text(
                                    p.motivo?.let { "Motivo: ${it.etiqueta}${p.observacion?.let { o -> " — $o" } ?: ""}" } ?: "Motivo sin indicar",
                                    fontSize = 14.sp, fontWeight = if (p.motivo != null) FontWeight.Medium else FontWeight.Normal
                                )
                            }
                        }
                        if (porResponder) {
                            BotonPrincipal("Indicar motivo", Modifier.padding(top = 6.dp)) { ResponderParadaActivity.abrir(ctx, p.stopId) }
                        }
                    }
                }
            }
        }
    }
}
