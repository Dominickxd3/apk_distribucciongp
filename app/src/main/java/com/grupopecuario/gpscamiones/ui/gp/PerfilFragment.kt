package com.grupopecuario.gpscamiones.ui.gp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.despacho.DespachoRepository

/** Perfil: cuenta, vehículo asignado, conexión y aviso de seguimiento. */
class PerfilFragment : PantallaGp<PerfilFragment.Datos>() {

    data class Datos(
        val operativo: EstadoOperativo,
        val dispositivo: String,
        val modelo: String,
        val demoDisponible: Boolean,
        val demoActiva: Boolean,
        val puedeSistemas: Boolean
    )

    override fun cargar(context: Context): Datos {
        val config = ConfigManager.getInstance(context)
        val despachos = DespachoRepository.getInstance(context)
        val autorizado = com.grupopecuario.gpscamiones.auth.PermisosSistemas.puedeAdministrar(
            AuthManager.getInstance(context).getCurrentSession()
        )
        return Datos(
            operativo = EstadoOperativo.cargar(context),
            dispositivo = config.androidId,
            modelo = config.modeloHardware,
            demoDisponible = despachos.demostracionDisponible && autorizado,
            demoActiva = despachos.usarDemostracion,
            puedeSistemas = autorizado
        )
    }

    @Composable
    override fun Contenido(datos: Datos) {
        val o = datos.operativo
        Column(Modifier.fillMaxSize().background(GpColores.Fondo).verticalScroll(rememberScrollState())) {
            Encabezado(titulo = "Perfil", subtitulo = o.usuario.ifBlank { null })
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Tarjeta {
                    Titulo("Cuenta")
                    Fila("Usuario", o.usuario.ifBlank { "—" })
                    if (o.correo.isNotBlank()) Fila("Correo", o.correo)
                    Fila("Rol", o.rol)
                    Text("El acceso con cuenta Google se habilitará cuando la web lo publique.",
                        fontSize = 13.sp, color = GpColores.TextoSecundario)
                }
                Tarjeta {
                    Titulo("Vehículo asignado")
                    Fila("Placa", o.placa.ifBlank { "Sin asignar" })
                    Fila("Asignación", if (o.asignadoDesdeWeb) "Desde la web" else "Pendiente en la web")
                }
                Tarjeta {
                    Titulo("Estado de conexión")
                    Fila("Internet", o.conexion.texto)
                    Fila("Seguimiento GPS", if (o.seguimientoActivo) "Activo" else "Inactivo")
                    Fila("Pendientes de envío", o.pendientesEnvio.toString())
                    Fila("Dispositivo", "${datos.modelo} · ${datos.dispositivo}")
                    if (!o.seguimientoActivo) {
                        BotonPrincipal("Activar seguimiento") { (activity as? MainActivity)?.solicitarInicioSeguimiento() }
                    }
                }
                Tarjeta {
                    Titulo("Seguimiento GPS corporativo")
                    Text(
                        "Este celular corporativo registra la ubicación del vehículo durante la operación de " +
                            "distribución, con autorización de Grupo Pecuario, para el control del despacho y la " +
                            "seguridad del personal. La información se usa solo con esa finalidad operativa.",
                        fontSize = 14.sp, color = GpColores.TextoSecundario
                    )
                }
                if (datos.demoDisponible) {
                    Tarjeta {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Titulo("Datos de demostración")
                                Text("Solo versión de desarrollo. Muestra clientes ficticios para capacitación.",
                                    fontSize = 13.sp, color = GpColores.TextoSecundario)
                            }
                            Switch(checked = datos.demoActiva, onCheckedChange = { activo ->
                                DespachoRepository.getInstance(requireContext()).usarDemostracion = activo
                                refrescar()
                            })
                        }
                    }
                }
                BotonSecundario("Sección técnica (Sistemas)") { (activity as? MainActivity)?.entrarASistemas() }
                if (datos.puedeSistemas) {
                    // Solo dortiz o un administrador: el personal de distribución no ve este botón
                    androidx.compose.material3.OutlinedButton(
                        onClick = { (activity as? MainActivity)?.cerrarSesion() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, GpColores.Rojo)
                    ) { Text("Cerrar sesión", color = GpColores.Rojo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }

    @Composable
    private fun Titulo(texto: String) = Text(texto, fontSize = 16.sp, fontWeight = FontWeight.Bold)

    @Composable
    private fun Fila(etiqueta: String, valor: String) {
        Row {
            Text(etiqueta, fontSize = 14.sp, color = GpColores.TextoSecundario, modifier = Modifier.weight(0.42f))
            Text(valor, fontSize = 14.sp, modifier = Modifier.weight(0.58f))
        }
    }
}
