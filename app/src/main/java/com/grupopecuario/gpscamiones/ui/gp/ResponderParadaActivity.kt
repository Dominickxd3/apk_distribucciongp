package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.datos.EstadoRespuesta
import com.grupopecuario.gpscamiones.datos.MotivoParada
import com.grupopecuario.gpscamiones.datos.ParadaRegistrada
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.notificaciones.StopAlertManager
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

/**
 * Respuesta a una parada prolongada. No se preselecciona ningún motivo. Cerrar sin
 * responder deja la alerta pendiente (queda constancia y se puede responder luego).
 */
class ResponderParadaActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_STOP_ID = "stop_id"
        fun abrir(context: Context, stopId: String) {
            context.startActivity(Intent(context, ResponderParadaActivity::class.java).putExtra(EXTRA_STOP_ID, stopId))
        }
    }

    private val io = Executors.newSingleThreadExecutor()
    private val registro by lazy { RegistroOperativo.getInstance(this) }
    private val parada = mutableStateOf<ParadaRegistrada?>(null)
    private val clienteAjeno = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ComposeView(this).apply { setContent { GpTema { parada.value?.let { Pantalla(it) } } } })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = cerrarSinResponder()
        })
        cargar(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cargar(intent)
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun cargar(intent: Intent) {
        val stopId = intent.getStringExtra(EXTRA_STOP_ID) ?: return finish()
        io.execute {
            val p = registro.parada(stopId)
            val ajeno = registro.clienteAjeno(stopId)
            runOnUiThread { clienteAjeno.value = ajeno; if (p == null) finish() else parada.value = p }
        }
    }

    @Composable
    private fun Pantalla(p: ParadaRegistrada) {
        var motivo by remember(p.stopId) { mutableStateOf<MotivoParada?>(null) }
        var detalle by remember(p.stopId) { mutableStateOf("") }
        var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(p.stopId) { while (true) { delay(1000); ahora = System.currentTimeMillis() } }
        val yaRespondida = p.estado == EstadoRespuesta.RESPONDIDA

        Column(Modifier.fillMaxSize().background(GpColores.Fondo).statusBarsPadding().navigationBarsPadding()) {
            Encabezado(antetitulo = "GP Rutas · Notificación operativa", titulo = "Parada prolongada detectada")
            Column(
                Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (p.finMs == null)
                        "El vehículo permanece detenido desde hace ${Formato.duracion(p.duracionSegundos(ahora))}. Por favor, indique el motivo."
                    else "El vehículo estuvo detenido ${Formato.duracion(p.duracionSegundos(ahora))}. Por favor, indique el motivo.",
                    fontSize = 16.sp
                )
                clienteAjeno.value?.let {
                    com.grupopecuario.gpscamiones.ui.ds.GpAlert("Este cliente no está en tu despacho", description = it,
                        tone = com.grupopecuario.gpscamiones.ui.ds.GpTone.Warning, icon = com.grupopecuario.gpscamiones.R.drawable.lucide_map_pin)
                }
                Tarjeta {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (p.finMs == null) "Tiempo detenido" else "Duración de la parada",
                            fontSize = 14.sp, color = GpColores.TextoSecundario, modifier = Modifier.weight(1f))
                        Text(Formato.cronometro(p.duracionSegundos(ahora)), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Desde las ${Formato.hora(p.inicioMs)}", fontSize = 13.sp, color = GpColores.TextoSecundario)
                }
                if (yaRespondida) {
                    Etiqueta("Respondida: ${p.motivo?.etiqueta ?: ""}", GpColores.Verde, GpColores.VerdeFondo)
                    BotonPrincipal("Cerrar") { finish() }
                    return@Column
                }
                Text("Responda solo cuando sea seguro hacerlo.", fontSize = 14.sp, color = GpColores.Ambar, fontWeight = FontWeight.SemiBold)
                Tarjeta {
                    MotivoParada.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .selectable(selected = motivo == m, onClick = { motivo = m }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = motivo == m, onClick = { motivo = m })
                            Text(m.etiqueta, fontSize = 16.sp)
                        }
                    }
                }
                if (motivo == MotivoParada.OTRO) {
                    OutlinedTextField(
                        value = detalle, onValueChange = { detalle = it.take(300) },
                        label = { Text("Describa el motivo (obligatorio)") }, minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                val valido = motivo != null && (motivo != MotivoParada.OTRO || detalle.isNotBlank())
                BotonPrincipal("Registrar motivo", habilitado = valido) {
                    val m = motivo ?: return@BotonPrincipal
                    io.execute {
                        registro.registrarRespuesta(p.stopId, m, detalle.takeIf { m == MotivoParada.OTRO || it.isNotBlank() })
                        runOnUiThread {
                            StopAlertManager.retirar(this@ResponderParadaActivity, p.stopId)
                            Toast.makeText(this@ResponderParadaActivity, "Motivo registrado", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                        com.grupopecuario.gpscamiones.operacion.EnvioEnSegundoPlano.programar(applicationContext)
                        runCatching { com.grupopecuario.gpscamiones.GPSSyncClient(applicationContext).vaciarPendientes() }
                    }
                }
                BotonSecundario("Cerrar sin responder") { cerrarSinResponder() }
            }
        }
    }

    private fun cerrarSinResponder() {
        val p = parada.value
        if (p != null && p.estado != EstadoRespuesta.RESPONDIDA) {
            io.execute { registro.registrarCierreSinResponder(p.stopId) }
        }
        finish()
    }
}
