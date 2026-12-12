package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.grupopecuario.gpscamiones.GPSSyncClient
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.datos.EvidenciaRegistrada
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.datos.TipoEvidencia
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.ResultadoEntrega
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
            runOnUiThread {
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
        val guia = dest.guias.firstOrNull()?.numero
        val faltante = when {
            receptor.value.isBlank() -> "Ingrese el nombre del receptor"
            trazos.isEmpty() -> "Falta la firma de conformidad"
            else -> null
        }
        val fotos = evidencias.filter { it.tipo != TipoEvidencia.FIRMA }

        Column(Modifier.fillMaxSize().background(GpColores.Fondo).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Encabezado(
                antetitulo = "Registrar entrega · " + (guia?.let { "Guía $it" } ?: "Destino %02d".format(dest.orden)),
                titulo = dest.clienteNombre,
                alVolver = { finish() }
            )
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Seccion(1, "Evidencia fotográfica", completa = fotos.isNotEmpty()) {
                    EvidenciaFotografica(fotos)
                }

                Seccion(
                    2, "Conformidad del cliente",
                    completa = receptor.value.isNotBlank() && trazos.isNotEmpty(),
                    requisito = true
                ) {
                    OutlinedTextField(
                        value = receptor.value, onValueChange = { receptor.value = it.take(120) },
                        label = { Text("Nombre de quien recibe") }, singleLine = true,
                        shape = RoundedCornerShape(12.dp), colors = coloresCampo(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)) {
                        Text("Firma", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = GpColores.Texto, modifier = Modifier.weight(1f))
                        if (trazos.isNotEmpty()) {
                            TextButton(onClick = { trazos.clear(); trazoActual.clear() }) {
                                Text("Borrar firma", color = GpColores.Rojo)
                            }
                        }
                    }
                    AreaFirma()
                }

                Seccion(
                    3, "Observaciones",
                    completa = observaciones.value.isNotBlank(),
                    requisito = false
                ) {
                    OutlinedTextField(
                        value = observaciones.value, onValueChange = { observaciones.value = it.take(500) },
                        placeholder = { Text("Ej.: faltó un saco, el cliente no se encontraba…", color = GpColores.TextoSecundario) },
                        supportingText = { Text("${observaciones.value.length}/500", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End) },
                        minLines = 3, shape = RoundedCornerShape(12.dp), colors = coloresCampo(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            BarraConfirmar(faltante)
        }
    }

    /** Tarjeta numerada; el número pasa a una marca verde cuando el paso está completo. */
    @Composable
    private fun Seccion(
        numero: Int,
        titulo: String,
        completa: Boolean,
        requisito: Boolean? = null,
        contenido: @Composable ColumnScope.() -> Unit
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = GpColores.Superficie),
            border = BorderStroke(1.dp, GpColores.Borde)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(28.dp).background(if (completa) GpColores.Verde else GpColores.Contenedor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (completa) "✓" else "$numero",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (completa) Color.White else GpColores.Petroleo
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(titulo, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GpColores.Texto, modifier = Modifier.weight(1f))
                    when (requisito) {
                        true -> Etiqueta("Obligatorio", GpColores.Ambar, GpColores.AmbarFondo)
                        false -> Etiqueta("Opcional", GpColores.Neutro, GpColores.NeutroFondo)
                        null -> Unit
                    }
                }
                contenido()
            }
        }
    }

    @Composable
    private fun EvidenciaFotografica(fotos: List<EvidenciaRegistrada>) {
        val vistaPrevia = remember { mutableStateOf<EvidenciaRegistrada?>(null) }
        val forma = RoundedCornerShape(14.dp)
        if (fotos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(fotos, key = { it.id }) { foto ->
                    FotoEnPantalla(
                        foto, 256, ContentScale.Crop, null,
                        Modifier.size(96.dp).clip(forma).background(GpColores.Contenedor)
                            .clickable(role = Role.Button, onClickLabel = "Ver fotografía") {
                                vistaPrevia.value = foto
                            }
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(forma)
                .background(GpColores.Contenedor).border(1.dp, GpColores.Borde, forma)
                .clickable(role = Role.Button) { tomarFoto(TipoEvidencia.FOTO_PRODUCTO) }
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.lucide_camera), null, tint = GpColores.Petroleo)
            Text(if (fotos.isEmpty()) "Tomar foto" else "Agregar foto", color = GpColores.Texto)
        }

        vistaPrevia.value?.let { foto ->
            Dialog(onDismissRequest = { vistaPrevia.value = null }) {
                Surface(shape = forma) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        FotoEnPantalla(foto, 1280, ContentScale.Fit, "Vista previa de la evidencia",
                            Modifier.fillMaxWidth().height(300.dp))
                        TextButton(onClick = { vistaPrevia.value = null }) { Text("Cerrar") }
                    }
                }
            }
        }
    }

    @Composable
    private fun FotoEnPantalla(
        foto: EvidenciaRegistrada,
        maxPx: Int,
        escala: ContentScale,
        descripcion: String?,
        modifier: Modifier
    ) {
        val vista = produceState<Bitmap?>(null, foto.rutaArchivo, maxPx) {
            value = withContext(Dispatchers.IO) {
                val archivo = File(foto.rutaArchivo)
                try {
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
            }
        }
        val imagen = vista.value
        if (imagen != null) {
            Image(imagen.asImageBitmap(), descripcion, modifier, contentScale = escala)
        } else {
            Box(modifier, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.lucide_camera), descripcion, tint = GpColores.TextoSecundario)
            }
        }
    }

    @Composable
    private fun AreaFirma() {
        val forma = RoundedCornerShape(12.dp)
        Box(
            Modifier.fillMaxWidth().height(180.dp)
                .clip(forma)
                .background(Color.White, forma)
                .border(1.dp, GpColores.PetroleoClaro.copy(alpha = .35f), forma)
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
                val y = size.height * .74f
                drawLine(GpColores.Borde, Offset(24.dp.toPx(), y), Offset(size.width - 24.dp.toPx(), y), strokeWidth = 2.dp.toPx())
                (trazos + listOf(trazoActual.toList())).forEach { puntos ->
                    if (puntos.size < 2) return@forEach
                    val path = Path().apply {
                        moveTo(puntos.first().x, puntos.first().y)
                        puntos.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(path, Color(0xFF0F172A), style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            if (trazos.isEmpty() && trazoActual.isEmpty()) {
                Text("✕  Firme sobre la línea", color = GpColores.TextoSecundario, fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 52.dp))
            }
        }
    }

    /** Barra fija inferior: el botón siempre queda a la vista, aunque la pantalla sea larga. */
    @Composable
    private fun BarraConfirmar(faltante: String?) {
        Surface(color = GpColores.Superficie, shadowElevation = 10.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (faltante != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(GpColores.Ambar, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(faltante, fontSize = 13.sp, color = GpColores.TextoSecundario)
                    }
                }
                BotonPrincipal(if (guardando.value) "Guardando…" else "Confirmar entrega",
                    habilitado = faltante == null && !guardando.value) { confirmar() }
            }
        }
    }

    @Composable
    private fun coloresCampo() = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = GpColores.Petroleo,
        unfocusedBorderColor = GpColores.Borde,
        focusedLabelColor = GpColores.Petroleo,
        focusedContainerColor = Color.White,
        unfocusedContainerColor = Color.White
    )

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
        guardando.value = true
        io.execute {
            try {
                val archivo = guardarFirma(registro.directorioEvidencias(d.id, dest.id), dimensiones, firma)
                val evidencia = registro.registrarEvidencia(d.id, dest.id, TipoEvidencia.FIRMA, archivo)
                registro.registrarEntrega(d.id, dest, ResultadoEntrega.COMPLETA, nombre, notas, evidencia.id)
                runOnUiThread {
                    Toast.makeText(this, "Entrega registrada", Toast.LENGTH_SHORT).show()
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
