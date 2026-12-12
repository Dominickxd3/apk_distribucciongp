package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.grupopecuario.gpscamiones.BuildConfig
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpIconBox
import com.grupopecuario.gpscamiones.ui.ds.GpKeyValue
import com.grupopecuario.gpscamiones.ui.ds.GpOverline
import com.grupopecuario.gpscamiones.ui.ds.GpSeparator
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTheme
import com.grupopecuario.gpscamiones.ui.ds.GpTopBar
import com.grupopecuario.gpscamiones.ui.ds.GpType
import java.util.concurrent.Executors

/**
 * Pantalla secundaria del Perfil: información de cuenta, del vehículo, del dispositivo
 * o el aviso de privacidad del seguimiento GPS autorizado. Solo lectura.
 */
class PerfilDetalleActivity : AppCompatActivity() {

    private data class Datos(val operativo: EstadoOperativo, val dispositivo: String, val info: InfoDispositivo?)

    private val datos = mutableStateOf<Datos?>(null)
    private val ultimaVersion = mutableStateOf<String?>(null)
    private val io = Executors.newSingleThreadExecutor()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var seccion = CUENTA

    /** En "Información del dispositivo" los datos (batería, señal, GPS) se refrescan cada 5 s. */
    private val refresco = object : Runnable {
        override fun run() {
            cargar()
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        @Suppress("DEPRECATION")
        window.statusBarColor = ContextCompat.getColor(this, R.color.ds_surface)
        seccion = intent.getStringExtra(EXTRA_SECCION) ?: CUENTA
        setContentView(ComposeView(this).apply { setContent { GpTheme { Pantalla(seccion) } } })
        cargar()
        if (seccion == DISPOSITIVO) {
            val ctx = applicationContext
            io.execute {
                val base = com.grupopecuario.gpscamiones.operacion.OperacionRepository.urlBase(ConfigManager.getInstance(ctx))
                val version = try {
                    com.grupopecuario.gpscamiones.ActualizacionApp.publicada(base)?.nombre
                } catch (_: Exception) { null }
                runOnUiThread { ultimaVersion.value = version ?: "No disponible" }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (seccion == DISPOSITIVO) handler.postDelayed(refresco, 5_000)
    }

    override fun onStop() {
        handler.removeCallbacks(refresco)
        super.onStop()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun cargar() {
        val ctx = applicationContext
        if (io.isShutdown) return
        io.execute {
            val config = ConfigManager.getInstance(ctx)
            val info = if (seccion == DISPOSITIVO) InfoDispositivo.leer(ctx) else null
            val cargados = Datos(EstadoOperativo.cargar(ctx), config.androidId, info)
            runOnUiThread { datos.value = cargados }
        }
    }

    @Composable
    private fun Pantalla(seccion: String) {
        val titulo = when (seccion) {
            VEHICULO -> "Vehículo asignado"
            DISPOSITIVO -> "Información del dispositivo"
            PRIVACIDAD -> "Privacidad y seguimiento"
            else -> "Información de cuenta"
        }
        Column(Modifier.fillMaxSize().background(GpColor.Background).statusBarsPadding()) {
            GpTopBar(titulo, onBack = { finish() })
            val d = datos.value ?: return@Column
            val o = d.operativo
            Column(
                Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(horizontal = GpSpace.gutter, vertical = GpSpace.md),
                verticalArrangement = Arrangement.spacedBy(GpSpace.xs)
            ) {
                when (seccion) {
                    VEHICULO -> Grupo("Vehículo") {
                        GpKeyValue("Placa", o.placa.ifBlank { "Sin asignar" })
                        GpKeyValue("Asignación", if (o.asignadoDesdeWeb) "Desde la web" else "Manual en el celular")
                        GpKeyValue("Seguimiento GPS", if (o.seguimientoActivo) "Activo" else "Inactivo")
                    }
                    DISPOSITIVO -> d.info?.let { SeccionDispositivo(o, it, d.dispositivo, ultimaVersion.value) }
                    PRIVACIDAD -> {
                        GpCard {
                            GpIconBox(R.drawable.lucide_shield_check, size = 36.dp)
                            Text("Seguimiento GPS corporativo", style = GpType.subheading, color = GpColor.Foreground,
                                modifier = Modifier.padding(top = GpSpace.md))
                            Text(
                                "Este celular corporativo registra la ubicación del vehículo durante la operación de " +
                                    "distribución, con autorización de Grupo Pecuario, para el control del despacho y la " +
                                    "seguridad del personal. La información se usa solo con esa finalidad operativa.",
                                style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.xs)
                            )
                        }
                        Grupo("Qué se registra") {
                            GpKeyValue("Ubicación del vehículo", "Durante la jornada")
                            GpKeyValue("Paradas prolongadas", "Con motivo")
                            GpKeyValue("Entregas", "Por cliente")
                        }
                        Text(
                            "Si el celular se queda sin internet, los datos se guardan en el dispositivo y se envían al recuperar la conexión.",
                            style = GpType.caption, color = GpColor.MutedForeground,
                            modifier = Modifier.padding(horizontal = GpSpace.xs, vertical = GpSpace.md)
                        )
                    }
                    else -> Grupo("Cuenta") {
                        GpKeyValue("Nombre", o.usuario.ifBlank { "—" })
                        if (o.correo.isNotBlank()) GpKeyValue("Usuario", o.correo)
                        GpKeyValue("Rol", o.rol.ifBlank { "—" })
                        GpKeyValue("Tipo", o.tipoCuenta)
                    }
                }
            }
        }
    }

    @Composable
    private fun Grupo(titulo: String, contenido: @Composable () -> Unit) {
        GpOverline(titulo)
        GpCard(contentPadding = PaddingValues(horizontal = GpSpace.lg, vertical = GpSpace.md)) {
            Column(verticalArrangement = Arrangement.spacedBy(GpSpace.md)) { contenido() }
        }
    }


    companion object {
        private const val EXTRA_SECCION = "seccion"
        const val CUENTA = "cuenta"
        const val VEHICULO = "vehiculo"
        const val DISPOSITIVO = "dispositivo"
        const val PRIVACIDAD = "privacidad"

        fun abrir(context: Context, seccion: String) {
            context.startActivity(Intent(context, PerfilDetalleActivity::class.java).putExtra(EXTRA_SECCION, seccion))
        }
    }
}
