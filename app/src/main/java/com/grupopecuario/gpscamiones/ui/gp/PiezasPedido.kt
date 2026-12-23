package com.grupopecuario.gpscamiones.ui.gp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpType
import com.grupopecuario.gpscamiones.ui.ds.gpBorde
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Piezas que comparten la lista de pedidos, el detalle y la confirmación de entrega. */

fun tituloPedido(d: Destino): String = when (d.pedidos.size) {
    0 -> d.guias.firstOrNull()?.let { "Guía ${it.numero}" } ?: "Destino %02d".format(d.orden)
    1 -> "Pedido ${d.pedidos.first().numero}"
    else -> "${d.pedidos.size} pedidos"
}

fun cantidadTexto(valor: Double): String = if (valor % 1.0 == 0.0) valor.toLong().toString() else valor.toString()

fun unidadesDe(d: Destino): Double = d.pedidos.sumOf { p -> p.productos.sumOf { it.cantidad } }

/** Llegada, Entrega y Finalizado: [paso] es el que toca ahora (1 a 3); 4 = todo terminado. */
@Composable
fun PasosEntrega(paso: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = GpSpace.sm), verticalAlignment = Alignment.Top) {
        listOf("Llegada", "Entrega", "Finalizado").forEachIndexed { i, nombre ->
            val n = i + 1
            val hecho = n < paso
            if (i > 0) Box(Modifier.padding(top = 13.dp).weight(1f).height(1.dp)
                .background(if (n <= paso) GpColor.Foreground else GpColor.BorderStrong))
            Column(
                Modifier.width(76.dp).semantics(mergeDescendants = true) {
                    contentDescription = if (hecho) "hecho" else if (n == paso) "paso actual" else "pendiente"
                },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val fondo = when {
                    hecho && n == 3 -> GpColor.Success
                    n <= paso -> GpColor.Foreground
                    else -> GpColor.Border
                }
                Box(Modifier.size(26.dp).background(fondo, CircleShape), contentAlignment = Alignment.Center) {
                    if (hecho) Icon(painterResource(R.drawable.lucide_check), null, tint = GpColor.Surface, modifier = Modifier.size(14.dp))
                    else Text("$n", style = GpType.micro, color = if (n == paso) GpColor.Surface else GpColor.MutedForeground)
                }
                Text(nombre, style = GpType.caption, maxLines = 1, modifier = Modifier.padding(top = 6.dp),
                    color = if (n <= paso) GpColor.Foreground else GpColor.MutedForeground)
            }
        }
    }
}

@Composable
fun CampoTexto(
    valor: String,
    alCambiar: (String) -> Unit,
    sugerencia: String,
    descripcion: String,
    modifier: Modifier = Modifier,
    radio: Dp = 24.dp,
    error: Boolean = false,
    lineasMin: Int = 1,
    @DrawableRes icono: Int? = null,
    teclado: KeyboardOptions = KeyboardOptions.Default
) {
    BasicTextField(
        value = valor, onValueChange = alCambiar, singleLine = lineasMin == 1, minLines = lineasMin,
        textStyle = GpType.body.copy(color = GpColor.Foreground), cursorBrush = SolidColor(GpColor.Foreground),
        keyboardOptions = teclado,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = descripcion },
        decorationBox = { campo ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .gpBorde(radio, if (error) GpColor.Danger else GpColor.BorderStrong)
                    .padding(horizontal = GpSpace.lg, vertical = GpSpace.md),
                verticalAlignment = if (lineasMin == 1) Alignment.CenterVertically else Alignment.Top
            ) {
                if (icono != null) {
                    Icon(painterResource(icono), null, tint = GpColor.MutedForeground, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(GpSpace.sm))
                }
                Box(Modifier.weight(1f)) {
                    if (valor.isEmpty()) Text(sugerencia, style = GpType.body, color = GpColor.MutedForeground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    campo()
                }
            }
        }
    )
}

@Composable
fun FotoEnPantalla(ruta: String, maxPx: Int, escala: ContentScale, descripcion: String?, modifier: Modifier) {
    val vista by produceState<Bitmap?>(null, ruta, maxPx) {
        value = withContext(Dispatchers.IO) { leerFoto(File(ruta), maxPx) }
    }
    val imagen = vista
    if (imagen != null) Image(imagen.asImageBitmap(), descripcion, modifier, contentScale = escala)
    else Box(modifier, contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.lucide_camera), descripcion, tint = GpColor.MutedForeground)
    }
}

private fun leerFoto(archivo: File, maxPx: Int): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(archivo)) { decoder, info, _ ->
            val dimension = maxOf(info.size.width, info.size.height)
            decoder.setTargetSampleSize(maxOf(1, (dimension + maxPx - 1) / maxPx))
        }
    } else {
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(archivo.path, opciones)
        val dimension = maxOf(opciones.outWidth, opciones.outHeight)
        var muestra = 1
        while (dimension / muestra > maxPx) muestra *= 2
        BitmapFactory.decodeFile(archivo.path, BitmapFactory.Options().apply { inSampleSize = muestra })
    }
} catch (e: java.io.IOException) {
    null
}

@Composable
fun VisorFoto(ruta: String, alCerrar: () -> Unit) {
    Dialog(onDismissRequest = alCerrar) {
        Column(Modifier.fillMaxWidth().background(GpColor.Surface, RoundedCornerShape(GpRadius.xl))
            .border(1.dp, GpColor.Border, RoundedCornerShape(GpRadius.xl)).padding(GpSpace.md)) {
            FotoEnPantalla(ruta, 1280, ContentScale.Fit, "Fotografía de la entrega", Modifier.fillMaxWidth().height(360.dp))
            GpButton("Cerrar", alCerrar, Modifier.padding(top = GpSpace.sm), variant = GpButtonVariant.Outline, fullWidth = true)
        }
    }
}
