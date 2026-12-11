package com.grupopecuario.gpscamiones.ui.gp

import com.grupopecuario.gpscamiones.ui.ds.GpButtonSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.grupopecuario.gpscamiones.ui.ds.GpTabs
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.datos.EstadoRespuesta
import com.grupopecuario.gpscamiones.datos.ParadaRegistrada
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpEmptyState
import com.grupopecuario.gpscamiones.ui.ds.GpIconBox
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType

/** Bandeja de alertas operativas: paradas prolongadas pendientes, respondidas e historial. */
class AlertasFragment : PantallaGp<List<ParadaRegistrada>>() {

    override fun cargar(context: Context) = RegistroOperativo.getInstance(context).paradasConAlerta()

    @Composable
    override fun Contenido(datos: List<ParadaRegistrada>) {
        val ctx = LocalContext.current
        val ahora = System.currentTimeMillis()
        Column(Modifier.fillMaxSize().background(GpColor.Background)) {
            val pendientes = datos.count { it.estado == EstadoRespuesta.PENDIENTE || it.estado == EstadoRespuesta.SIN_RESPUESTA }
            GpTopBar("Alertas", subtitle = if (pendientes == 0) "Sin alertas por responder" else "$pendientes por responder")
            var pestana by rememberSaveable { mutableIntStateOf(0) }
            GpTabs(
                listOf(if (pendientes > 0) "Pendientes ($pendientes)" else "Pendientes", "Historial"), pestana, { pestana = it },
                Modifier.padding(start = GpSpace.gutter, end = GpSpace.gutter, top = GpSpace.md)
            )
            val lista = datos.filter { (it.estado != EstadoRespuesta.RESPONDIDA) == (pestana == 0) }
            if (lista.isEmpty()) {
                if (pestana == 0) GpEmptyState(R.drawable.lucide_circle_check, "Todo al día",
                    "No hay paradas prolongadas por justificar.")
                else GpEmptyState(R.drawable.lucide_history, "Sin historial",
                    "Las alertas respondidas aparecerán aquí.")
                return@Column
            }
            LazyColumn(contentPadding = PaddingValues(GpSpace.gutter), verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                items(lista, key = { it.stopId }) { p ->
                    val porResponder = p.estado != EstadoRespuesta.RESPONDIDA
                    val (tono, variante, estado) = when (p.estado) {
                        EstadoRespuesta.PENDIENTE -> Triple(GpTone.Warning, GpBadgeVariant.Warning, "Pendiente")
                        EstadoRespuesta.SIN_RESPUESTA -> Triple(GpTone.Danger, GpBadgeVariant.Danger, "Sin respuesta")
                        else -> Triple(GpTone.Success, GpBadgeVariant.Success, "Respondida")
                    }
                    GpCard(onClick = { ResponderParadaActivity.abrir(ctx, p.stopId) }) {
                        Row(verticalAlignment = Alignment.Top) {
                            GpIconBox(if (porResponder) R.drawable.lucide_clock else R.drawable.lucide_check, tone = tono, size = 36.dp)
                            Column(Modifier.weight(1f).padding(start = GpSpace.md), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Parada prolongada", style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
                                    GpBadge(estado, variante, dot = true)
                                }
                                val fin = p.finMs?.let { Formato.hora(it) } ?: "en curso"
                                Text("${Formato.fechaHora(p.inicioMs)} – $fin · ${Formato.duracion(p.duracionSegundos(ahora))}",
                                    style = GpType.caption, color = GpColor.MutedForeground)
                                Text(
                                    p.motivo?.let { "Motivo: ${it.etiqueta}${p.observacion?.let { o -> " — $o" } ?: ""}" } ?: "Motivo sin indicar",
                                    style = GpType.bodySm, color = if (p.motivo != null) GpColor.Foreground else GpColor.MutedForeground
                                )
                            }
                        }
                        if (porResponder) {
                            Spacer(Modifier.height(GpSpace.md))
                            GpButton("Indicar motivo", { ResponderParadaActivity.abrir(ctx, p.stopId) }, size = GpButtonSize.Sm, fullWidth = true)
                        }
                    }
                }
            }
        }
    }
}
