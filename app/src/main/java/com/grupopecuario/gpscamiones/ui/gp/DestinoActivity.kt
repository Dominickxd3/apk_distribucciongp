package com.grupopecuario.gpscamiones.ui.gp

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
        Column(Modifier.fillMaxSize().background(GpColores.Fondo)) {
            Encabezado(antetitulo = "Destino %02d".format(d.destino.orden), titulo = "Detalle del cliente", alVolver = { finish() })
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Tarjeta {
                    Text(d.destino.clienteNombre, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_place), null, tint = GpColores.PetroleoClaro, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(d.destino.direccion ?: "Dirección no registrada: use la ubicación del destino",
                            fontSize = 14.sp, color = GpColores.TextoSecundario)
                    }
                    EtiquetaEstadoDestino(d.estado)
                    d.llegadaMs?.let {
                        Text("Llegada registrada · ${Formato.hora(it)}", fontSize = 14.sp, color = GpColores.Verde, fontWeight = FontWeight.SemiBold)
                    }
                }
                val navegable = d.destino.tieneCoordenadas || d.destino.direccion != null
                BotonSecundario("Abrir Google Maps", icono = R.drawable.ic_navigation, habilitado = navegable) { navegar(d, "GOOGLE_MAPS") }
                BotonSecundario("Abrir Waze", icono = R.drawable.ic_navigation, habilitado = navegable) { navegar(d, "WAZE") }
                Documentos(d.destino)
                when {
                    d.estado.atendido -> Tarjeta {
                        EtiquetaEstadoDestino(d.estado)
                        Text("La entrega de este cliente ya fue registrada.", fontSize = 14.sp)
                    }
                    d.llegadaMs == null -> BotonPrincipal("Registrar llegada") { confirmarLlegada = true }
                    else -> BotonPrincipal("Registrar entrega") { EntregaActivity.abrir(this@DestinoActivity, d.destino.id) }
                }
            }
        }
        if (confirmarLlegada) {
            AlertDialog(
                onDismissRequest = { confirmarLlegada = false },
                title = { Text("Registrar llegada") },
                text = { Text("¿Confirma que llegó a ${d.destino.clienteNombre}?") },
                confirmButton = {
                    TextButton(onClick = { confirmarLlegada = false; registrarLlegada(d) }) { Text("Confirmar") }
                },
                dismissButton = { TextButton(onClick = { confirmarLlegada = false }) { Text("Cancelar") } }
            )
        }
    }

    @Composable
    private fun Documentos(destino: Destino) {
        Tarjeta {
            Text("Documentos asignados", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (destino.pedidos.isEmpty() && destino.guias.isEmpty()) {
                Text("La web aún no envía pedidos ni guías para este cliente.", fontSize = 14.sp, color = GpColores.TextoSecundario)
            }
            destino.guias.forEach { g -> Text("Guía ${g.numero} · ${Formato.kg(g.pesoKg)}", fontSize = 15.sp) }
            destino.pedidos.forEach { p ->
                var abierto by remember(p.id) { mutableStateOf(false) }
                HorizontalDivider(color = GpColores.Borde)
                Row(
                    Modifier.fillMaxWidth().clickable { abierto = !abierto }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pedido ${p.numero} · ${Formato.kg(p.pesoKg)}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(painterResource(if (abierto) R.drawable.ic_expand_less else R.drawable.ic_expand_more), "Ver productos",
                        tint = GpColores.TextoSecundario)
                }
                if (abierto) p.productos.forEach { pr ->
                    Text("• ${pr.nombre} — ${pr.cantidad.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }} ${pr.unidad}",
                        fontSize = 14.sp, color = GpColores.TextoSecundario)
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
