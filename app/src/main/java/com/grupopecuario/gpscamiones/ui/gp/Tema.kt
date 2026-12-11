package com.grupopecuario.gpscamiones.ui.gp

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Identidad visual de Grupo Pecuario: azul petróleo y blanco. */
object GpColores {
    val Petroleo = Color(0xFF153452)
    val PetroleoOscuro = Color(0xFF0E2337)
    val PetroleoClaro = Color(0xFF1F4E79)
    val Contenedor = Color(0xFFE8F1F8)
    val Fondo = Color(0xFFF4F7FA)
    val Superficie = Color.White
    val Borde = Color(0xFFE2E8F0)
    val Texto = Color(0xFF0F172A)
    val TextoSecundario = Color(0xFF475569)
    val Verde = Color(0xFF15803D)
    val VerdeFondo = Color(0xFFDCFCE7)
    val Ambar = Color(0xFFB45309)
    val AmbarFondo = Color(0xFFFEF3C7)
    val Naranja = Color(0xFFC2410C)
    val Rojo = Color(0xFFB91C1C)
    val RojoFondo = Color(0xFFFEE2E2)
    val Neutro = Color(0xFF334155)
    val NeutroFondo = Color(0xFFF1F5F9)
}

private val esquema = lightColorScheme(
    primary = GpColores.Petroleo,
    onPrimary = Color.White,
    primaryContainer = GpColores.Contenedor,
    onPrimaryContainer = GpColores.PetroleoOscuro,
    secondary = GpColores.PetroleoClaro,
    background = GpColores.Fondo,
    surface = GpColores.Superficie,
    onSurface = GpColores.Texto,
    onSurfaceVariant = GpColores.TextoSecundario,
    outline = GpColores.Borde,
    error = GpColores.Rojo
)

@Composable
fun GpTema(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = esquema, content = contenido)
}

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
    fun cronometro(segundos: Long): String = "%02d:%02d".format(segundos / 60, segundos % 60)
}

/** Cabecera azul de cada pantalla. */
@Composable
fun Encabezado(
    titulo: String,
    subtitulo: String? = null,
    antetitulo: String? = null,
    alVolver: (() -> Unit)? = null,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    Surface(color = GpColores.Petroleo, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (alVolver != null) {
                    Icon(
                        painterResource(com.grupopecuario.gpscamiones.R.drawable.ic_back), "Volver",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp).clickable(onClick = alVolver).padding(8.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Column {
                    if (antetitulo != null) Text(antetitulo.uppercase(), fontSize = 12.sp, color = Color.White.copy(alpha = .8f))
                    Text(titulo, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (subtitulo != null) Text(subtitulo, fontSize = 14.sp, color = Color.White.copy(alpha = .9f))
            extra()
        }
    }
}

@Composable
fun Tarjeta(modifier: Modifier = Modifier, alPulsar: (() -> Unit)? = null, contenido: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().let { if (alPulsar != null) it.clickable(onClick = alPulsar) else it },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = GpColores.Superficie),
        border = BorderStroke(1.dp, GpColores.Borde)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = contenido)
    }
}

/** Etiqueta de estado con color semántico. */
@Composable
fun Etiqueta(texto: String, color: Color, fondo: Color) {
    Box(
        Modifier.background(fondo, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)
    ) { Text(texto, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
}

/** Botón principal de tamaño cómodo para usar con guantes o en movimiento. */
@Composable
fun BotonPrincipal(texto: String, modifier: Modifier = Modifier, habilitado: Boolean = true, alPulsar: () -> Unit) {
    Button(
        onClick = alPulsar,
        enabled = habilitado,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = GpColores.Petroleo)
    ) { Text(texto, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun BotonSecundario(
    texto: String,
    modifier: Modifier = Modifier,
    @DrawableRes icono: Int? = null,
    habilitado: Boolean = true,
    alPulsar: () -> Unit
) {
    OutlinedButton(
        onClick = alPulsar,
        enabled = habilitado,
        modifier = modifier.fillMaxWidth().heightIn(min = 50.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, GpColores.Borde)
    ) {
        if (icono != null) {
            Icon(painterResource(icono), null, tint = GpColores.Petroleo, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, color = GpColores.Texto, fontSize = 15.sp)
    }
}

/** Dato con etiqueta pequeña y valor grande (Clientes 12, Carga 1,250 kg...). */
@Composable
fun Dato(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(etiqueta, fontSize = 13.sp, color = GpColores.TextoSecundario)
        Text(valor, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GpColores.Texto)
    }
}

/** Mensaje centrado para estados vacíos, sin conexión o error. */
@Composable
fun MensajeEstado(titulo: String, detalle: String, @DrawableRes icono: Int, accion: Pair<String, () -> Unit>? = null) {
    Column(
        Modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(painterResource(icono), null, tint = GpColores.PetroleoClaro, modifier = Modifier.size(44.dp))
        Text(titulo, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GpColores.Texto)
        Text(detalle, fontSize = 14.sp, color = GpColores.TextoSecundario)
        if (accion != null) BotonPrincipal(accion.first, alPulsar = accion.second)
    }
}
