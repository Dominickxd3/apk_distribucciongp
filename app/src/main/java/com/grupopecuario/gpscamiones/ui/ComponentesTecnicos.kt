package com.grupopecuario.gpscamiones.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpStatusDot
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/* Piezas compartidas por las pantallas de la sección técnica. */

internal val ZONA_LIMA: TimeZone = TimeZone.getTimeZone("America/Lima")

/** Fecha y hora de Lima; "—" cuando no hay dato. */
internal fun fechaLima(ms: Long?, patron: String = "dd/MM/yyyy HH:mm:ss"): String =
    if (ms == null || ms <= 0L) "—"
    else SimpleDateFormat(patron, Locale.forLanguageTag("es-PE")).apply { timeZone = ZONA_LIMA }.format(Date(ms))

@Composable
internal fun PantallaTecnica(
    titulo: String,
    subtitulo: String? = null,
    acciones: @Composable RowScope.() -> Unit = {},
    contenido: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().background(GpColor.Background)) {
        GpTopBar(titulo, subtitle = subtitulo, actions = acciones)
        Column(
            Modifier.verticalScroll(rememberScrollState())
                .padding(start = GpSpace.gutter, end = GpSpace.gutter, top = GpSpace.md, bottom = GpSpace.xxl),
            verticalArrangement = Arrangement.spacedBy(GpSpace.sm),
            content = contenido
        )
    }
}

/** Etiqueta a la izquierda y valor a la derecha. El tono solo se usa cuando el valor es un estado. */
@Composable
internal fun FilaDato(etiqueta: String, valor: String, tono: GpTone? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(etiqueta, style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.weight(1f))
        Row(
            Modifier.weight(1.2f).padding(start = GpSpace.md),
            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
        ) {
            if (tono != null) GpStatusDot(tono.fg, size = 6.dp)
            Text(valor, style = GpType.numeric, color = tono?.fg ?: GpColor.Foreground, textAlign = TextAlign.End,
                modifier = Modifier.padding(start = GpSpace.xs))
        }
    }
}
