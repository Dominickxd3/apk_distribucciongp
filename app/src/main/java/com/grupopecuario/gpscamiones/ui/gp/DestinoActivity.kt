package com.grupopecuario.gpscamiones.ui.gp

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.grupopecuario.gpscamiones.CambiosOperativos
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.datos.EntregaRegistrada
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.despacho.CalculoDespacho
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.EstadoDestino
import com.grupopecuario.gpscamiones.despacho.Producto
import com.grupopecuario.gpscamiones.ui.ds.GpBadge
import com.grupopecuario.gpscamiones.ui.ds.GpBadgeVariant
import com.grupopecuario.gpscamiones.ui.ds.GpBottomSheet
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonSize
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpDialog
import com.grupopecuario.gpscamiones.ui.ds.GpIconButton
import com.grupopecuario.gpscamiones.ui.ds.GpRadius
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSettingsRow
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType
import java.util.concurrent.Executors
import kotlinx.coroutines.launch

/** Detalle del pedido: llegada, navegación y productos; al cerrarlo, el resumen de la entrega. */
class DestinoActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DESTINO = "destino_id"
        /** Reutiliza el detalle que ya esté abierto debajo, para que "Volver" no pase dos veces por el mismo pedido. */
        fun abrir(context: Context, destinoId: String) {
            context.startActivity(Intent(context, DestinoActivity::class.java).putExtra(EXTRA_DESTINO, destinoId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    private data class Datos(
        val despacho: Despacho,
        val destino: Destino,
        val estado: EstadoDestino,
        val llegadaMs: Long?,
        val entrega: EntregaRegistrada?,
        /** Otro pedido abierto, primero los que ya tienen llegada; null si no queda ninguno. */
        val siguienteId: String?
    )

    private val datos = mutableStateOf<Datos?>(null)
    private val io = Executors.newSingleThreadExecutor()
    private val registro by lazy { RegistroOperativo.getInstance(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ComposeView(this).apply {
            setContent { GpTema { datos.value?.let { key(it.destino.id) { Pantalla(it) } } } }
        })
        // El estado del envío cambia solo mientras se mira la entrega
        lifecycleScope.launch {
            CambiosOperativos.flujo.collect { if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) cargar() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        datos.value = null
    }

    override fun onResume() {
        super.onResume()
        cargar()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun cargar() {
        val id = intent.getStringExtra(EXTRA_DESTINO) ?: return finish()
        io.execute {
            val d = (DespachoRepository.getInstance(this).actual() as? EstadoDespacho.Disponible)?.despacho
            val destino = d?.destinos?.firstOrNull { it.id == id }
            if (d == null || destino == null) {
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    Toast.makeText(this, "Este pedido ya no está en tu camión", Toast.LENGTH_LONG).show()
                    finish()
                }
                return@execute
            }
            val avance = registro.avance(d.id)
            val estados = CalculoDespacho.estados(d, avance)
            val estado = estados[destino.id] ?: EstadoDestino.PENDIENTE
            val siguiente = d.destinos.filter { it.id != id && estados[it.id]?.atendido != true }
                .sortedWith(compareBy({ estados[it.id] != EstadoDestino.LLEGADA_REGISTRADA }, { it.orden })).firstOrNull()?.id
            val nuevos = Datos(d, destino, estado, avance[id]?.llegadaMs,
                if (estado.atendido) registro.entrega(d.id, id) else null, siguiente)
            runOnUiThread { if (intent.getStringExtra(EXTRA_DESTINO) == id) datos.value = nuevos }
        }
    }

    @Composable
    private fun Pantalla(d: Datos) {
        var confirmarLlegada by remember { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(GpColor.Surface).statusBarsPadding().navigationBarsPadding()) {
            GpTopBar("Detalle de entrega", subtitle = tituloPedido(d.destino), onBack = { finish() }) {
                GpIconButton(R.drawable.lucide_ellipsis_vertical, "Más opciones", { menu = true }, variant = GpButtonVariant.Ghost)
            }
            Column(
                Modifier.weight(1f).background(GpColor.Background).verticalScroll(rememberScrollState()).padding(GpSpace.gutter),
                verticalArrangement = Arrangement.spacedBy(GpSpace.md)
            ) {
                PasosEntrega(when { d.estado.atendido -> 4; d.llegadaMs != null -> 2; else -> 1 })
                if (d.estado.atendido) Finalizada(d) else PorEntregar(d)
            }
            GpSeparator()
            Column(Modifier.padding(horizontal = GpSpace.gutter, vertical = GpSpace.md)) {
                when {
                    d.estado.atendido -> {
                        d.siguienteId?.let {
                            GpButton("Siguiente entrega", { abrir(this@DestinoActivity, it) }, size = GpButtonSize.Lg,
                                trailingIcon = R.drawable.lucide_arrow_right, fullWidth = true)
                        }
                        GpButton("Volver a mis pedidos", { MainActivity.abrirMiRuta(this@DestinoActivity); finish() },
                            variant = if (d.siguienteId == null) GpButtonVariant.Primary else GpButtonVariant.Ghost, fullWidth = true)
                    }
                    d.llegadaMs == null -> GpButton("Registrar llegada", { confirmarLlegada = true }, size = GpButtonSize.Lg,
                        icon = R.drawable.lucide_map_pin, fullWidth = true)
                    else -> GpButton("Registrar entrega", { EntregaActivity.abrir(this@DestinoActivity, d.destino.id) },
                        size = GpButtonSize.Lg, trailingIcon = R.drawable.lucide_arrow_right, fullWidth = true)
                }
            }
        }
        if (confirmarLlegada) GpDialog(
            title = "¿Registrar llegada?",
            description = "Confirma que llegaste a ${d.destino.clienteNombre}.",
            confirmText = "Confirmar",
            onConfirm = { confirmarLlegada = false; registrarLlegada(d) },
            onDismiss = { confirmarLlegada = false },
            icon = R.drawable.lucide_map_pin
        )
        if (menu) GpBottomSheet({ menu = false }, tituloPedido(d.destino)) {
            d.destino.direccion?.let { GpSettingsRow(R.drawable.lucide_map_pin, "Copiar dirección", onClick = { menu = false; copiar("Dirección", it) }) }
            GpSettingsRow(R.drawable.lucide_copy, "Copiar número de pedido", onClick = {
                menu = false; copiar("Pedido", d.destino.pedidos.joinToString(", ") { it.numero }.ifBlank { tituloPedido(d.destino) })
            })
            if (d.estado.atendido && navegable(d.destino))
                GpSettingsRow(R.drawable.lucide_navigation, "Ver en Google Maps", onClick = { menu = false; navegar(d, "GOOGLE_MAPS") })
        }
    }

    // ---------- Antes de cerrar ----------

    @Composable
    private fun PorEntregar(d: Datos) {
        val productos = d.destino.pedidos.sumOf { it.productos.size }
        GpCard {
            Text(d.destino.clienteNombre, style = GpType.heading, color = GpColor.Foreground)
            Direccion(d.destino)
            Row(Modifier.padding(top = GpSpace.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.lucide_package), null, tint = GpColor.Foreground, modifier = Modifier.size(16.dp))
                Text(Formato.kg(d.destino.pesoKg), style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.padding(start = GpSpace.sm))
                if (productos > 0) Text(" · $productos ${if (productos == 1) "producto" else "productos"}",
                    style = GpType.caption, color = GpColor.MutedForeground)
                Spacer(Modifier.weight(1f))
                if (d.llegadaMs == null) GpBadge("Por llegar")
                else GpBadge("Llegada ${Formato.hora(d.llegadaMs)}", GpBadgeVariant.Info)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
            BotonNavegacion("Google Maps", Modifier.weight(1f), navegable(d.destino)) { navegar(d, "GOOGLE_MAPS") }
            BotonNavegacion("Waze", Modifier.weight(1f), navegable(d.destino)) { navegar(d, "WAZE") }
        }
        GpCard {
            Text("Productos del pedido", style = GpType.subheading, color = GpColor.Foreground)
            if (d.destino.pedidos.isEmpty() && d.destino.guias.isEmpty()) Text("La web aún no envía los productos de este cliente.",
                style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.sm))
            d.destino.pedidos.forEach { p ->
                GpSeparator(Modifier.padding(vertical = GpSpace.md))
                if (d.destino.pedidos.size > 1) Text("Pedido ${p.numero} · ${Formato.kg(p.pesoKg)}", style = GpType.caption,
                    color = GpColor.MutedForeground, modifier = Modifier.padding(bottom = GpSpace.sm))
                Column(verticalArrangement = Arrangement.spacedBy(GpSpace.md)) {
                    p.productos.forEach { FilaProducto(it, if (p.productos.size == 1) p.pesoKg else null) }
                }
            }
            d.destino.guias.forEach { g ->
                GpSeparator(Modifier.padding(vertical = GpSpace.md))
                Row {
                    Text("Guía ${g.numero}", style = GpType.label, color = GpColor.Foreground, modifier = Modifier.weight(1f))
                    Text(Formato.kg(g.pesoKg), style = GpType.numeric, color = GpColor.Foreground)
                }
            }
        }
    }

    @Composable
    private fun FilaProducto(p: Producto, pesoKg: Double?) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(p.nombre, style = GpType.label, color = GpColor.Foreground)
                if (pesoKg != null && pesoKg > 0) Text(Formato.kg(pesoKg), style = GpType.caption, color = GpColor.MutedForeground)
            }
            Text("${cantidadTexto(p.cantidad)} ${p.unidad}", style = GpType.numeric, color = GpColor.Foreground,
                modifier = Modifier.padding(start = GpSpace.md))
        }
    }

    @Composable
    private fun Direccion(d: Destino) {
        Row(Modifier.padding(top = GpSpace.xs), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.lucide_map_pin), null, tint = GpColor.MutedForeground, modifier = Modifier.size(13.dp))
            Text(d.direccion ?: "Dirección no registrada", style = GpType.caption, color = GpColor.MutedForeground,
                modifier = Modifier.padding(start = GpSpace.xs))
        }
    }

    @Composable
    private fun BotonNavegacion(texto: String, modifier: Modifier, habilitado: Boolean, alPulsar: () -> Unit) {
        val color = if (habilitado) GpColor.Foreground else GpColor.Ring
        GpCard(modifier, onClick = if (habilitado) alPulsar else null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                Icon(painterResource(R.drawable.lucide_navigation), null, tint = color, modifier = Modifier.size(18.dp))
                Text(texto, style = GpType.label, color = color, maxLines = 1)
            }
        }
    }

    // ---------- Ya cerrado ----------

    @Composable
    private fun Finalizada(d: Datos) {
        val e = d.entrega
        val completa = d.estado == EstadoDestino.ENTREGADO
        val tono = when (d.estado) {
            EstadoDestino.ENTREGADO -> GpTone.Success
            EstadoDestino.PARCIAL -> GpTone.Warning
            else -> GpTone.Danger
        }
        GpCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(52.dp).background(tono.bg, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(if (completa) R.drawable.lucide_circle_check else R.drawable.lucide_circle_alert), null,
                        tint = tono.fg, modifier = Modifier.size(28.dp))
                }
                Text(if (completa) "Entrega finalizada" else d.estado.etiqueta, style = GpType.title, color = GpColor.Foreground,
                    modifier = Modifier.padding(top = GpSpace.md))
                val (envio, color) = when {
                    e == null || e.enviada && e.archivosEnviados -> "Sincronizada correctamente" to GpColor.Success
                    e.enviada -> "Entrega enviada · faltan las fotos o la firma" to GpColor.Warning
                    else -> "Guardada en el celular · se enviará sola" to GpColor.Warning
                }
                if (e != null) Text(envio, style = GpType.caption, color = color, textAlign = TextAlign.Center, modifier = Modifier.padding(top = GpSpace.xs))
            }
        }
        GpCard {
            Text(d.destino.clienteNombre, style = GpType.subheading, color = GpColor.Foreground)
            Direccion(d.destino)
            val productos = d.destino.pedidos.flatMap { it.productos }
            Column(Modifier.padding(top = GpSpace.sm), verticalArrangement = Arrangement.spacedBy(GpSpace.xs)) {
                productos.forEach { p ->
                    Row {
                        Text(p.nombre, style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.weight(1f))
                        Text("${cantidadTexto(p.cantidad)} ${p.unidad}" + if (productos.size == 1) " · ${Formato.kg(d.destino.pesoKg)}" else "",
                            style = GpType.micro, color = GpColor.Foreground, modifier = Modifier.padding(start = GpSpace.md))
                    }
                }
                if (productos.size != 1) Text("Total ${Formato.kg(d.destino.pesoKg)}", style = GpType.micro, color = GpColor.Foreground)
            }
            if (e != null) {
                GpSeparator(Modifier.padding(vertical = GpSpace.md))
                Row {
                    Hora("Llegada", d.llegadaMs?.let(Formato::hora) ?: "—")
                    Hora("Entrega", Formato.hora(e.confirmadaMs))
                    Hora("Atención", d.llegadaMs?.let { Formato.duracion((e.confirmadaMs - it).coerceAtLeast(0) / 1000) } ?: "—")
                }
            }
        }
        if (e != null) Conformidad(e)
    }

    @Composable
    private fun androidx.compose.foundation.layout.RowScope.Hora(etiqueta: String, valor: String) = Column(Modifier.weight(1f)) {
        Text(etiqueta, style = GpType.caption, color = GpColor.MutedForeground)
        Text(valor, style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.padding(top = 2.dp))
    }

    @Composable
    private fun Conformidad(e: EntregaRegistrada) {
        var ampliada by remember { mutableStateOf<String?>(null) }
        GpCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Conformidad", style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
                GpBadge("Registrada", GpBadgeVariant.Success)
            }
            Text("Recibido por", style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.xs))
            Text(e.receptor?.ifBlank { null } ?: "No registrado", style = GpType.label, color = GpColor.Foreground)
            e.rutaFirma?.let {
                FotoEnPantalla(it, 900, ContentScale.Fit, "Firma del receptor", Modifier.fillMaxWidth().height(110.dp).padding(vertical = GpSpace.sm))
                GpSeparator()
                Text("Firma del receptor", style = GpType.caption, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.xs))
            }
            GpSeparator(Modifier.padding(vertical = GpSpace.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Evidencias", style = GpType.subheading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
                Text("${e.rutasFotos.size} ${if (e.rutasFotos.size == 1) "fotografía" else "fotografías"}", style = GpType.caption, color = GpColor.MutedForeground)
            }
            if (e.rutasFotos.isEmpty()) Text("Sin fotografías.", style = GpType.caption, color = GpColor.MutedForeground)
            e.rutasFotos.chunked(2).forEach { fila ->
                Row(Modifier.padding(top = GpSpace.sm), horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                    fila.forEach { ruta ->
                        FotoEnPantalla(ruta, 512, ContentScale.Crop, "Ver fotografía", Modifier.weight(1f).aspectRatio(1.6f)
                            .clip(RoundedCornerShape(GpRadius.lg)).background(GpColor.Muted).clickable(role = Role.Button) { ampliada = ruta })
                    }
                    if (fila.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            GpSeparator(Modifier.padding(vertical = GpSpace.md))
            Text("Observaciones", style = GpType.caption, color = GpColor.MutedForeground)
            Text(e.observaciones?.ifBlank { null } ?: "Sin observaciones.", style = GpType.bodySm, color = GpColor.Foreground)
        }
        ampliada?.let { VisorFoto(it) { ampliada = null } }
    }

    // ---------- Acciones ----------

    private fun navegable(d: Destino) = d.tieneCoordenadas || d.direccion != null

    private fun copiar(etiqueta: String, texto: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(etiqueta, texto))
        Toast.makeText(this, "$etiqueta copiado".let { if (etiqueta == "Dirección") "Dirección copiada" else it }, Toast.LENGTH_SHORT).show()
    }

    private fun registrarLlegada(d: Datos) {
        io.execute {
            registro.registrarLlegada(d.despacho.id, d.destino)
            runOnUiThread {
                // Solo confirmación operativa: no se informa ninguna validación geográfica
                Toast.makeText(this, "Llegada registrada", Toast.LENGTH_SHORT).show()
                cargar()
            }
        }
    }

    private fun navegar(d: Datos, app: String) {
        val destino = d.destino
        val consulta = if (destino.tieneCoordenadas) "${destino.latitud},${destino.longitud}"
        else Uri.encode(destino.direccion ?: return)
        val (uri, paquete, nombre) = if (app == "WAZE") {
            val q = if (destino.tieneCoordenadas) "ll=$consulta" else "q=$consulta"
            Triple(Uri.parse("https://waze.com/ul?$q&navigate=yes"), "com.waze", "Waze")
        } else {
            Triple(Uri.parse("google.navigation:q=$consulta"), "com.google.android.apps.maps", "Google Maps")
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(paquete))
            io.execute { registro.registrarNavegacion(d.despacho.id, destino, app) }
        } catch (e: ActivityNotFoundException) {
            if (app == "GOOGLE_MAPS") {
                // Sin Google Maps: cualquier app de mapas instalada
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$consulta")))
                    io.execute { registro.registrarNavegacion(d.despacho.id, destino, "GEO") }
                    return
                } catch (_: ActivityNotFoundException) { }
            }
            Toast.makeText(this, "$nombre no está instalado en este celular", Toast.LENGTH_LONG).show()
        }
    }
}
