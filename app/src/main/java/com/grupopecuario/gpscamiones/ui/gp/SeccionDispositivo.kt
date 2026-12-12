package com.grupopecuario.gpscamiones.ui.gp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.BuildConfig
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpIconBox
import com.grupopecuario.gpscamiones.ui.ds.GpOverline
import com.grupopecuario.gpscamiones.ui.ds.GpProgress
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpType
import java.util.Locale

/**
 * "Información del dispositivo": resumen (batería y cobertura), ficha del celular,
 * almacenamiento, recursos, red y estado del seguimiento GPS. Solo lectura.
 */
@Composable
fun SeccionDispositivo(o: EstadoOperativo, info: InfoDispositivo, identificador: String, ultimaVersion: String?) {
    val incidencias = listOfNotNull(
        "GPS inactivo".takeIf { !o.seguimientoActivo },
        "Sin comunicación".takeIf { o.conexion != EstadoOperativo.Conexion.CONECTADO },
        "Batería baja".takeIf { (info.bateriaPct ?: 100) < 15 && !info.cargando },
        "Ubicación simulada".takeIf { info.ubicacionSimulada == true },
        "Almacenamiento crítico".takeIf { (info.almacenamientoUsadoPct ?: 0) > 90 }
    )

    // Encabezado
    GpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GpIconBox(R.drawable.lucide_smartphone, size = 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = GpSpace.md)) {
                Text(info.nombre ?: "${info.fabricante} ${info.modelo}", style = GpType.subheading,
                    color = GpColor.Foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${info.modelo} · Android ${info.android}", style = GpType.caption, color = GpColor.MutedForeground)
                Text("Vehículo: ${o.placa.ifBlank { "Sin asignar" }}", style = GpType.caption, color = GpColor.MutedForeground)
            }
            if (incidencias.isEmpty()) GpBadge("Operativo", GpBadgeVariant.Success)
            else GpBadge(if (incidencias.size == 1) incidencias[0] else "Con incidencias", GpBadgeVariant.Warning)
        }
    }

    // Batería y cobertura
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
        val pct = info.bateriaPct
        val colorBateria = when {
            pct == null -> GpColor.MutedForeground
            pct < 15 -> GpColor.Danger
            pct < 30 -> GpColor.Warning
            else -> GpColor.Success
        }
        Resumen("Batería", Modifier.weight(1f)) {
            Text(pct?.let { "$it%" } ?: "—", style = GpType.metric.copy(fontSize = 24.sp, lineHeight = 30.sp), color = colorBateria)
            GpProgress((pct ?: 0) / 100f, Modifier.padding(vertical = 6.dp), color = colorBateria)
            Text(if (info.cargando) "Cargando" else "Sin cargar", style = GpType.caption, color = GpColor.MutedForeground)
        }
        Resumen("Cobertura móvil", Modifier.weight(1f)) {
            Text(info.redMovil ?: info.conexionActiva, style = GpType.metric.copy(fontSize = 24.sp, lineHeight = 30.sp),
                color = GpColor.Foreground, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                BarrasSenal(info.nivelSenal)
                Text(calidadSenal(info.nivelSenal), style = GpType.caption, color = GpColor.MutedForeground,
                    modifier = Modifier.padding(start = GpSpace.sm))
            }
        }
    }

    Grupo("Dispositivo") {
        Fila("Nombre del dispositivo", info.nombre ?: "No disponible")
        Fila("Fabricante", info.fabricante)
        Fila("Modelo", info.modelo)
        Fila("Android", info.android)
        info.parcheSeguridad?.let { Fila("Parche de seguridad", it) }
        Fila("Identificador", identificador)
        Fila("IMEI", info.imei ?: "Sin registrar")
        info.imei2?.let { Fila("IMEI 2", it) }
        Fila("Número de serie", info.numeroSerie ?: "Sin registrar")
        Fila("Versión instalada", BuildConfig.VERSION_NAME)
        Fila("Última versión", ultimaVersion ?: "Consultando…",
            if (ultimaVersion != null && ultimaVersion != BuildConfig.VERSION_NAME && ultimaVersion != "No disponible") GpColor.Warning else null)
    }

    Almacenamiento(info)

    Grupo("Recursos del dispositivo") {
        Fila("Temperatura de batería", info.temperaturaC?.let { String.format(Locale.US, "%.0f °C", it) } ?: "No disponible",
            info.temperaturaC?.let { if (it >= 45) GpColor.Danger else if (it >= 40) GpColor.Warning else null })
        Fila("Ahorro de energía", if (info.ahorroEnergia) "Activado" else "Desactivado",
            if (info.ahorroEnergia) GpColor.Warning else null)
        Fila("Optimización de batería", if (info.sinRestriccionBateria) "Sin restricciones" else "Restringida",
            if (info.sinRestriccionBateria) GpColor.Success else GpColor.Warning)
    }

    Grupo("Red y telefonía") {
        Fila("Operador", info.operador ?: "No disponible")
        Fila("Estado de SIM", info.estadoSim, if (info.estadoSim == "Activa") null else GpColor.Warning)
        Fila("Red móvil", info.redMovil ?: "No disponible")
        Fila("Intensidad de señal", info.dbm?.let { "$it dBm" } ?: "No disponible")
        Fila("Calidad de señal", info.nivelSenal?.let { "${calidadSenal(it)} · nivel $it de 4" } ?: "Desconocida")
        Fila("Conexión activa", info.conexionActiva)
        Fila("Dirección IP local", info.ipLocal ?: "No disponible")
        GpSeparator()
        val conectado = o.conexion == EstadoOperativo.Conexion.CONECTADO
        Fila("Comunicación con servidor", if (conectado) "Disponible" else o.conexion.texto,
            if (conectado) GpColor.Success else GpColor.Danger)
        Fila("Pendientes de envío", "${o.pendientesEnvio}")
        Fila("Último envío", if (o.ultimoEnvioMs > 0) Formato.hace(o.ultimoEnvioMs) else "Sin envíos")
    }

    Grupo("Seguimiento GPS") {
        Fila("Servicio GPS", if (info.servicioGps) "Activo" else "Inactivo", if (info.servicioGps) GpColor.Success else GpColor.Danger)
        Fila("Ubicación", if (info.ubicacionHabilitada) "Habilitada" else "Deshabilitada",
            if (info.ubicacionHabilitada) GpColor.Success else GpColor.Danger)
        Fila("Ubicación precisa", if (info.ubicacionPrecisa) "Permitida" else "No permitida",
            if (info.ubicacionPrecisa) GpColor.Success else GpColor.Danger)
        Fila("Ubicación en segundo plano", if (info.ubicacionSegundoPlano) "Permitida" else "No permitida",
            if (info.ubicacionSegundoPlano) GpColor.Success else GpColor.Danger)
        Fila("Precisión actual", info.ultimaPrecisionM?.let { "${it.toInt()} metros" } ?: "Sin lecturas")
        Fila("Última ubicación", info.ultimaUbicacionMs?.let { Formato.hace(it) } ?: "Sin lecturas")
        Fila("Ubicación simulada", when (info.ubicacionSimulada) { true -> "Detectada"; false -> "No detectada"; null -> "Sin lecturas" },
            when (info.ubicacionSimulada) { true -> GpColor.Danger; false -> GpColor.Success; null -> null })
    }
}

