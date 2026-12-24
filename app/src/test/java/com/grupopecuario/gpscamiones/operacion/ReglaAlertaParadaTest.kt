package com.grupopecuario.gpscamiones.operacion

import com.grupopecuario.gpscamiones.despacho.AvanceDestino
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.OrigenDespacho
import com.grupopecuario.gpscamiones.despacho.ResultadoEntrega
import com.grupopecuario.gpscamiones.operacion.ReglaAlertaParada.Omision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReglaAlertaParadaTest {
    private fun cerca(nombre: String, lat: Double, tipo: TipoGeocerca = TipoGeocerca.CLIENTE) =
        Geocerca("g-$nombre", nombre, tipo, Forma.Circulo(lat, -77.0, 80.0))
    private fun destino(id: String, nombre: String, lat: Double?) =
        Destino(id, 1, id, nombre, null, lat, lat?.let { -77.0 }, emptyList(), emptyList())
    private fun despacho(vararg d: Destino) = Despacho("d", "2026-12-23", "PRU-001", d.toList(), OrigenDespacho.WEB, ordenLibre = true)

    private val propio = destino("a", "Cliente Propio", -12.0)
    private fun decidir(dentro: List<Geocerca>, d: Despacho? = despacho(propio), avance: Map<String, AvanceDestino> = emptyMap()) =
        ReglaAlertaParada.decidir(dentro, d, avance)

    @Test fun enLaCalleAvisaSinNombrarCliente() = assertEquals(ReglaAlertaParada.Decision(), decidir(emptyList()))

    @Test fun enClienteAjenoAvisaYDiceCual() {
        val r = decidir(listOf(cerca("Otro cliente", -12.1)))
        assertNull(r.omitir)
        assertEquals("Otro cliente", r.clienteAjeno)
    }

    @Test fun enClientePropioNoAvisaAunqueLaGeocercaTengaOtroNombre() =
        assertEquals(Omision.CLIENTE_DEL_DESPACHO, decidir(listOf(cerca("Mercado Central", -12.0))).omitir)

    @Test fun siSeCruzanLaPropiaYLaAjenaNoAvisa() =
        assertEquals(Omision.CLIENTE_DEL_DESPACHO, decidir(listOf(cerca("Otro cliente", -12.0009), cerca("Mercado Central", -12.0))).omitir)

    @Test fun clientePropioYaEntregadoNoCuentaComoAjeno() {
        val d = despacho(propio, destino("b", "Falta", -12.5))
        assertEquals(Omision.CLIENTE_DEL_DESPACHO, decidir(listOf(cerca("X", -12.0)), d, mapOf("a" to AvanceDestino(1L, ResultadoEntrega.COMPLETA))).omitir)
    }

    @Test fun enLaBaseNoAvisa() = assertEquals(Omision.BASE, decidir(listOf(cerca("Sede", -12.3, TipoGeocerca.BASE))).omitir)

    @Test fun sinUbicacionComparaPorNombreOLlegada() {
        val d = despacho(destino("a", "Avícola  Peña S.A.C.", null))
        assertEquals(Omision.CLIENTE_DEL_DESPACHO, decidir(listOf(cerca("AVICOLA PENA SAC".replace("SAC", "S A C"), -12.1)), d).omitir)
        assertNull(decidir(listOf(cerca("Otro", -12.1)), d).omitir)
        assertEquals(Omision.CLIENTE_DEL_DESPACHO, decidir(listOf(cerca("Otro", -12.1)), d, mapOf("a" to AvanceDestino(1L, null))).omitir)
    }

    @Test fun sinPedidosPendientesNoAvisa() {
        assertEquals(Omision.SIN_DESPACHO, decidir(listOf(cerca("Otro", -12.1)), null).omitir)
        assertEquals(Omision.TODO_ENTREGADO, decidir(listOf(cerca("Otro", -12.1)), avance = mapOf("a" to AvanceDestino(1L, ResultadoEntrega.COMPLETA))).omitir)
    }
}
