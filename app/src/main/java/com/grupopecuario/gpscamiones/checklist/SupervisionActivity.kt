package com.grupopecuario.gpscamiones.checklist

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.LruCache
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.ui.ds.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private fun fecha(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.of("America/Lima")).format(FECHA)

/** Tarjeta de Inicio: solo aparece para supervisores y administradores. */
@Composable
internal fun puedeSupervisar(): Boolean =
    SupervisionClient.puedeRevisar(AuthManager.getInstance(LocalContext.current).getCurrentSession().role)

/** El supervisor revisa los checklists cerrados y firma. No puede cambiar lo que registró el conductor. */
class SupervisionActivity : AppCompatActivity() {

    companion object {
        private const val ACTUALIZAR_CADA_MS = 15_000L
        fun abrir(context: Context) = context.startActivity(Intent(context, SupervisionActivity::class.java))
    }

    private val cliente by lazy { SupervisionClient(applicationContext) }
    private val miniaturas = LruCache<String, Bitmap>(40)
    private var abierto by mutableStateOf<ChecklistRecibido?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (abierto != null) abierto = null else finish() }
        })
        setContentView(ComposeView(this).apply { setContent { GpTheme { Pantalla() } } })
    }

    private suspend fun <T> consultar(tarea: () -> T): Result<T> = withContext(Dispatchers.IO) { runCatching(tarea) }
    private fun mensaje(e: Throwable?) =
        (e as? FallaSupervision)?.message ?: "Sin conexión con el servidor. Revisa tu internet y reintenta."

    @Composable
    private fun Pantalla() {
        var pestana by remember { mutableIntStateOf(0) }
        var version by remember { mutableIntStateOf(0) }
        val posicion = rememberLazyListState()
        Column(Modifier.fillMaxSize().background(GpColor.Background).statusBarsPadding().navigationBarsPadding().imePadding()) {
            val c = abierto
            if (c != null) {
                GpTopBar(c.placa, subtitle = "Cerrado ${fecha(c.cerrada)}", onBack = { abierto = null })
                Detalle(c) { version++ }
            } else {
                GpTopBar("Conformidad de checklists", onBack = { finish() }, actions = {
                    GpIconButton(R.drawable.lucide_refresh_cw, "Actualizar", { version++ })
                })
                GpTabs(listOf("Pendientes", "Firmados"), pestana, { pestana = it }, Modifier.padding(GpSpace.gutter))
                val resultado by produceState<Result<List<ChecklistRecibido>>?>(null, pestana, version) {
                    value = null
                    // Con la lista abierta, lo que llega al servidor aparece solo.
                    repeatOnLifecycle(Lifecycle.State.STARTED) {
                        while (true) {
                            val nuevo = consultar {
                                cliente.lista(pestana == 1).also { if (pestana == 0) AvisosSupervisor.registrar(applicationContext, it) }
                            }
                            // Un corte breve de señal no borra lo que ya se ve.
                            if (nuevo.isSuccess || value?.isSuccess != true) {
                                if (posicion.firstVisibleItemIndex == 0) posicion.requestScrollToItem(0)
                                value = nuevo
                            }
                            delay(ACTUALIZAR_CADA_MS)
                        }
                    }
                }
                val lista = resultado?.getOrNull()
                when {
                    resultado == null -> Cargando()
                    lista == null -> Falla(mensaje(resultado?.exceptionOrNull())) { version++ }
                    lista.isEmpty() -> GpEmptyState(R.drawable.lucide_clipboard_list,
                        if (pestana == 0) "Nada pendiente de firma" else "Aún no hay checklists firmados",
                        if (pestana == 0) "Aquí aparecerán los checklists cuando los conductores los cierren y se envíen."
                        else "Los que firmes aparecerán aquí.")
                    else -> LazyColumn(Modifier.fillMaxSize(), posicion,
                        PaddingValues(start = GpSpace.gutter, end = GpSpace.gutter, bottom = GpSpace.xl),
                        verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                        items(lista, key = { it.celular + it.id }) { Fila(it) { abierto = it } }
                    }
                }
            }
        }
    }

    @Composable
    private fun Cargando() = Box(Modifier.fillMaxWidth().padding(GpSpace.xxl), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = "Cargando" }, color = GpColor.Foreground, strokeWidth = 2.dp)
    }

    @Composable
    private fun Falla(texto: String, reintentar: () -> Unit) = GpAlert("No se pudo cargar", Modifier.padding(GpSpace.gutter),
        description = texto, tone = GpTone.Warning, icon = R.drawable.lucide_triangle_alert,
        action = { GpButton("Reintentar", reintentar, variant = GpButtonVariant.Outline, fullWidth = true) })

    @Composable
    private fun Fila(c: ChecklistRecibido, abrir: () -> Unit) = GpCard(onClick = abrir) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.placa, style = GpType.heading, color = GpColor.Foreground)
                Text(c.inspector, style = GpType.bodySm, color = GpColor.Foreground)
                Text(fecha(c.cerrada), style = GpType.caption, color = GpColor.MutedForeground)
                c.programado?.aviso?.let { Text(it, style = GpType.caption, color = GpColor.Warning) }
                c.supervisor?.let { Text("Firmado por $it", style = GpType.caption, color = GpColor.MutedForeground) }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(GpSpace.xs)) {
                when {
                    c.riesgos > 0 -> GpBadge("Riesgo inmediato", GpBadgeVariant.Danger)
                    c.hallazgos > 0 -> GpBadge(if (c.hallazgos == 1) "1 falla" else "${c.hallazgos} fallas", GpBadgeVariant.Warning)
                    else -> GpBadge("Sin fallas", GpBadgeVariant.Success)
                }
                if (c.programado?.coincide == false) GpBadge("Otro chofer", GpBadgeVariant.Warning)
            }
        }
    }

    @Composable
    private fun Detalle(c: ChecklistRecibido, alFirmar: () -> Unit) {
        var version by remember(c) { mutableIntStateOf(0) }
        // Fuera de la lista: al desplazarse no se pierde lo que el supervisor ya escribió o firmó.
        var firma by remember(c) { mutableStateOf<Trazos>(emptyList()) }
        var observacion by remember(c) { mutableStateOf("") }
        val resultado by produceState<Result<ChecklistDetalle>?>(null, c, version) {
            value = null
            value = consultar { cliente.detalle(c) }
        }
        val d = resultado?.getOrNull()
        if (resultado == null) return Cargando()
        if (d == null) return Falla(mensaje(resultado?.exceptionOrNull())) { version++ }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(GpSpace.gutter), verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
            c.programado?.aviso?.let { aviso ->
                item("otro-chofer") {
                    GpAlert("Lo hizo otra persona", description = aviso, tone = GpTone.Warning, icon = R.drawable.lucide_triangle_alert)
                }
            }
            item("datos") {
                GpCard {
                    GpKeyValue("Realizado por", c.inspector)
                    c.programado?.let { GpKeyValue("Chofer programado", it.chofer) }
                    GpKeyValue("DNI", d.dni)
                    if (d.cargo.isNotBlank()) GpKeyValue("Cargo", d.cargo)
                    if (d.numero > 1) GpKeyValue("Checklist", "${d.numero} del día" + if (d.motivo.isBlank()) "" else " · ${d.motivo}")
                    GpKeyValue("Fallas", c.hallazgos.toString())
                    GpKeyValue("Riesgo inmediato", c.riesgos.toString())
                }
            }
            d.controles.groupBy { it.seccion }.forEach { (seccion, controles) ->
                item("s-$seccion") { GpSectionHeader(seccion, Modifier.padding(top = GpSpace.md)) }
                items(controles, key = { it.numero }) { Control(c, it, d.fotosRecibidas) }
            }
            if (d.notas.isNotBlank()) item("notas") {
                GpCard {
                    Text("Observaciones del conductor", style = GpType.heading, color = GpColor.Foreground)
                    Text(d.notas, style = GpType.bodySm, color = GpColor.Foreground)
                }
            }
            item("firma-conductor") {
                GpCard {
                    Text("Firma del conductor", style = GpType.heading, color = GpColor.Foreground)
                    Lienzo(d.firma, null)
                }
            }
            item("conformidad") {
                val lista = d.conformidad
                if (lista != null) GpAlert("Conformidad firmada", tone = GpTone.Success, icon = R.drawable.lucide_circle_check,
                    description = listOf("${lista.supervisor} · ${fecha(lista.firmada)}", lista.observacion).filter { it.isNotBlank() }.joinToString("\n"))
                else Conformidad(c, firma, { firma = it }, observacion, { observacion = it }) { version++; alFirmar() }
            }
        }
    }

    @Composable
    private fun Control(c: ChecklistRecibido, x: ControlRevisado, recibidas: Set<String>) =
        GpCard(borderColor = if (x.falla) GpColor.DangerBorder else GpColor.Border) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(end = GpSpace.sm)) {
                    Text("${x.numero}. ${x.nombre}", style = GpType.label, color = GpColor.Foreground)
                    Text(x.criterio, style = GpType.caption, color = GpColor.MutedForeground)
                }
                GpBadge(x.respuesta, if (x.falla) GpBadgeVariant.Danger else GpBadgeVariant.Secondary)
            }
            if (x.riesgo) Text("Riesgo inmediato", style = GpType.label, color = GpColor.Danger)
            if (x.detalle.isNotBlank()) Text(x.detalle, style = GpType.bodySm, color = GpColor.Foreground, modifier = Modifier.padding(top = GpSpace.xs))
            if (x.fotos.isNotEmpty()) Row(
                Modifier.fillMaxWidth().padding(top = GpSpace.sm).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)
            ) { x.fotos.forEachIndexed { i, foto -> key(foto) { Miniatura(c, foto, foto in recibidas, "Foto ${i + 1} de ${x.nombre}") } } }
        }

    @Composable
    private fun Miniatura(c: ChecklistRecibido, foto: String, recibida: Boolean, descripcion: String) {
        var ampliada by remember { mutableStateOf(false) }
        val forma = RoundedCornerShape(GpRadius.md)
        if (!recibida) return Box(Modifier.size(92.dp).clip(forma).background(GpColor.Muted).padding(6.dp), contentAlignment = Alignment.Center) {
            Text("Foto aún no recibida", style = GpType.micro, color = GpColor.MutedForeground)
        }
        Foto(c, foto, 320, ContentScale.Crop, descripcion,
            Modifier.size(92.dp).clip(forma).border(1.dp, GpColor.Border, forma).clickable(onClickLabel = "Ampliar") { ampliada = true })
        if (ampliada) AlertDialog(onDismissRequest = { ampliada = false }, containerColor = GpColor.Surface,
            title = { Text(descripcion, style = GpType.heading) },
            text = { Foto(c, foto, 1600, ContentScale.Fit, descripcion, Modifier.fillMaxWidth().height(360.dp)) },
            confirmButton = { TextButton(onClick = { ampliada = false }) { Text("Cerrar", color = GpColor.Foreground) } })
    }

    @Composable
    private fun Foto(c: ChecklistRecibido, foto: String, lado: Int, escala: ContentScale, descripcion: String, modifier: Modifier) {
        val imagen by produceState(miniaturas.get("$foto-$lado"), foto, lado) {
            if (value == null) value = consultar { reducir(cliente.foto(c, foto), lado) }.getOrNull()
                ?.also { if (lado <= 320) miniaturas.put("$foto-$lado", it) }
        }
        val lista = imagen
        if (lista != null) Image(lista.asImageBitmap(), descripcion, modifier, contentScale = escala)
        else Box(modifier.background(GpColor.Muted), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.lucide_camera), "Cargando foto", Modifier.size(20.dp), tint = GpColor.MutedForeground)
        }
    }

    private fun reducir(b: ByteArray, lado: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var n = 1
        while (maxOf(o.outWidth, o.outHeight) / (n * 2) >= lado) n *= 2
        return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = n })
    }

    @Composable
    private fun Conformidad(
        c: ChecklistRecibido, firma: Trazos, cambiarFirma: (Trazos) -> Unit,
        observacion: String, cambiarObservacion: (String) -> Unit, alGuardar: () -> Unit
    ) {
        val alcance = rememberCoroutineScope()
        var confirmar by remember { mutableStateOf(false) }
        var enviando by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val nombre = AuthManager.getInstance(LocalContext.current).getCurrentSession().displayName
        GpCard {
            Text("Conformidad del supervisor", style = GpType.heading, color = GpColor.Foreground)
            Text(nombre, style = GpType.bodySm, color = GpColor.MutedForeground)
            Spacer(Modifier.height(GpSpace.md))
            GpInput(observacion, { cambiarObservacion(it.take(500)) }, "Observación (opcional)", singleLine = false, enabled = !enviando)
            Spacer(Modifier.height(GpSpace.md))
            Text("Firma aquí con el dedo", style = GpType.label, color = GpColor.Foreground)
            Lienzo(firma, if (enviando) null else cambiarFirma)
            GpButton("Borrar firma", { cambiarFirma(emptyList()) }, variant = GpButtonVariant.Ghost, fullWidth = true, enabled = firma.isNotEmpty() && !enviando)
            error?.let { Text(it, style = GpType.bodySm, color = GpColor.Danger, modifier = Modifier.padding(vertical = GpSpace.sm)) }
            GpButton("Firmar conformidad", { confirmar = true }, fullWidth = true, enabled = firma.isNotEmpty(), loading = enviando)
        }
        if (confirmar) GpDialog("¿Firmar la conformidad?", "Quedará a tu nombre en el PDF del ${c.placa}. Después no se puede cambiar.",
            "Firmar", {
                confirmar = false; enviando = true; error = null
                alcance.launch {
                    consultar { cliente.firmar(c, firma, observacion) }.onSuccess { alGuardar() }.onFailure { error = mensaje(it) }
                    enviando = false
                }
            }, { confirmar = false })
    }

    /** Muestra una firma; con [cambiar] también permite dibujarla. */
    @Composable
    private fun Lienzo(trazos: Trazos, cambiar: ((Trazos) -> Unit)?) {
        var activo by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
        val actuales by rememberUpdatedState(trazos)
        val avisar by rememberUpdatedState(cambiar)
        val dibujo = if (cambiar == null) Modifier else Modifier.pointerInput(Unit) {
            fun punto(p: Offset) = (p.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) to (p.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
            detectDragGestures(onDragStart = { activo = listOf(punto(it)) },
                onDragEnd = {
                    if (activo.size > 1 && actuales.size < 100 && actuales.sumOf { it.size } + activo.size <= 10_000) avisar?.invoke(actuales + listOf(activo))
                    activo = emptyList()
                },
                onDragCancel = { activo = emptyList() }) { cambio, _ ->
                cambio.consume()
                if (activo.size < 2000) activo = activo + punto(cambio.position)
            }
        }
        val forma = RoundedCornerShape(GpRadius.md)
        Canvas(Modifier.fillMaxWidth().padding(top = GpSpace.sm).height(140.dp).border(1.dp, GpColor.Border, forma).then(dibujo)
            .semantics { contentDescription = if (trazos.isEmpty()) "Recuadro de firma vacío" else "Firma registrada" }) {
            (trazos + listOf(activo)).forEach { t -> t.zipWithNext().forEach { (a, b) ->
                drawLine(GpColor.Foreground, Offset(a.first * size.width, a.second * size.height),
                    Offset(b.first * size.width, b.second * size.height), 2.dp.toPx(), StrokeCap.Round)
            } }
        }
    }
}
