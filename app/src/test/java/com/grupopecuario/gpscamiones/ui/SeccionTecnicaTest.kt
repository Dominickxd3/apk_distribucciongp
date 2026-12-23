package com.grupopecuario.gpscamiones.ui

import com.grupopecuario.gpscamiones.GPSLocationService
import com.grupopecuario.gpscamiones.RegistroUbicacion
import com.grupopecuario.gpscamiones.ui.ds.GpTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeccionTecnicaTest {
    private fun estado(
        permiso: Boolean = true, ubicacion: Boolean = true, habilitado: Boolean = true, enMemoria: Boolean = true,
        servicio: String = GPSLocationService.ESTADO_UBICACION_RECIENTE, segundos: Long = 5
    ) = EstadoGps.de(permiso, ubicacion, habilitado, enMemoria, servicio, segundos)

    @Test fun estadoDelGps() {
        assertEquals("GPS activo", estado().titulo)
        assertEquals("GPS activo", estado(segundos = 25).titulo)
        assertEquals("Esperando señal GPS", estado(segundos = 26).titulo)
        assertEquals("Esperando señal GPS", estado(segundos = -1).titulo)
        assertEquals("Falta el permiso de ubicación", estado(permiso = false, ubicacion = false).titulo)
        assertEquals("Ubicación desactivada", estado(ubicacion = false).titulo)
        assertEquals("Error de ubicación", estado(servicio = GPSLocationService.ESTADO_ERROR_PROVEEDOR).titulo)
        assertEquals("Android pausó el seguimiento", estado(enMemoria = false).titulo)
        assertEquals(GpTone.Neutral, estado(enMemoria = false, habilitado = false).tono)
    }

    private fun punto(id: String, minuto: Long) =
        RegistroUbicacion(id, -11.9, -77.0, 5f, minuto * 60_000, minuto * 60_000, 0f, false, true)

    @Test fun historialMarcaSoloSaltosMayoresACincoMinutos() {
        val items = ItemHistorial.conSaltos(listOf(punto("c", 20), punto("b", 9), punto("a", 4)))
        assertEquals(4, items.size)
        assertEquals(11L, (items[1] as ItemHistorial.Salto).minutos)
        assertEquals(items.size, items.map { it.clave }.toSet().size)
        assertTrue(ItemHistorial.conSaltos(emptyList()).isEmpty())
    }
}
