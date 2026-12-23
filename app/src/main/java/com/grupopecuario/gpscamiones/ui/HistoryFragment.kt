package com.grupopecuario.gpscamiones.ui

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.GPSDatabaseHelper
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.RegistroUbicacion
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpEmptyState
import com.grupopecuario.gpscamiones.ui.ds.GpOverline
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpStat
import com.grupopecuario.gpscamiones.ui.ds.GpTabs
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType
import com.grupopecuario.gpscamiones.ui.gp.Formato
import com.grupopecuario.gpscamiones.ui.gp.PantallaGp
import java.util.Calendar
import java.util.Locale

/** Un punto del historial, o el tiempo sin registros entre dos puntos. */
sealed class ItemHistorial {
    abstract val clave: String
    data class Punto(val registro: RegistroUbicacion) : ItemHistorial() { override val clave get() = registro.id }
    data class Salto(val minutos: Long, val despuesDe: String) : ItemHistorial() { override val clave get() = "salto-$despuesDe" }

    companion object {
        private const val UMBRAL_SALTO_MS = 5 * 60 * 1000L

        /** Intercala un aviso donde pasaron más de 5 minutos. [registros] va del más nuevo al más antiguo. */
        fun conSaltos(registros: List<RegistroUbicacion>): List<ItemHistorial> = buildList {
            registros.forEachIndexed { i, actual ->
                add(Punto(actual))
                val diferencia = registros.getOrNull(i + 1)?.let { actual.fechaGPS - it.fechaGPS } ?: 0L
                if (diferencia > UMBRAL_SALTO_MS) add(Salto(diferencia / 60_000L, actual.id))
            }
        }
    }
}

/** Historial (sección técnica): posiciones guardadas en el celular, por día. */
class HistoryFragment : PantallaGp<HistoryFragment.Datos>() {

    data class Datos(
        val fecha: String,
        val puntos: Int,
        val horario: String,
        val velocidadMaxima: String,
        val items: List<ItemHistorial>
    )

    private companion object {
        const val HOY = 0
        const val AYER = 1
        const val OTRA = 2
        const val MAXIMO = 500
        const val KMH_EN_MOVIMIENTO = 1.5f
    }

    private var pestana by mutableIntStateOf(HOY)
    @Volatile private var fechaElegida: Calendar? = null

