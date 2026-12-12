package com.grupopecuario.gpscamiones.ui.gp

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonSize
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpEmptyState
import com.grupopecuario.gpscamiones.ui.ds.GpProgress
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
import com.grupopecuario.gpscamiones.ui.ds.GpStat
import com.grupopecuario.gpscamiones.ui.ds.GpStatusDot
import com.grupopecuario.gpscamiones.ui.ds.GpTheme
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType
import com.grupopecuario.gpscamiones.ui.ds.gpBorde
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Alias de compatibilidad: las pantallas antiguas usan estos nombres, pero ahora apuntan
 * a los tokens monocromos de [GpColor]. Pantallas nuevas: usar directamente `ui.ds`.
 */
object GpColores {
    val Petroleo = GpColor.Foreground
    val PetroleoOscuro = GpColor.Foreground
    val PetroleoClaro = GpColor.Foreground
    val Contenedor = GpColor.Muted
    val Fondo = GpColor.Background
    val Superficie = GpColor.Surface
    val Borde = GpColor.Border
    val Texto = GpColor.Foreground
    val TextoSecundario = GpColor.MutedForeground
    val Verde = GpColor.Success
    val VerdeFondo = GpColor.SuccessBg
    val Ambar = GpColor.Warning
    val AmbarFondo = GpColor.WarningBg
    val Naranja = GpColor.Warning
    val Rojo = GpColor.Danger
    val RojoFondo = GpColor.DangerBg
    val Neutro = GpColor.Foreground
    val NeutroFondo = GpColor.Muted
    val Azul = GpColor.Info
    val AzulFondo = GpColor.InfoBg
}

@Composable
fun GpTema(contenido: @Composable () -> Unit) = GpTheme(contenido)

object Formato {
    private val es = Locale("es", "PE")
    private val numero = NumberFormat.getNumberInstance(es).apply { maximumFractionDigits = 1 }
    fun kg(valor: Double): String = numero.format(valor) + " kg"
    fun hora(ms: Long): String = SimpleDateFormat("HH:mm", es).format(Date(ms))
    fun fechaHora(ms: Long): String = SimpleDateFormat("dd/MM HH:mm", es).format(Date(ms))
    fun fechaLarga(ms: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("EEEE, d 'de' MMMM", es).format(Date(ms)).replaceFirstChar { it.uppercase() }
    fun duracion(segundos: Long): String {
        val min = segundos / 60
        return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
    }
    /** mm:ss, o h:mm:ss desde la primera hora (una parada larga no muestra "705:46"). */
    fun cronometro(segundos: Long): String {
        val h = segundos / 3600
        val m = (segundos % 3600) / 60
        val s = segundos % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
    /** "ahora", "hace 12 s", "hace 3 min"... */
    fun hace(ms: Long): String {
        val seg = ((System.currentTimeMillis() - ms) / 1000).coerceAtLeast(0)
        return when {
            seg < 10 -> "ahora"
            seg < 60 -> "hace $seg s"
            seg < 3600 -> "hace ${seg / 60} min"
            seg < 86_400 -> "hace ${seg / 3600} h"
            else -> "hace ${seg / 86_400} d"
        }
    }
}

/** Cabecera compacta blanca con borde inferior (antes, banda azul). */
@Composable
fun Encabezado(
    titulo: String,
    subtitulo: String? = null,
    antetitulo: String? = null,
    alVolver: (() -> Unit)? = null,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    Column(Modifier.background(GpColor.Surface)) {
        GpTopBar(
            title = titulo,
            subtitle = listOfNotNull(antetitulo, subtitulo).joinToString(" · ").ifBlank { null },
            onBack = alVolver
        )
        Column(Modifier.padding(horizontal = 16.dp)) { extra() }
    }
}

@Composable
fun Tarjeta(modifier: Modifier = Modifier, alPulsar: (() -> Unit)? = null, contenido: @Composable ColumnScope.() -> Unit) {
    GpCard(modifier, onClick = alPulsar) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = contenido)
    }
}

