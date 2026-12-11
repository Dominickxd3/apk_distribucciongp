package com.grupopecuario.gpscamiones.despacho

import com.grupopecuario.gpscamiones.operacion.ConfiguracionOperativa
import com.grupopecuario.gpscamiones.operacion.ParadaRuta
import com.grupopecuario.gpscamiones.operacion.RutaAsignada
import com.grupopecuario.gpscamiones.operacion.VehiculoAsignado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculoDespachoTest {

    private fun destino(n: Int, kg: Double) = Destino(
        id = "D$n", orden = n, clienteId = "C$n", clienteNombre = "Cliente $n", direccion = "Av. $n",
        latitud = -12.0, longitud = -77.0,
        pedidos = listOf(Pedido("P$n", "0000$n", kg, emptyList())),
        guias = listOf(GuiaRemision("T001-00000$n", kg, "P$n"))
    )

    private val despacho = Despacho("DES-1", "2026-12-11", "BLH-779",
        listOf(destino(1, 100.0), destino(2, 200.0), destino(3, 300.0), destino(4, 400.0)), OrigenDespacho.WEB)

    @Test
    fun sinAvanceElPrimeroEsElSiguienteDestino() {
        val r = CalculoDespacho.resumen(despacho, emptyMap())
        assertEquals(4, r.clientes)
        assertEquals(0, r.atendidos)
        assertEquals(1000.0, r.cargaInicialKg, 0.01)
        assertEquals(1000.0, r.cargaPendienteKg, 0.01)
        assertEquals("D1", r.proximo?.id)
        assertEquals(EstadoDestino.SIGUIENTE, CalculoDespacho.estados(despacho, emptyMap())["D1"])
    }

    @Test
    fun entregasYLlegadaActualizanElAvance() {
        val avance = mapOf(
            "D1" to AvanceDestino(1L, ResultadoEntrega.COMPLETA),
            "D2" to AvanceDestino(2L, ResultadoEntrega.RECHAZADA),
            "D3" to AvanceDestino(3L, null)
        )
        val r = CalculoDespacho.resumen(despacho, avance)
        assertEquals(2, r.atendidos)
        assertEquals(50, r.porcentajeAvance)
        // Lo rechazado sigue a bordo
        assertEquals(900.0, r.cargaPendienteKg, 0.01)
        // Con una llegada registrada, ese cliente es el próximo (no el siguiente pendiente)
        assertEquals("D3", r.proximo?.id)
        assertEquals(EstadoDestino.PENDIENTE, CalculoDespacho.estados(despacho, avance)["D4"])
    }

    @Test
    fun rutaCompletaNoTieneProximo() {
        val avance = despacho.destinos.associate { it.id to AvanceDestino(1L, ResultadoEntrega.COMPLETA) }
        val r = CalculoDespacho.resumen(despacho, avance)
        assertEquals(100, r.porcentajeAvance)
        assertNull(r.proximo)
        assertEquals(0.0, r.cargaPendienteKg, 0.01)
    }

    @Test
    fun rutaDeLaWebSeConvierteEnDespachoSinGeocercas() {
        val cfg = ConfiguracionOperativa.VACIA.copy(
            asignado = true,
            vehiculo = VehiculoAsignado(1084, "CJS-722", "CJS-722"),
            ruta = RutaAsignada(9, "Ruta norte", "2026-12-11", listOf(
                ParadaRuta(2, 2, "Bodega B", -12.1, -77.1, 80.0),
                ParadaRuta(1, 1, "Bodega A", -12.0, -77.0, 80.0)
            ))
        )
        val estado = DespachoRepository.desdeConfiguracion(cfg, "")
        assertTrue(estado is EstadoDespacho.Disponible)
        val d = (estado as EstadoDespacho.Disponible).despacho
        assertEquals("CJS-722", d.placa)
        assertEquals(listOf("Bodega A", "Bodega B"), d.destinos.map { it.clienteNombre })
        assertTrue(d.destinos.all { it.pedidos.isEmpty() })
    }

    @Test
    fun sinVehiculoOSinRutaSeInformaElEstado() {
        assertTrue(DespachoRepository.desdeConfiguracion(ConfiguracionOperativa.VACIA, "") is EstadoDespacho.SinVehiculo)
        val sinRuta = ConfiguracionOperativa.VACIA.copy(asignado = true, vehiculo = VehiculoAsignado(1, "ABC-123", "ABC-123"))
        assertTrue(DespachoRepository.desdeConfiguracion(sinRuta, "") is EstadoDespacho.SinDespacho)
    }

    @Test
    fun soloCompletaYParcialExigenConformidad() {
        assertTrue(ResultadoEntrega.COMPLETA.requiereConformidad)
        assertTrue(ResultadoEntrega.PARCIAL.requiereConformidad)
        assertTrue(!ResultadoEntrega.RECHAZADA.requiereConformidad)
        assertTrue(ResultadoEntrega.NO_REALIZADA.requiereObservacion)
    }
}
