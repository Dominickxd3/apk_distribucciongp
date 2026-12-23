package com.grupopecuario.gpscamiones

import com.grupopecuario.gpscamiones.ui.gp.InfoDispositivo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DiagnosticoEquipoTest {
    private val ahora = 1_800_000_000_000L

    private fun info(bateria: Int? = 78, conexion: String = "Datos móviles", ubicacionMs: Long? = ahora - 60_000) =
        InfoDispositivo(
            nombre = null, fabricante = "Samsung", modelo = "SM-A235M", android = "14", parcheSeguridad = null,
            bateriaPct = bateria, cargando = false, temperaturaC = null, ahorroEnergia = false,
            sinRestriccionBateria = true, almacenamientoTotal = null, almacenamientoLibre = 41_000_000_000,
            operador = null, estadoSim = "Activa", redMovil = null, nivelSenal = null, dbm = null,
            conexionActiva = conexion, ipLocal = null, servicioGps = true, ubicacionHabilitada = true,
            ubicacionPrecisa = true, ubicacionSegundoPlano = true, ultimaPrecisionM = 4.6,
            ultimaUbicacionMs = ubicacionMs, ubicacionSimulada = false
        )

    @Test
    fun enviaLoQueSePudoLeer() {
        val datos = DiagnosticoEquipo.campos(info(), 12, ahora)
        assertEquals(78, datos["batteryPercent"])
        assertEquals(4.6, datos["accuracyMeters"])
        assertEquals("DATOS_MOVILES", datos["connection"])
        assertEquals(12, datos["pendingPositions"])
        assertEquals(41_000_000_000L, datos["storageFreeBytes"])
        assertFalse(datos.containsKey("storageTotalBytes"))
    }

    @Test
    fun noInventaLoQueFalta() {
        val datos = DiagnosticoEquipo.campos(info(bateria = null, conexion = "Sin conexión", ubicacionMs = null), 0, ahora)
        assertFalse(datos.containsKey("batteryPercent"))
        assertFalse(datos.containsKey("charging"))
        assertFalse(datos.containsKey("connection"))
        assertFalse(datos.containsKey("accuracyMeters"))
        assertEquals(0, datos["pendingPositions"])
    }

    @Test
    fun laPrecisionDeUnaPosicionAntiguaNoSeEnvia() {
        assertFalse(DiagnosticoEquipo.campos(info(ubicacionMs = ahora - 3_600_000), 0, ahora).containsKey("accuracyMeters"))
    }
}
