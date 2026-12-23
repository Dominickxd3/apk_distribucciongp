package com.grupopecuario.gpscamiones.ui

import com.grupopecuario.gpscamiones.GPSLocationService
import com.grupopecuario.gpscamiones.ui.ds.GpTone

/** Estado del GPS que se muestra en Diagnóstico. */
data class EstadoGps(val titulo: String, val detalle: String, val tono: GpTone) {
    companion object {
        /** Una lectura más antigua que esto ya no cuenta como señal activa. */
        private const val SEGUNDOS_LECTURA_RECIENTE = 25L

        /** Función pura para pruebas. [segundosDesdeUltima] es -1 si nunca hubo lectura. */
        fun de(
            permisoPreciso: Boolean,
            ubicacionActivada: Boolean,
            habilitado: Boolean,
            enMemoria: Boolean,
            estadoServicio: String,
            segundosDesdeUltima: Long
        ): EstadoGps = when {
            !permisoPreciso -> EstadoGps("Falta el permiso de ubicación",
                "Concede la ubicación precisa para registrar el recorrido.", GpTone.Danger)
            !ubicacionActivada -> EstadoGps("Ubicación desactivada",
                GPSLocationService.MENSAJE_UBICACION_DESACTIVADA, GpTone.Warning)
            habilitado && estadoServicio == GPSLocationService.ESTADO_ERROR_PROVEEDOR -> EstadoGps("Error de ubicación",
                "El servicio de ubicación del celular reportó un error.", GpTone.Danger)
            enMemoria && estadoServicio == GPSLocationService.ESTADO_UBICACION_RECIENTE &&
                segundosDesdeUltima in 0..SEGUNDOS_LECTURA_RECIENTE -> EstadoGps("GPS activo",
                "Registrando el recorrido y guardándolo en el celular.", GpTone.Success)
            enMemoria -> EstadoGps("Esperando señal GPS",
                "El seguimiento está encendido y busca una nueva posición.", GpTone.Warning)
            habilitado -> EstadoGps("Android pausó el seguimiento",
                "Pulsa \"Activar seguimiento\" para reanudarlo.", GpTone.Danger)
            else -> EstadoGps("Seguimiento detenido",
                "No se está registrando el recorrido.", GpTone.Neutral)
        }
    }
}
