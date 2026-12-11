package com.grupopecuario.gpscamiones.operacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del motor de paradas con "reloj simulado": la hora de cada lectura GPS
 * es la que avanza, así se prueban 10 minutos sin esperar 10 minutos.
 */
class StopDetectionEngineTest {

    private val umbrales = UmbralesParada()
    private val baseLat = -12.046374
    private val baseLon = -77.042793
    private val t0 = 1_700_000_000_000L
    private fun norte(metros: Double) = baseLat + metros / 111_320.0

    private fun punto(seg: Long, lat: Double = baseLat, vel: Double? = 0.0, precision: Double = 5.0) =
        PuntoGps(lat, baseLon, precision, vel, t0 + seg * 1000)

    private fun motor(): StopDetectionEngine {
        var n = 0
        return StopDetectionEngine(nuevoId = { "parada-${++n}" })
    }

    /** Lecturas quieto cada 10 s desde [desde] hasta [hasta] (inclusive). */
    private fun quieto(m: StopDetectionEngine, desde: Long, hasta: Long, paso: Long = 10): List<EventoCicloParada> {
        val ev = mutableListOf<EventoCicloParada>()
        var t = desde
        while (t <= hasta) { ev += m.procesar(punto(t), emptyList(), umbrales).ciclo; t += paso }
        return ev
    }

    private fun arrancar(m: StopDetectionEngine, desde: Long): List<EventoCicloParada> {
        val ev = mutableListOf<EventoCicloParada>()
        for (i in 1..5) ev += m.procesar(punto(desde + i * 10, lat = norte(30.0 * i), vel = 8.0), emptyList(), umbrales).ciclo
        return ev
    }

    @Test
    fun alertaAlCumplirDiezMinutosDetenido() {
        val m = motor()
        val antes = quieto(m, 0, 590)
        assertTrue(antes.none { it is EventoCicloParada.AlertaCreada })
        assertEquals(1, antes.filterIsInstance<EventoCicloParada.Iniciada>().size)

        val alerta = quieto(m, 600, 600).filterIsInstance<EventoCicloParada.AlertaCreada>().single()
        assertEquals("parada-1", alerta.stopId)
        assertEquals(600, alerta.segundosDetenido)
    }

    @Test
    fun unaSolaAlertaPorParadaAunqueSigaDetenido() {
        val m = motor()
        val eventos = quieto(m, 0, 3600)
        assertEquals(1, eventos.filterIsInstance<EventoCicloParada.AlertaCreada>().size)
        assertEquals(1, eventos.filterIsInstance<EventoCicloParada.Iniciada>().size)
    }

    @Test
    fun paradaCortaNoGeneraAlerta() {
        val m = motor()
        val eventos = quieto(m, 0, 300) + arrancar(m, 300)
        assertTrue(eventos.none { it is EventoCicloParada.AlertaCreada })
        val fin = eventos.filterIsInstance<EventoCicloParada.Finalizada>().single()
        assertEquals("parada-1", fin.stopId)
    }

    @Test
    fun alReanudarSeCierraLaMismaParadaConSuDuracion() {
        val m = motor()
        val eventos = quieto(m, 0, 1080) + arrancar(m, 1080)
        val inicio = eventos.filterIsInstance<EventoCicloParada.Iniciada>().single()
        val alerta = eventos.filterIsInstance<EventoCicloParada.AlertaCreada>().single()
        val fin = eventos.filterIsInstance<EventoCicloParada.Finalizada>().single()
        assertEquals(inicio.stopId, alerta.stopId)
        assertEquals(inicio.stopId, fin.stopId)
        assertEquals(1080, fin.duracionSegundos)
        assertNull(m.paradaActual)
    }

    @Test
    fun cadaParadaTieneSuPropioIdentificador() {
        val m = motor()
        val eventos = quieto(m, 0, 700) + arrancar(m, 700) +
            run {
                // Segunda parada 150 m más al norte
                val ev = mutableListOf<EventoCicloParada>()
                var t = 800L
                while (t <= 1500) { ev += m.procesar(punto(t, lat = norte(150.0)), emptyList(), umbrales).ciclo; t += 10 }
                ev
            }
        val ids = eventos.filterIsInstance<EventoCicloParada.Iniciada>().map { it.stopId }
        assertEquals(listOf("parada-1", "parada-2"), ids)
        assertEquals(2, eventos.filterIsInstance<EventoCicloParada.AlertaCreada>().size)
    }

    @Test
    fun sinSenalGpsNoSeCuentaComoTiempoDetenido() {
        val m = motor()
        // 2 minutos quieto (parada confirmada), luego 15 minutos sin ninguna lectura
        val eventos = quieto(m, 0, 120).toMutableList()
        // Vuelve la señal en el mismo lugar: el hueco no cuenta para la alerta
        eventos += quieto(m, 1020, 1300)
        assertTrue(eventos.none { it is EventoCicloParada.AlertaCreada })
        // Recién tras 10 minutos continuos desde que volvió la señal
        val alerta = quieto(m, 1310, 1620).filterIsInstance<EventoCicloParada.AlertaCreada>().single()
        assertEquals(1620 * 1000 + t0, alerta.fechaMs)
    }

    @Test
    fun sinLecturasNoSeConfirmaNingunaParada() {
        val m = motor()
        // Una lectura quieto y la siguiente 20 minutos después, en otro lugar y en marcha
        val ev = m.procesar(punto(0), emptyList(), umbrales).ciclo +
            m.procesar(punto(1200, lat = norte(2000.0), vel = 10.0), emptyList(), umbrales).ciclo
        assertTrue(ev.isEmpty())
        assertNull(m.paradaActual)
    }

    @Test
    fun lecturasImprecisasSeIgnoran() {
        val m = motor()
        val ev = mutableListOf<EventoCicloParada>()
        var t = 0L
        while (t <= 900) { ev += m.procesar(punto(t, precision = 120.0), emptyList(), umbrales).ciclo; t += 10 }
        assertTrue(ev.isEmpty())
    }

    @Test
    fun oscilacionesMenoresDelGpsNoCreanParadasDuplicadas() {
        val m = motor()
        val ev = mutableListOf<EventoCicloParada>()
        var t = 0L
        var i = 0
        // Deriva de ±15 m alrededor del mismo punto durante 20 minutos
        while (t <= 1200) {
            val deriva = if (i++ % 2 == 0) 15.0 else -15.0
            ev += m.procesar(punto(t, lat = norte(deriva), vel = 0.3), emptyList(), umbrales).ciclo
            t += 10
        }
        assertEquals(1, ev.filterIsInstance<EventoCicloParada.Iniciada>().size)
        assertTrue(ev.none { it is EventoCicloParada.Finalizada })
        assertEquals(1, ev.filterIsInstance<EventoCicloParada.AlertaCreada>().size)
    }

    @Test
    fun recuperaElEstadoTrasReiniciarElProceso() {
        val m = motor()
        quieto(m, 0, 400)
        val guardado = m.estado
        // Android reinicia el servicio: nuevo motor con el estado guardado
        val reanudado = StopDetectionEngine(guardado, nuevoId = { "no-debe-usarse" })
        val ev = quieto(reanudado, 410, 700)
        val alerta = ev.filterIsInstance<EventoCicloParada.AlertaCreada>().single()
        assertEquals("parada-1", alerta.stopId)
        assertTrue(ev.none { it is EventoCicloParada.Iniciada })
    }
}
