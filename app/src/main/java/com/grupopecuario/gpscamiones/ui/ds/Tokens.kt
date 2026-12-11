package com.grupopecuario.gpscamiones.ui.ds

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.R

/*
 * Tokens del sistema de diseño "Monochrome Enterprise" de GP Rutas.
 * Toda pantalla y componente toma de aquí colores, espacios, radios, tipografía y tiempos.
 * Regla: el color solo comunica estado (éxito, aviso, error, información); el resto es escala de grises.
 */

object GpColor {
    val Foreground = Color(0xFF171717)
    val Background = Color(0xFFFAFAFA)
    val Surface = Color(0xFFFFFFFF)
    val Muted = Color(0xFFF5F5F5)
    val MutedForeground = Color(0xFF737373)
    val Border = Color(0xFFE5E5E5)
    val BorderStrong = Color(0xFFD4D4D4)
    val Ring = Color(0xFFA3A3A3)
    val Primary = Foreground
    val OnPrimary = Surface
    val Scrim = Color(0x52171717)

    // Semánticos (solo para estados). Texto con contraste AA sobre blanco y sobre su fondo suave.
    val Success = Color(0xFF15803D)
    val SuccessBg = Color(0xFFF0FDF4)
    val SuccessBorder = Color(0xFFBBF7D0)
    val Warning = Color(0xFFB45309)
    val WarningBg = Color(0xFFFFFBEB)
    val WarningBorder = Color(0xFFFDE68A)
    val Danger = Color(0xFFDC2626)
    val DangerBg = Color(0xFFFEF2F2)
    val DangerBorder = Color(0xFFFECACA)
    val Info = Color(0xFF2563EB)
    val InfoBg = Color(0xFFEFF6FF)
    val InfoBorder = Color(0xFFBFDBFE)
}

/** Escala de espacios en múltiplos de 4 dp. */
object GpSpace {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    /** Margen lateral de las pantallas. */
    val gutter = 16.dp
}

object GpRadius {
    val sm = 6.dp
    val md = 8.dp
    val lg = 12.dp
    val xl = 16.dp
}

object GpSize {
    /** Área táctil mínima (Material / WCAG). */
    val touch = 48.dp
    val iconSm = 16.dp
    val iconMd = 20.dp
    val iconLg = 24.dp
    val stroke = 1.dp
}

/** Duraciones y curva compartidas para que todas las microinteracciones tengan el mismo ritmo. */
object GpMotion {
    const val fast = 120
    const val base = 200
    const val slow = 320
    val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/**
 * Tipografía corporativa: Inter (400, 500, 600, 700) incluida en la app.
 * Regla de pesos: 400 contenido y fechas, 500 botones y títulos de tarjeta,
 * 600 títulos principales; 700 se reserva y casi no se usa.
 * Los tamaños van en sp: respetan la escala de fuente que elija el usuario.
 */
object GpType {
    val Inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold)
    )
    private const val CIFRAS = "tnum"
    private fun estilo(tam: Int, alto: Int, peso: FontWeight, tracking: Float = 0f, cifras: Boolean = false) = TextStyle(
        fontFamily = Inter, fontSize = tam.sp, lineHeight = alto.sp, fontWeight = peso,
        letterSpacing = tracking.sp, fontFeatureSettings = if (cifras) CIFRAS else null
    )

    /** Título de pantalla destacado (Mi jornada). */
    val display = estilo(24, 30, FontWeight.SemiBold, -0.4f)
    /** Título de barra superior. */
    val title = estilo(18, 24, FontWeight.SemiBold, -0.2f)
    /** Título de sección (Despacho de hoy). */
    val heading = estilo(16, 22, FontWeight.Medium, -0.1f)
    /** Título de tarjeta o fila principal. */
    val subheading = estilo(15, 20, FontWeight.Medium)
    val body = estilo(15, 22, FontWeight.Normal)
    val bodySm = estilo(14, 20, FontWeight.Normal)
    val caption = estilo(12, 16, FontWeight.Normal)
    /** Botones y etiquetas de controles. */
    val label = estilo(14, 20, FontWeight.Medium)
    /** Badges y textos mínimos con peso. */
    val micro = estilo(12, 16, FontWeight.Medium)
    /** Encabezado de grupo en mayúsculas (OPERACIÓN, CONFIGURACIÓN). */
    val overline = estilo(12, 16, FontWeight.Medium, 0.6f)
    /** Indicadores (placa, contadores) con cifras de ancho fijo. */
    val metric = estilo(24, 30, FontWeight.Medium, -0.3f)
    val numeric = estilo(14, 20, FontWeight.Medium)
}