    /** Inicio del día elegido en Lima. Hoy y ayer se calculan al leer, por si cambia el día. */
    private fun inicioDelDia(): Calendar = when (pestana) {
        AYER -> Calendar.getInstance(ZONA_LIMA).apply { add(Calendar.DAY_OF_YEAR, -1) }
        OTRA -> (fechaElegida ?: Calendar.getInstance(ZONA_LIMA)).clone() as Calendar
        else -> Calendar.getInstance(ZONA_LIMA)
    }.apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    override fun cargar(context: Context): Datos {
        val dia = inicioDelDia()
        val inicio = dia.timeInMillis
        val fin = (dia.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis - 1
        val registros = GPSDatabaseHelper.getInstance(context).obtenerRegistrosPorRango(inicio, fin, MAXIMO)
        return Datos(
            fecha = fechaLima(inicio, "EEEE d 'de' MMMM").replaceFirstChar { it.uppercase() },
            puntos = registros.size,
            horario = if (registros.isEmpty()) "—"
                else "${fechaLima(registros.last().fechaGPS, "HH:mm")}–${fechaLima(registros.first().fechaGPS, "HH:mm")}",
            velocidadMaxima = registros.mapNotNull { it.velocidad }.maxOrNull()?.let { "%.1f".format(Locale.US, it * 3.6f) } ?: "—",
            items = ItemHistorial.conSaltos(registros)
        )
    }

    @Composable
    override fun Contenido(datos: Datos) {
        Column(Modifier.fillMaxSize().background(GpColor.Background)) {
            GpTopBar("Historial GPS", subtitle = datos.fecha)
            LazyColumn(
                contentPadding = PaddingValues(start = GpSpace.gutter, end = GpSpace.gutter, top = GpSpace.md, bottom = GpSpace.xxl),
                verticalArrangement = Arrangement.spacedBy(GpSpace.sm)
            ) {
                item(key = "filtro") { GpTabs(listOf("Hoy", "Ayer", "Otra fecha"), pestana, ::elegir) }
                item(key = "resumen") {
                    GpCard {
                        Row {
                            GpStat(datos.puntos.toString(), "Puntos", Modifier.weight(0.8f))
                            GpStat(datos.horario, "Horario", Modifier.weight(1.4f))
                            GpStat(datos.velocidadMaxima, "Máx. km/h", Modifier.weight(0.9f))
                        }
                    }
                }
                if (datos.items.isEmpty()) item(key = "vacio") {
                    GpCard {
                        GpEmptyState(R.drawable.lucide_history, "Sin registros",
                            "No hay posiciones guardadas en el celular para esta fecha.")
                    }
                } else {
                    item(key = "titulo") {
                        GpOverline(if (datos.puntos >= MAXIMO) "Últimas $MAXIMO posiciones" else "Posiciones")
                    }
                    items(datos.items, key = { it.clave }, contentType = { it is ItemHistorial.Punto }) { item ->
                        when (item) {
                            is ItemHistorial.Punto -> Punto(item.registro)
                            is ItemHistorial.Salto -> Salto(item.minutos)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Punto(r: RegistroUbicacion) {
        val kmh = (r.velocidad ?: 0f) * 3.6f
        val enMovimiento = kmh > KMH_EN_MOVIMIENTO
        GpCard(contentPadding = PaddingValues(horizontal = GpSpace.lg, vertical = GpSpace.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(if (enMovimiento) R.drawable.lucide_navigation else R.drawable.lucide_pause), null,
                    tint = if (enMovimiento) GpColor.Success else GpColor.MutedForeground, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f).padding(horizontal = GpSpace.md)) {
                    Text(fechaLima(r.fechaGPS, "HH:mm:ss"), style = GpType.numeric, color = GpColor.Foreground)
                    Text("%.6f, %.6f".format(Locale.US, r.latitud, r.longitud), style = GpType.caption, color = GpColor.MutedForeground)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (enMovimiento) "%.1f km/h".format(Locale.US, kmh) else "Detenido",
                        style = GpType.numeric, color = GpColor.Foreground)
                    Text("±%.1f m".format(Locale.US, r.precision), style = GpType.caption, color = GpColor.MutedForeground)
                }
            }
            // Lo normal (GPS real y enviado) no se repite en cada fila: solo se marca lo que requiere atención.
            if (r.esSimulada || !r.sincronizado) Row(
                Modifier.padding(start = 30.dp, top = GpSpace.sm), horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)
            ) {
                if (r.esSimulada) GpBadge("Ubicación simulada", GpBadgeVariant.Danger)
                if (!r.sincronizado) GpBadge("Por enviar", GpBadgeVariant.Warning)
            }
        }
    }

    @Composable
    private fun Salto(minutos: Long) {
        Row(Modifier.fillMaxWidth().padding(vertical = GpSpace.sm),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.lucide_clock), null, tint = GpColor.Warning, modifier = Modifier.size(16.dp))
            Text("Sin registros durante ${Formato.duracion(minutos * 60)}", style = GpType.micro, color = GpColor.Warning,
                modifier = Modifier.padding(start = GpSpace.sm))
        }
    }

    private fun elegir(indice: Int) {
        if (indice != OTRA) {
            pestana = indice
            refrescar()
            return
        }
        val base = inicioDelDia()
        DatePickerDialog(requireContext(), { _, anio, mes, dia ->
            fechaElegida = Calendar.getInstance(ZONA_LIMA).apply { set(anio, mes, dia) }
            pestana = OTRA
            refrescar()
        }, base.get(Calendar.YEAR), base.get(Calendar.MONTH), base.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.maxDate = System.currentTimeMillis()
        }.show()
    }
}