@Composable
private fun Resumen(titulo: String, modifier: Modifier, contenido: @Composable ColumnScope.() -> Unit) {
    GpCard(modifier.fillMaxHeight(), contentPadding = PaddingValues(GpSpace.md)) {
        Text(titulo, style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.padding(bottom = 4.dp))
        contenido()
    }
}

@Composable
private fun Almacenamiento(info: InfoDispositivo) {
    val pct = info.almacenamientoUsadoPct ?: return
    val total = info.almacenamientoTotal ?: return
    val libre = info.almacenamientoLibre ?: return
    val (color, estado) = when {
        pct > 90 -> GpColor.Danger to "Almacenamiento crítico"
        pct > 75 -> GpColor.Warning to "Almacenamiento moderado"
        else -> GpColor.Success to "Almacenamiento suficiente"
    }
    GpOverline("Almacenamiento interno")
    GpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Capacidad total: ${gb(total)}", style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.weight(1f))
            Text("$pct%", style = GpType.metric.copy(fontSize = 20.sp, lineHeight = 26.sp), color = color)
        }
        GpProgress(pct / 100f, Modifier.padding(vertical = GpSpace.sm), color = color)
        Row {
            Column(Modifier.weight(1f)) {
                Text("Utilizado", style = GpType.caption, color = GpColor.MutedForeground)
                Text(gb(total - libre), style = GpType.subheading, color = GpColor.Foreground)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Disponible", style = GpType.caption, color = GpColor.MutedForeground)
                Text(gb(libre), style = GpType.subheading, color = GpColor.Foreground)
            }
        }
        GpSeparator(Modifier.padding(vertical = GpSpace.sm))
        Text(estado, style = GpType.caption.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

/** Cuatro barras como las de Android; las encendidas según el nivel 0 a 4. */
@Composable
private fun BarrasSenal(nivel: Int?) {
    val n = nivel ?: 0
    val color = when {
        n >= 3 -> GpColor.Success
        n == 2 -> GpColor.Warning
        else -> GpColor.Danger
    }
    Row(
        Modifier.semantics { contentDescription = "Señal ${calidadSenal(nivel)}, nivel $n de 4" },
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom
    ) {
        for (i in 1..4) {
            Box(
                Modifier.width(4.dp).height((4 + i * 3).dp)
                    .background(if (i <= n) color else GpColor.Muted, RoundedCornerShape(1.dp))
            )
        }
    }
}

private fun calidadSenal(nivel: Int?): String = when (nivel) {
    4 -> "Excelente"
    3 -> "Buena"
    2 -> "Moderada"
    1 -> "Débil"
    else -> "Sin señal"
}

private fun gb(bytes: Long): String {
    // Como lo muestra Ajustes de Samsung: 128 GB y no 137 GB (Android redondea la capacidad a potencias de 2).
    val g = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (g >= 10) String.format(Locale.US, "%.0f GB", g) else String.format(Locale.US, "%.1f GB", g)
}

@Composable
private fun Grupo(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
    GpOverline(titulo)
    GpCard(contentPadding = PaddingValues(horizontal = GpSpace.lg, vertical = GpSpace.sm), content = contenido)
}

/** Fila etiqueta / valor; el valor puede ir en color de estado (verde, ámbar, rojo). */
@Composable
private fun Fila(etiqueta: String, valor: String, color: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(etiqueta, style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.weight(1f))
        Text(valor, style = GpType.bodySm.copy(fontWeight = if (color != null) FontWeight.SemiBold else FontWeight.Normal),
            color = color ?: GpColor.Foreground, textAlign = TextAlign.End,
            modifier = Modifier.padding(start = GpSpace.md).weight(1f, fill = false))
    }
}
