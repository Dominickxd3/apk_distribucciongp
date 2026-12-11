package com.grupopecuario.gpscamiones.operacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FiltroRecorridoTest {

    private val base = -12.002811 to -76.996243
    private val gradoLat = 111_320.0

    /** Punto desplazado [norte] y [este] metros desde la base. */
    private fun p(norte: Double, este: Double, segundo: Int, precision: Float = 15f, vel: Float? = null) =
        FiltroRecorrido.Punto(
            base.first + norte / gradoLat,
            base.second + este / (gradoLat * Math.cos(Math.toRadians(base.first))),
            precision, segundo * 10_000L, vel
        )

    @Test
    fun vehiculoQuietoConRuidoNoDibujaEstrella() {
        val r = Random(7)
        val ruido = (0 until 150).map { i ->
            p(r.nextDouble(-45.0, 45.0), r.nextDouble(-45.0, 45.0), i, precision = 15f, vel = r.nextFloat() * 0.8f)
        }
        val limpio = FiltroRecorrido.limpiar(ruido)
        assertTrue("quedaron ${limpio.size} puntos", limpio.size <= 3)
    }

    @Test
    fun ruidoSinVelocidadInformadaQuedaCasiEnteroEliminado() {
        val r = Random(11)
        val ruido = (0 until 150).map { i -> p(r.nextDouble(-20.0, 20.0), r.nextDouble(-20.0, 20.0), i, precision = 15f) }
        assertTrue(FiltroRecorrido.limpiar(ruido).size <= 3)
    }

    @Test
    fun recorridoRealSeConserva() {
        // 30 lecturas avanzando 100 m cada 10 s (36 km/h) hacia el norte
        val ruta = (0 until 30).map { i -> p(i * 100.0, 0.0, i, vel = 10f) }
        val limpio = FiltroRecorrido.limpiar(ruta)
        assertEquals(30, limpio.size)
    }

    @Test
    fun descartaLecturasImprecisasYSaltosImposibles() {
        val puntos = listOf(
            p(0.0, 0.0, 0, vel = 10f),
            p(100.0, 0.0, 1, vel = 10f),
            p(5000.0, 0.0, 2, vel = 10f),          // 4.9 km en 10 s: imposible
            p(200.0, 0.0, 3, precision = 120f),   // muy imprecisa
            p(300.0, 0.0, 4, vel = 10f)
        )
        val limpio = FiltroRecorrido.limpiar(puntos)
        assertEquals(listOf(0.0, 100.0, 300.0), limpio.map { Math.round((it.latitud - base.first) * gradoLat).toDouble() })
    }

    @Test
    fun quitaPicoDeIdaYVuelta() {
        val puntos = listOf(
            p(0.0, 0.0, 0, vel = 5f),
            p(0.0, 80.0, 1, vel = 5f),   // salto lateral
            p(5.0, 0.0, 2, vel = 5f),    // vuelve junto al primero
            p(200.0, 0.0, 3, vel = 5f)
        )
        val limpio = FiltroRecorrido.limpiar(puntos)
        assertTrue(limpio.none { Math.abs((it.longitud - base.second)) > 50 / 111_320.0 })
    }
}
