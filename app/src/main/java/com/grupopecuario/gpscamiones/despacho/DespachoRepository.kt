package com.grupopecuario.gpscamiones.despacho

import android.content.Context
import com.grupopecuario.gpscamiones.BuildConfig
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.ConfiguracionOperativa
import com.grupopecuario.gpscamiones.operacion.OperacionRepository

/** Estados que muestran las pantallas Inicio y Mi ruta. */
sealed class EstadoDespacho {
    object SinVehiculo : EstadoDespacho()
    object SinDespacho : EstadoDespacho()
    data class Error(val mensaje: String) : EstadoDespacho()
    data class Disponible(val despacho: Despacho) : EstadoDespacho()
}

/**
 * Fuente del despacho del día.
 *
 *  - Hoy la web solo envía la ruta asignada al celular (clientes en orden y sus
 *    coordenadas) dentro de /api/mobile/device/config. Se usa tal cual: sin pedidos
 *    ni guías hasta que exista el endpoint del despacho (ver docs/API_GP_RUTAS.md).
 *  - Los datos de demostración solo existen en la compilación debug y solo se usan
 *    si Sistemas los activa explícitamente. La compilación release no los contiene.
 */
class DespachoRepository private constructor(context: Context) {

    companion object {
        private const val PREFS = "gp_rutas"
        private const val KEY_DEMO = "usar_demostracion"

        @Volatile
        private var instance: DespachoRepository? = null

        fun getInstance(context: Context): DespachoRepository =
            instance ?: synchronized(this) {
                instance ?: DespachoRepository(context.applicationContext).also { instance = it }
            }

        /** Convierte la ruta que envía la web en el despacho del día. */
        fun desdeConfiguracion(cfg: ConfiguracionOperativa, placaLocal: String): EstadoDespacho {
            val vehiculo = cfg.vehiculo
            if (!cfg.asignado || vehiculo == null) return EstadoDespacho.SinVehiculo
            val ruta = cfg.ruta ?: return EstadoDespacho.SinDespacho
            if (ruta.paradas.isEmpty()) return EstadoDespacho.SinDespacho
            return EstadoDespacho.Disponible(
                Despacho(
                    id = "RUTA-${ruta.id}",
                    fecha = ruta.fecha,
                    placa = vehiculo.placa.ifBlank { placaLocal },
                    destinos = ruta.paradas.sortedBy { it.orden }.map { p ->
                        Destino(
                            id = "parada-${p.id}",
                            orden = p.orden,
                            clienteId = "parada-${p.id}",
                            clienteNombre = p.nombre.ifBlank { "Destino ${p.orden}" },
                            direccion = null,
                            latitud = p.latitud,
                            longitud = p.longitud,
                            pedidos = emptyList(),
                            guias = emptyList()
                        )
                    },
                    origen = OrigenDespacho.WEB
                )
            )
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Solo la compilación debug permite activar los datos ilustrativos. */
    val demostracionDisponible: Boolean get() = BuildConfig.DEBUG && DatosDemostracion.disponible

    var usarDemostracion: Boolean
        get() = demostracionDisponible && prefs.getBoolean(KEY_DEMO, false)
        set(valor) { prefs.edit().putBoolean(KEY_DEMO, valor && demostracionDisponible).apply() }

    fun actual(): EstadoDespacho {
        val config = ConfigManager.getInstance(appContext)
        if (usarDemostracion) {
            DatosDemostracion.despacho(config.nombreDispositivo.trim().uppercase())?.let {
                return EstadoDespacho.Disponible(it)
            }
        }
        val operacion = OperacionRepository.getInstance(appContext)
        val cfg = operacion.actual()
        val estado = desdeConfiguracion(cfg, config.nombreDispositivo.trim().uppercase())
        // Nunca se descargó la configuración y la web respondió con error
        if (cfg.descargadaMs == 0L && operacion.ultimoError.isNotBlank() && estado !is EstadoDespacho.Disponible) {
            return EstadoDespacho.Error(operacion.ultimoError)
        }
        return estado
    }

    fun despachoActualId(): String? = (actual() as? EstadoDespacho.Disponible)?.despacho?.id
}
