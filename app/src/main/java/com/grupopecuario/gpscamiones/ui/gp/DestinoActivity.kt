package com.grupopecuario.gpscamiones.ui.gp

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.despacho.CalculoDespacho
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.EstadoDestino
import java.util.concurrent.Executors

/** Detalle del cliente: dirección, navegación, documentos y registro de llegada. */
class DestinoActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DESTINO = "destino_id"
        fun abrir(context: Context, destinoId: String) {
            context.startActivity(Intent(context, DestinoActivity::class.java).putExtra(EXTRA_DESTINO, destinoId))
        }
    }

    private data class Datos(val despacho: Despacho, val destino: Destino, val estado: EstadoDestino, val llegadaMs: Long?)

    private val datos = mutableStateOf<Datos?>(null)
    private val io = Executors.newSingleThreadExecutor()
    private val registro by lazy { RegistroOperativo.getInstance(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ComposeView(this).apply {
            setContent { GpTema { datos.value?.let { Pantalla(it) } } }
        })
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
                    Toast.makeText(this, "El cliente ya no está en el despacho asignado", Toast.LENGTH_LONG).show()
                    finish()
                }
                return@execute
            }
            val avance = registro.avance(d.id)
            val estado = CalculoDespacho.estados(d, avance)[destino.id] ?: EstadoDestino.PENDIENTE
            runOnUiThread { datos.value = Datos(d, destino, estado, avance[destino.id]?.llegadaMs) }
        }
    }

    @Composable
    private fun Pantalla(d: Datos) {
        var confirmarLlegada by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(GpColores.Fondo).statusBarsPadding().navigationBarsPadding()) {
            Encabezado(antetitulo = "Destino %02d".format(d.destino.orden), titulo = "Detalle del cliente", alVolver = { finish() })
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Tarjeta {
                    Row(verticalAlignment = Alignment.Top) {
                        NumeroOrden(d.destino.orden)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(d.destino.clienteNombre, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            LineaIcono(R.drawable.lucide_map_pin, d.destino.direccion ?: "Dirección no registrada: use la ubicación del destino")
                            if (d.destino.pesoKg > 0) LineaIcono(R.drawable.lucide_truck, "Carga para este cliente: ${Formato.kg(d.destino.pesoKg)}", GpColores.Texto)
                            EtiquetaEstadoDestino(d.estado)
                            d.llegadaMs?.let {
                                Text("Llegada registrada a las ${Formato.hora(it)}", fontSize = 14.sp, color = GpColores.Verde, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                val navegable = d.destino.tieneCoordenadas || d.destino.direccion != null
                Text("CÓMO LLEGAR", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GpColores.TextoSecundario,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BotonNavegacion("Google Maps", Modifier.weight(1f), navegable, principal = true) { navegar(d, "GOOGLE_MAPS") }
                    BotonNavegacion("Waze", Modifier.weight(1f), navegable, principal = false) { navegar(d, "WAZE") }
                }
                Documentos(d.destino)
            }
            // Acción principal siempre visible, sin necesidad de desplazarse
            Surface(color = GpColores.Superficie, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    when {
                        d.estado.atendido -> Row(verticalAlignment = Alignment.CenterVertically) {
                            EtiquetaEstadoDestino(d.estado)
                            Spacer(Modifier.width(10.dp))
                            Text("Entrega ya registrada", fontSize = 14.sp, color = GpColores.TextoSecundario)
                        }
                        d.llegadaMs == null -> BotonPrincipal("Registrar llegada") { confirmarLlegada = true }
                        else -> BotonPrincipal("Registrar entrega") { EntregaActivity.abrir(this@DestinoActivity, d.destino.id) }
                    }
                }
            }
        }
        if (confirmarLlegada) {
            com.grupopecuario.gpscamiones.ui.ds.GpDialog(
                title = "¿Registrar llegada?",
                description = "Confirma que llegaste a ${d.destino.clienteNombre}.",
                confirmText = "Confirmar",
                onConfirm = { confirmarLlegada = false; registrarLlegada(d) },
                onDismiss = { confirmarLlegada = false },
                icon = R.drawable.lucide_map_pin
            )
        }
    }

    @Composable
    private fun BotonNavegacion(texto: String, modifier: Modifier, habilitado: Boolean, principal: Boolean, alPulsar: () -> Unit) {
        val forma = RoundedCornerShape(12.dp)
        val contenido: @Composable RowScope.() -> Unit = {
            Icon(painterResource(R.drawable.lucide_navigation), null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(texto, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        if (principal) {
            Button(onClick = alPulsar, enabled = habilitado, shape = forma,
                modifier = modifier.heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GpColores.PetroleoClaro), content = contenido)
        } else {
            OutlinedButton(onClick = alPulsar, enabled = habilitado, shape = forma,
                modifier = modifier.heightIn(min = 52.dp),
                border = BorderStroke(1.5.dp, GpColores.PetroleoClaro),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GpColores.PetroleoClaro), content = contenido)
        }
    }

    @Composable
    private fun Documentos(destino: Destino) {
        Tarjeta {
            Text("Documentos", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (destino.pedidos.isEmpty() && destino.guias.isEmpty()) {
                Text("La web aún no envía pedidos ni guías para este cliente.", fontSize = 14.sp, color = GpColores.TextoSecundario)
            }
            destino.guias.forEach { g ->
                Row(
                    Modifier.fillMaxWidth().background(GpColores.NeutroFondo, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Guía de remisión", fontSize = 12.sp, color = GpColores.TextoSecundario)
                        Text(g.numero, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(Formato.kg(g.pesoKg), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            destino.pedidos.forEach { p ->
                var abierto by remember(p.id) { mutableStateOf(destino.pedidos.size == 1) }
                Column(Modifier.fillMaxWidth().border(1.dp, GpColores.Borde, RoundedCornerShape(10.dp))) {
                    Row(
                        Modifier.fillMaxWidth().clickable { abierto = !abierto }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Pedido ${p.numero}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("${p.productos.size} ${if (p.productos.size == 1) "producto" else "productos"} · ${Formato.kg(p.pesoKg)}",
                                fontSize = 13.sp, color = GpColores.TextoSecundario)
                        }
                        Icon(painterResource(if (abierto) R.drawable.lucide_chevron_up else R.drawable.lucide_chevron_down), "Ver productos",
                            tint = GpColores.TextoSecundario)
                    }
                    if (abierto) p.productos.forEach { pr ->
                        HorizontalDivider(color = GpColores.Borde)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(pr.nombre, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text("${pr.cantidad.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }} ${pr.unidad}",
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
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
