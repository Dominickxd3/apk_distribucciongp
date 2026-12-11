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
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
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
    private val resultado = mutableStateOf<ResultadoEntrega?>(null)
    private val trazos = mutableStateListOf<List<Offset>>()
    private val trazoActual = mutableStateListOf<Offset>()
    private val tamanoFirma = mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)
    private val guardando = mutableStateOf(false)

    private var fotoPendiente: Pair<File, TipoEvidencia>? = null

    private val camara = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val (archivo, tipo) = fotoPendiente ?: return@registerForActivityResult
        fotoPendiente = null
        if (!ok || !archivo.exists() || archivo.length() == 0L) {
            archivo.delete()
            return@registerForActivityResult
        }
        val d = despacho.value ?: return@registerForActivityResult
        val dest = destino.value ?: return@registerForActivityResult
        io.execute {
            val ev = registro.registrarEvidencia(d.id, dest.id, tipo, archivo,
                guia = dest.guias.firstOrNull()?.numero.takeIf { tipo == TipoEvidencia.FOTO_GUIA })
            runOnUiThread { evidencias.add(ev) }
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
        Column(Modifier.fillMaxSize().background(GpColores.Fondo)) {
            Encabezado(antetitulo = guia?.let { "Guía $it" } ?: "Destino %02d".format(dest.orden),
                titulo = "Registrar entrega", alVolver = { finish() })
            Column(
                Modifier.imePadding().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(dest.clienteNombre, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                BotonFoto("Fotografía del producto", TipoEvidencia.FOTO_PRODUCTO)
                BotonFoto("Fotografía de guía firmada", TipoEvidencia.FOTO_GUIA)

                Text("Resultado de la entrega", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Tarjeta {
                    ResultadoEntrega.entries.forEach { r ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                .selectable(selected = resultado.value == r, onClick = { resultado.value = r }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = resultado.value == r, onClick = { resultado.value = r })
                            Text(r.etiqueta, fontSize = 15.sp)
                        }
                    }
                }
                OutlinedTextField(
                    value = receptor.value, onValueChange = { receptor.value = it.take(120) },
                    label = { Text("Nombre del receptor") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Firma de conformidad", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { trazos.clear(); trazoActual.clear() }) { Text("Borrar firma") }
                }
                AreaFirma()
                OutlinedTextField(
                    value = observaciones.value, onValueChange = { observaciones.value = it.take(500) },
                    label = { Text("Observaciones") }, minLines = 2, modifier = Modifier.fillMaxWidth()
                )
                val r = resultado.value
                val faltante = when {
                    r == null -> "Seleccione el resultado de la entrega"
                    r.requiereConformidad && receptor.value.isBlank() -> "Ingrese el nombre del receptor"
                    r.requiereConformidad && trazos.isEmpty() -> "Falta la firma de conformidad"
                    r.requiereObservacion && observaciones.value.isBlank() -> "Describa lo ocurrido en observaciones"
                    else -> null
                }
                if (faltante != null) Text(faltante, fontSize = 13.sp, color = GpColores.TextoSecundario)
                BotonPrincipal(if (guardando.value) "Guardando…" else "Confirmar entrega",
                    habilitado = faltante == null && !guardando.value) { confirmar() }
            }
        }
    }

    @Composable
    private fun BotonFoto(texto: String, tipo: TipoEvidencia) {
        val cantidad = evidencias.count { it.tipo == tipo }
        OutlinedButton(
            onClick = { tomarFoto(tipo) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (cantidad > 0) GpColores.Verde else GpColores.Borde)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_camera), null, tint = GpColores.Petroleo, modifier = Modifier.size(26.dp))
                Text(texto, color = GpColores.Texto, fontSize = 14.sp)
                if (cantidad > 0) Text("$cantidad ${if (cantidad == 1) "foto guardada" else "fotos guardadas"}",
                    color = GpColores.Verde, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun AreaFirma() {
        Box(
            Modifier.fillMaxWidth().height(170.dp)
                .background(Color.White, RoundedCornerShape(12.dp))
                .border(1.dp, GpColores.Borde, RoundedCornerShape(12.dp))
                .onSizeChanged { tamanoFirma.value = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { trazoActual.clear(); trazoActual.add(it) },
                        onDrag = { cambio, _ -> trazoActual.add(cambio.position) },
                        onDragEnd = { if (trazoActual.size > 1) trazos.add(trazoActual.toList()); trazoActual.clear() }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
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
                Text("Firme aquí", color = GpColores.TextoSecundario, modifier = Modifier.align(Alignment.Center))
            }
        }
    }

    /** Dibuja la firma en un PNG con fondo blanco. */
    private fun guardarFirma(directorio: File): File? {
        if (trazos.isEmpty()) return null
        val tam = tamanoFirma.value
        val ancho = tam.width.coerceAtLeast(300)
        val alto = tam.height.coerceAtLeast(150)
        val bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint().apply {
            color = android.graphics.Color.rgb(15, 23, 42); strokeWidth = 5f; style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; isAntiAlias = true
        }
        trazos.forEach { puntos ->
            val path = android.graphics.Path()
            path.moveTo(puntos.first().x, puntos.first().y)
            puntos.drop(1).forEach { path.lineTo(it.x, it.y) }
            canvas.drawPath(path, paint)
        }
        val archivo = File(directorio, "firma_${System.currentTimeMillis()}.png")
        FileOutputStream(archivo).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return archivo
    }

    private fun confirmar() {
        val d = despacho.value ?: return
        val dest = destino.value ?: return
        val r = resultado.value ?: return
        guardando.value = true
        val firmaArchivo = try { guardarFirma(registro.directorioEvidencias(d.id, dest.id)) } catch (e: Exception) { null }
        io.execute {
            try {
                val firma = firmaArchivo?.let { registro.registrarEvidencia(d.id, dest.id, TipoEvidencia.FIRMA, it) }
                registro.registrarEntrega(d.id, dest, r, receptor.value, observaciones.value, firma?.id)
                runOnUiThread {
                    Toast.makeText(this, "Entrega registrada", Toast.LENGTH_SHORT).show()
                    finish()
                }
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
