package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.notificaciones.Notificacion
import com.grupopecuario.gpscamiones.notificaciones.Notificaciones
import java.util.concurrent.Executors

/**
 * Bandeja de la campana de Inicio: avisos generales de Distribución (camión
 * asignado, ruta nueva, etc.). Distinto de Alertas, que son las paradas por responder.
 */
class NotificacionesActivity : AppCompatActivity() {

    companion object {
        fun abrir(context: Context) {
            context.startActivity(Intent(context, NotificacionesActivity::class.java))
        }
    }

    private val io = Executors.newSingleThreadExecutor()
    private val items = mutableStateOf<List<Notificacion>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ComposeView(this).apply { setContent { GpTema { Pantalla() } } })
        io.execute {
            val lista = Notificaciones.lista(this)
            // Se muestran con su marca de "nueva" y luego quedan como leídas
            Notificaciones.marcarLeidas(this)
            runOnUiThread { items.value = lista }
        }
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    @Composable
    private fun Pantalla() {
        Column(Modifier.fillMaxSize().background(GpColores.Fondo).statusBarsPadding().navigationBarsPadding()) {
            Encabezado(titulo = "Notificaciones", alVolver = { finish() })
            val lista = items.value ?: return@Column
            if (lista.isEmpty()) {
                MensajeEstado(
                    "Sin notificaciones",
                    "Aquí verás los avisos de Distribución: camión asignado, ruta nueva y otros cambios.",
                    R.drawable.lucide_inbox
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().navigationBarsPadding(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(lista, key = { it.id }) { Fila(it) }
                }
            }
        }
    }

    @Composable
    private fun Fila(n: Notificacion) {
        com.grupopecuario.gpscamiones.ui.ds.GpCard(
            background = if (n.leida) com.grupopecuario.gpscamiones.ui.ds.GpColor.Surface else com.grupopecuario.gpscamiones.ui.ds.GpColor.Muted,
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 7.dp).size(7.dp).background(
                    if (n.leida) com.grupopecuario.gpscamiones.ui.ds.GpColor.Border else com.grupopecuario.gpscamiones.ui.ds.GpColor.Info, CircleShape))
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.titulo, style = com.grupopecuario.gpscamiones.ui.ds.GpType.subheading,
                            color = com.grupopecuario.gpscamiones.ui.ds.GpColor.Foreground, modifier = Modifier.weight(1f))
                        Text(Formato.fechaHora(n.fechaMs), style = com.grupopecuario.gpscamiones.ui.ds.GpType.caption,
                            color = com.grupopecuario.gpscamiones.ui.ds.GpColor.MutedForeground, modifier = Modifier.padding(start = 8.dp))
                    }
                    if (n.detalle.isNotBlank()) {
                        Text(n.detalle, style = com.grupopecuario.gpscamiones.ui.ds.GpType.bodySm,
                            color = com.grupopecuario.gpscamiones.ui.ds.GpColor.MutedForeground, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}
