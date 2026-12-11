package com.grupopecuario.gpscamiones.ui.gp

import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpTheme
import com.grupopecuario.gpscamiones.ui.ds.GpType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Pantalla de carga al abrir la app: logo, saludo y barra de progreso.
 * Mientras se muestra, [precarga] abre la base de datos y lee el estado de la jornada
 * en segundo plano, para que Inicio aparezca ya completo. Se retira con un fundido.
 */
object PantallaCarga {

    /** Tiempo mínimo visible, para que la animación no parpadee en celulares rápidos. */
    private const val MINIMO_MS = 900L
    /** Si la precarga se demora (celular lento, base grande), no bloquea más de esto. */
    private const val MAXIMO_MS = 4000L

    fun mostrar(actividad: ComponentActivity, nombre: String, precarga: () -> Unit) {
        val raiz = actividad.findViewById<ViewGroup>(android.R.id.content) ?: return
        val inicio = SystemClock.elapsedRealtime()
        val listo = mutableStateOf(false)
        val vista = ComposeView(actividad).apply {
            isClickable = true // bloquea toques mientras carga
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        }
        vista.setContent {
            GpTheme {
                Contenido(nombre, listo.value) { raiz.post { raiz.removeView(vista) } }
            }
        }
        raiz.addView(vista, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val hilo = Executors.newSingleThreadExecutor()
        hilo.execute {
            try { precarga() } catch (_: Exception) { /* la pantalla carga sus datos igual */ }
            val espera = (MINIMO_MS - (SystemClock.elapsedRealtime() - inicio)).coerceAtLeast(0)
            raiz.postDelayed({ listo.value = true }, espera)
            hilo.shutdown()
        }
        raiz.postDelayed({ listo.value = true }, MAXIMO_MS)
    }

    @Composable
    private fun Contenido(nombre: String, listo: Boolean, alTerminar: () -> Unit) {
        val logo = remember { Animatable(0f) }
        val textos = remember { Animatable(0f) }
        val progreso = remember { Animatable(0f) }
        val salida = remember { Animatable(1f) }

        LaunchedEffect(Unit) {
            launch { logo.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow)) }
            launch { delay(150); textos.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
            // Avanza rápido al inicio y se frena cerca del final mientras espera la precarga
            progreso.animateTo(0.85f, tween(2200, easing = FastOutSlowInEasing))
        }
        LaunchedEffect(listo) {
            if (!listo) return@LaunchedEffect
            progreso.animateTo(1f, tween(220, easing = LinearEasing))
            delay(80)
            salida.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
            alTerminar()
        }

        // Respiración suave del logo mientras carga
        val pulso by rememberInfiniteTransition(label = "pulso").animateFloat(
            1f, 1.04f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "escala"
        )

        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = salida.value }
                .background(GpColor.Surface),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    // Al salir, el contenido sube y crece apenas, como si se abriera hacia Inicio
                    val s = 1f + (1f - salida.value) * 0.04f
                    scaleX = s; scaleY = s
                }
            ) {
                Image(
                    painterResource(R.drawable.logo_gp), "Grupo Pecuario",
                    modifier = Modifier.size(72.dp).graphicsLayer {
                        val s = (0.8f + 0.2f * logo.value) * pulso
                        scaleX = s; scaleY = s
                        alpha = logo.value.coerceIn(0f, 1f)
                    }
                )
                Spacer(Modifier.height(20.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer {
                        alpha = textos.value
                        translationY = (1f - textos.value) * 12.dp.toPx()
                    }
                ) {
                    Text("GP Rutas", style = GpType.heading.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        color = GpColor.Foreground)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (nombre.isBlank()) "Preparando tu jornada…" else "Hola, $nombre. Preparando tu jornada…",
                        style = GpType.caption.copy(fontSize = 13.sp),
                        color = GpColor.MutedForeground, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.width(180.dp).height(3.dp).clip(RoundedCornerShape(50)).background(GpColor.Muted)) {
                        Box(
                            Modifier.fillMaxHeight().width(180.dp * progreso.value)
                                .clip(RoundedCornerShape(50)).background(GpColor.Foreground)
                        )
                    }
                }
            }
        }
    }

    /** "Ortiz Castillo, Dominick Salim" -> "Dominick". */
    fun primerNombre(nombreCompleto: String): String {
        val partes = nombreCompleto.split(",")
        val pila = if (partes.size >= 2) partes[1] else partes[0]
        return pila.trim().split(" ").firstOrNull().orEmpty()
    }
}