/** Etiqueta de estado: se traduce al tono semántico más cercano del sistema. */
@Composable
fun Etiqueta(texto: String, color: Color, fondo: Color) {
    val variante = when (color) {
        GpColor.Success -> GpBadgeVariant.Success
        GpColor.Warning -> GpBadgeVariant.Warning
        GpColor.Danger -> GpBadgeVariant.Danger
        GpColor.Info -> GpBadgeVariant.Info
        else -> GpBadgeVariant.Secondary
    }
    GpBadge(texto, variante)
}

@Composable
fun BotonPrincipal(texto: String, modifier: Modifier = Modifier, habilitado: Boolean = true, alPulsar: () -> Unit) {
    GpButton(texto, alPulsar, modifier, size = GpButtonSize.Lg, enabled = habilitado, fullWidth = true)
}

@Composable
fun BotonSecundario(
    texto: String,
    modifier: Modifier = Modifier,
    @DrawableRes icono: Int? = null,
    habilitado: Boolean = true,
    alPulsar: () -> Unit
) {
    GpButton(texto, alPulsar, modifier, variant = GpButtonVariant.Outline, size = GpButtonSize.Lg, icon = icono,
        enabled = habilitado, fullWidth = true)
}

@Composable
fun Dato(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(etiqueta, style = GpType.caption, color = GpColor.MutedForeground)
        Text(valor, style = GpType.heading, color = GpColor.Foreground)
    }
}

@Composable
fun MensajeEstado(titulo: String, detalle: String, @DrawableRes icono: Int, accion: Pair<String, () -> Unit>? = null) {
    GpEmptyState(icono, titulo, detalle, action = accion?.let { (t, f) -> { GpButton(t, f) } })
}

/** Estado de conexión: punto semántico y texto. */
@Composable
fun ChipConexion(conexion: EstadoOperativo.Conexion) {
    val punto = when (conexion) {
        EstadoOperativo.Conexion.CONECTADO -> GpColor.Success
        EstadoOperativo.Conexion.SIN_INTERNET -> GpColor.Warning
        EstadoOperativo.Conexion.ENVIO_DETENIDO -> GpColor.Danger
    }
    Row(
        Modifier.padding(top = 4.dp, bottom = 10.dp).gpBorde(GpRadius.sm).padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GpStatusDot(punto, size = 7.dp)
        Text(conexion.texto, style = GpType.micro, color = GpColor.Foreground)
    }
}

@Composable
fun BloqueCifra(etiqueta: String, valor: String, modifier: Modifier = Modifier, color: Color = GpColor.Foreground, fondo: Color = GpColor.Surface) {
    GpStat(valor, etiqueta, modifier.gpBorde(GpRadius.md, fondo = fondo).padding(horizontal = 12.dp, vertical = 10.dp), valueColor = color)
}

@Composable
fun BarraAvance(fraccion: Float, modifier: Modifier = Modifier, color: Color = GpColor.Foreground, pista: Color = GpColor.Muted) {
    GpProgress(fraccion, modifier, color)
}

/** Número de orden del cliente. */
@Composable
fun NumeroOrden(orden: Int, color: Color = GpColor.Foreground, fondo: Color = GpColor.Surface) {
    Box(Modifier.size(36.dp).gpBorde(GpRadius.md, fondo = fondo), contentAlignment = Alignment.Center) {
        Text("%02d".format(orden), style = GpType.numeric, color = color)
    }
}

/** Texto con ícono pequeño a la izquierda (dirección, pedidos, peso). */
@Composable
fun LineaIcono(@DrawableRes icono: Int, texto: String, color: Color = GpColor.MutedForeground) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(painterResource(icono), null, tint = GpColor.MutedForeground, modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(texto, style = GpType.bodySm, color = color)
    }
}

/** Contenedor común de las pantallas: márgenes y separación estándar. */
val PaddingPantalla = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
