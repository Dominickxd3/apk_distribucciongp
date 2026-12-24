package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.grupopecuario.gpscamiones.GPSSyncClient
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.datos.EvidenciaRegistrada
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.datos.TipoEvidencia
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.ResultadoEntrega
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonSize
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Evidencias y conformidad de entrega. Las fotos y la firma se guardan en archivos
 * privados de la app con hash SHA-256; no se borran hasta que la web confirme que
 * las almacenó. La firma es evidencia de conformidad, no una firma digital certificada.
 */
class EntregaActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_DESTINO = "destino_id"
        fun abrir(context: Context, destinoId: String) {
            context.startActivity(Intent(context, EntregaActivity::class.java).putExtra(EXTRA_DESTINO, destinoId))
        }
    }

    private val io = Executors.newSingleThreadExecutor()
    private val registro by lazy { RegistroOperativo.getInstance(this) }

    private val despacho = mutableStateOf<Despacho?>(null)
    private val destino = mutableStateOf<Destino?>(null)
    private val evidencias = mutableStateListOf<EvidenciaRegistrada>()
    private val receptor = mutableStateOf("")
    private val observaciones = mutableStateOf("")
    private val trazos = mutableStateListOf<List<Offset>>()
    private val trazoActual = mutableStateListOf<Offset>()
    private val tamanoFirma = mutableStateOf(IntSize.Zero)
    private val guardando = mutableStateOf(false)
    private val llegadaMs = mutableStateOf<Long?>(null)
    /** Se tocó Confirmar con datos incompletos: desde ahí se marca lo que falta. */
    private val revisar = mutableStateOf(false)

    private var fotoPendiente: Pair<File, TipoEvidencia>? = null
    private var fotoCapturada: Pair<File, TipoEvidencia>? = null

    private val camara = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val (archivo, tipo) = fotoPendiente ?: return@registerForActivityResult
        fotoPendiente = null
        if (!ok || !archivo.exists() || archivo.length() == 0L) {
            archivo.delete()
            return@registerForActivityResult
        }
        fotoCapturada = archivo to tipo
        registrarFotoCapturada()
    }

    private fun registrarFotoCapturada() {
        val d = despacho.value ?: return
        val dest = destino.value ?: return
        val (archivo, tipo) = fotoCapturada ?: return
        fotoCapturada = null
        io.execute {
            try {
                val evidencia = registro.registrarEvidencia(d.id, dest.id, tipo, archivo,
                    guia = dest.guias.firstOrNull()?.numero.takeIf { tipo == TipoEvidencia.FOTO_GUIA })
                runOnUiThread { evidencias.add(evidencia) }
            } catch (e: Exception) {
                android.util.Log.e("GPRutas", "No se pudo registrar la foto", e)
                runOnUiThread { Toast.makeText(this, "No se pudo guardar la foto.", Toast.LENGTH_LONG).show() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("foto_ruta")?.let { ruta ->
            fotoPendiente = File(ruta) to TipoEvidencia.desde(savedInstanceState.getString("foto_tipo"))
        }
        setContentView(ComposeView(this).apply {
            setContent { GpTema { if (destino.value != null) Pantalla() } }
        })
        val id = intent.getStringExtra(EXTRA_DESTINO) ?: return finish()
        io.execute {
            val d = (DespachoRepository.getInstance(this).actual() as? EstadoDespacho.Disponible)?.despacho
            val dest = d?.destinos?.firstOrNull { it.id == id }
            val previas = if (d != null && dest != null) registro.evidencias(d.id, dest.id) else emptyList()
            val llegada = d?.let { registro.avance(it.id)[id]?.llegadaMs }
            runOnUiThread {
                llegadaMs.value = llegada
                if (d == null || dest == null) { finish(); return@runOnUiThread }
                despacho.value = d; destino.value = dest
                evidencias.clear(); evidencias.addAll(previas)
                registrarFotoCapturada()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // La cámara puede hacer que Android cierre esta pantalla: se recuerda la foto en curso
        fotoPendiente?.let { outState.putString("foto_ruta", it.first.absolutePath); outState.putString("foto_tipo", it.second.name) }
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun tomarFoto(tipo: TipoEvidencia) {
        val d = despacho.value ?: return
        val dest = destino.value ?: return
        val archivo = File(registro.directorioEvidencias(d.id, dest.id), "${tipo.name.lowercase()}_${System.currentTimeMillis()}.jpg")
        val uri: Uri = FileProvider.getUriForFile(this, "$packageName.evidencias", archivo)
        fotoPendiente = archivo to tipo
        try {
            camara.launch(uri)
        } catch (e: Exception) {
            fotoPendiente = null
            Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_LONG).show()
        }
    }

    @Composable
    private fun Pantalla() {
        val dest = destino.value ?: return
        val foco = LocalFocusManager.current
        var firmando by remember { mutableStateOf(false) }
        val faltaReceptor = revisar.value && receptor.value.isBlank()
        val faltaFirma = revisar.value && trazos.isEmpty()
        Column(Modifier.fillMaxSize().background(GpColor.Surface).statusBarsPadding().navigationBarsPadding().imePadding()) {
            GpTopBar("Confirmar entrega", subtitle = tituloPedido(dest), onBack = { finish() })
            Column(
                Modifier.weight(1f).background(GpColor.Background).verticalScroll(rememberScrollState()).padding(GpSpace.gutter),
                verticalArrangement = Arrangement.spacedBy(GpSpace.md)
            ) {
                GpCard {
                    Text(dest.clienteNombre, style = GpType.subheading, color = GpColor.Foreground)
                    val unidades = unidadesDe(dest)
                    Text((if (unidades > 0) "${cantidadTexto(unidades)} unidades · " else "") + Formato.kg(dest.pesoKg),
                        style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.xs))
                    llegadaMs.value?.let {
                        Row(Modifier.padding(top = GpSpace.xs), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.lucide_circle_check), null, tint = GpColor.Success, modifier = Modifier.size(14.dp))
                            Text("Llegada registrada a las ${Formato.hora(it)}", style = GpType.bodySm, color = GpColor.Success,
                                modifier = Modifier.padding(start = GpSpace.xs))
                        }
                    }
                }
                Seccion(R.drawable.lucide_user, "Datos del receptor") {
                    Text("Nombre de quien recibe", style = GpType.label, color = GpColor.MutedForeground)
                    CampoTexto(receptor.value, { receptor.value = it.take(120) }, "Ingrese el nombre completo", "Nombre de quien recibe",
                        Modifier.padding(top = 6.dp), error = faltaReceptor,
                        teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done))
                    if (faltaReceptor) Falta("Escribe el nombre de quien recibe.")
                }
                val fotos = evidencias.filter { it.tipo != TipoEvidencia.FIRMA }
                Seccion(R.drawable.lucide_camera, "Evidencias", "${fotos.size} ${if (fotos.size == 1) "foto" else "fotos"}") { Evidencias(fotos) }
                Seccion(R.drawable.lucide_message_circle, "Observaciones", "Opcional") {
                    CampoTexto(observaciones.value, { observaciones.value = it.take(500) }, "Agregar alguna incidencia...", "Observaciones",
                        radio = GpRadius.md, lineasMin = 2, teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                }
                Seccion(R.drawable.lucide_signature, "Firma de conformidad") {
                    CuadroFirma(faltaFirma) { foco.clearFocus(); firmando = true }
                    if (faltaFirma) Falta("Falta la firma de quien recibe.")
                }
            }
            Box(Modifier.background(GpColor.Background).padding(horizontal = GpSpace.gutter, vertical = GpSpace.md)) {
                GpButton(if (guardando.value) "Guardando con tu ubicación…" else "Confirmar entrega", {
                    foco.clearFocus()
                    if (receptor.value.isBlank() || trazos.isEmpty()) {
                        revisar.value = true
                        Toast.makeText(this@EntregaActivity,
                            if (receptor.value.isBlank()) "Escribe el nombre de quien recibe" else "Falta la firma de quien recibe", Toast.LENGTH_SHORT).show()
                    } else confirmar()
                }, size = GpButtonSize.Lg, icon = R.drawable.lucide_circle_check, loading = guardando.value, fullWidth = true)
            }
        }
        if (firmando) HojaFirma { firmando = false }
    }

    @Composable
    private fun Falta(texto: String) =
        Text(texto, style = GpType.caption, color = GpColor.Danger, modifier = Modifier.padding(top = 6.dp))

    @Composable
    private fun Seccion(@DrawableRes icono: Int, titulo: String, detalle: String? = null, contenido: @Composable ColumnScope.() -> Unit) {
        GpCard {
            Row(Modifier.padding(bottom = GpSpace.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icono), null, tint = GpColor.Foreground, modifier = Modifier.size(16.dp))
                Text(titulo, style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.weight(1f).padding(start = 6.dp))
                if (detalle != null) Text(detalle, style = GpType.caption, color = GpColor.MutedForeground)
            }
            contenido()
        }
    }

    /** Tres por fila; el último cuadro siempre es para agregar otra foto. */
    @Composable
    private fun Evidencias(fotos: List<EvidenciaRegistrada>) {
        var ampliada by remember { mutableStateOf<String?>(null) }
        val forma = RoundedCornerShape(GpRadius.lg)
        Column(verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
            (fotos.map { it.rutaArchivo } + listOf<String?>(null)).chunked(3).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                    fila.forEach { ruta ->
                        val cuadro = Modifier.weight(1f).aspectRatio(1f).clip(forma)
                        if (ruta != null) FotoEnPantalla(ruta, 384, ContentScale.Crop, "Ver fotografía",
                            cuadro.background(GpColor.Muted).clickable(role = Role.Button) { ampliada = ruta })
                        else Column(
                            cuadro.border(1.dp, GpColor.BorderStrong, forma)
                                .clickable(role = Role.Button, enabled = !guardando.value) { tomarFoto(TipoEvidencia.FOTO_PRODUCTO) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                        ) {
                            Icon(painterResource(R.drawable.lucide_camera), null, tint = GpColor.Foreground, modifier = Modifier.size(20.dp))
                            Text("Agregar foto", style = GpType.caption, color = GpColor.Foreground, maxLines = 1)
                        }
                    }
                    repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        ampliada?.let { VisorFoto(it) { ampliada = null } }
    }

    @Composable
    private fun CuadroFirma(falta: Boolean, alPulsar: () -> Unit) {
        val forma = RoundedCornerShape(GpRadius.md)
        val firmada = trazos.isNotEmpty()
        Box(
            Modifier.fillMaxWidth().height(110.dp).clip(forma).background(GpColor.Surface)
                .border(1.dp, if (falta) GpColor.Danger else GpColor.BorderStrong, forma)
                .clickable(role = Role.Button, enabled = !guardando.value, onClickLabel = if (firmada) "Cambiar la firma" else "Firmar", onClick = alPulsar)
                .semantics { contentDescription = if (firmada) "Firma registrada" else "Toque para firmar" },
            contentAlignment = Alignment.Center
        ) {
            if (firmada) {
                Canvas(Modifier.fillMaxSize().padding(GpSpace.sm)) {
                    val tam = tamanoFirma.value
                    if (tam.width == 0 || tam.height == 0) return@Canvas
                    val f = minOf(size.width / tam.width, size.height / tam.height)
                    translate((size.width - tam.width * f) / 2, (size.height - tam.height * f) / 2) {
                        scale(f, Offset.Zero) { trazos.forEach { dibujarTrazo(it) } }
                    }
                }
                Text("Toque para cambiarla", style = GpType.caption, color = GpColor.MutedForeground,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(GpSpace.sm))
            } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.lucide_signature), null, tint = GpColor.Foreground, modifier = Modifier.size(24.dp))
                Text("Toque para firmar", style = GpType.bodySm, color = GpColor.MutedForeground)
            }
        }
    }

    /** Ventana amplia para firmar con el dedo, sin que la pantalla se desplace. Cancelar deja la firma anterior. */
    @Composable
    private fun HojaFirma(alCerrar: () -> Unit) {
        val anterior = remember { trazos.toList() }
        val cancelar = { trazos.clear(); trazos.addAll(anterior); trazoActual.clear(); alCerrar() }
        Dialog(onDismissRequest = cancelar, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
            Column(Modifier.fillMaxWidth().padding(GpSpace.gutter).background(GpColor.Surface, RoundedCornerShape(GpRadius.xl)).padding(GpSpace.lg)) {
                Text("Firma de conformidad", style = GpType.title, color = GpColor.Foreground)
                Text(receptor.value.trim().ifBlank { "Firma de quien recibe el pedido" }, style = GpType.caption, color = GpColor.MutedForeground,
                    modifier = Modifier.padding(bottom = GpSpace.md))
                AreaFirma()
                GpButton("Borrar firma", { trazos.clear(); trazoActual.clear() }, variant = GpButtonVariant.Ghost,
                    enabled = trazos.isNotEmpty(), fullWidth = true)
                Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                    GpButton("Cancelar", cancelar, Modifier.weight(1f), variant = GpButtonVariant.Outline, fullWidth = true)
                    GpButton("Listo", alCerrar, Modifier.weight(1f), enabled = trazos.isNotEmpty(), fullWidth = true)
                }
            }
        }
    }

    @Composable
    private fun AreaFirma() {
        val forma = RoundedCornerShape(GpRadius.md)
        Box(
            Modifier.fillMaxWidth().height(240.dp).clip(forma).background(GpColor.Surface).border(1.dp, GpColor.BorderStrong, forma)
                .semantics { contentDescription = "Área de firma" }
                .onSizeChanged { tamanoFirma.value = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            trazoActual.clear()
                            trazoActual.add(Offset(it.x.coerceIn(0f, size.width.toFloat()), it.y.coerceIn(0f, size.height.toFloat())))
                        },
                        onDrag = { cambio, _ ->
                            val punto = cambio.position
                            trazoActual.add(Offset(punto.x.coerceIn(0f, size.width.toFloat()), punto.y.coerceIn(0f, size.height.toFloat())))
                        },
                        onDragCancel = { trazoActual.clear() },
                        onDragEnd = { if (trazoActual.size > 1) trazos.add(trazoActual.toList()); trazoActual.clear() }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // Línea guía: solo se ve en pantalla, no se guarda en la imagen de la firma
                val y = size.height * .78f
                drawLine(GpColor.Border, Offset(24.dp.toPx(), y), Offset(size.width - 24.dp.toPx(), y), strokeWidth = 2.dp.toPx())
                (trazos + listOf(trazoActual.toList())).forEach { dibujarTrazo(it) }
            }
            if (trazos.isEmpty() && trazoActual.isEmpty()) Text("Firme sobre la línea", style = GpType.bodySm, color = GpColor.MutedForeground,
                modifier = Modifier.align(Alignment.Center))
        }
    }

    private fun DrawScope.dibujarTrazo(puntos: List<Offset>) {
        if (puntos.size < 2) return
        val path = Path().apply {
            moveTo(puntos.first().x, puntos.first().y)
            puntos.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, GpColor.Foreground, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    /** Dibuja la firma en un PNG con fondo blanco. */
    private fun guardarFirma(directorio: File, tam: IntSize, firma: List<List<Offset>>): File {
        val ancho = tam.width.coerceAtLeast(300)
        val alto = tam.height.coerceAtLeast(150)
        val bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint().apply {
            color = android.graphics.Color.rgb(15, 23, 42); strokeWidth = 5f; style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; isAntiAlias = true
        }
        firma.forEach { puntos ->
            val path = android.graphics.Path()
            path.moveTo(puntos.first().x, puntos.first().y)
            puntos.drop(1).forEach { path.lineTo(it.x, it.y) }
            canvas.drawPath(path, paint)
        }
        val archivo = File(directorio, "firma_${System.currentTimeMillis()}.png")
        try {
            FileOutputStream(archivo).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        return archivo
    }

    private fun confirmar() {
        val d = despacho.value ?: return
        val dest = destino.value ?: return
        val nombre = receptor.value
        val notas = observaciones.value
        val firma = trazos.toList()
        val dimensiones = tamanoFirma.value
        if (guardando.value || nombre.isBlank() || firma.isEmpty()) return
        UbicacionEntrega.impedimento(this)?.let { return Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        guardando.value = true
        io.execute {
            try {
                // Primero la ubicación: es la del momento en que se tocó Confirmar
                val ubicacion = UbicacionEntrega.tomar(applicationContext)
                val archivo = guardarFirma(registro.directorioEvidencias(d.id, dest.id), dimensiones, firma)
                val evidencia = registro.registrarEvidencia(d.id, dest.id, TipoEvidencia.FIRMA, archivo)
                registro.registrarEntrega(d.id, dest, ResultadoEntrega.COMPLETA, nombre, notas, evidencia.id, ubicacion)
                com.grupopecuario.gpscamiones.operacion.EnvioEnSegundoPlano.programar(applicationContext)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    DestinoActivity.abrir(this, dest.id)
                    finish()
                }
                runCatching { GPSSyncClient(applicationContext).vaciarPendientes() }
            } catch (e: Exception) {
                android.util.Log.e("GPRutas", "No se pudo registrar la entrega", e)
                runOnUiThread {
                    guardando.value = false
                    Toast.makeText(this, "No se pudo guardar la entrega. Intente nuevamente.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
