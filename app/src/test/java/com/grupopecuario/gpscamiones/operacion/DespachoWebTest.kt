package com.grupopecuario.gpscamiones.operacion

import com.grupopecuario.gpscamiones.despacho.DespachoRepository
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Necesita el JSON real; con el de android.jar se omite. */
class DespachoWebTest {
    private val web = """{"assigned":true,"vehicle":{"providerUnitId":5,"plate":"ABC-123","name":"ABC-123"},"route":null,"geofences":[],
      "dispatch":{"id":"2026-12-23-V5","number":"OD-2026-0012","date":"2026-12-23","departure":"05:00","returnTime":null,"driver":"Chofer de Prueba","assistant":null,
      "stops":[{"id":"ped-1","clientId":7,"name":"Cliente","address":"Av. Uno","latitude":null,"longitude":null,
      "orders":[{"id":1,"number":"00001","weightKg":30.5,"products":[{"name":"Pollo","units":10,"weightKg":20},{"name":"Pavo","units":0,"weightKg":10.5}]}]}]}}"""

    private fun hayJson() = assumeTrue(runCatching { JSONObject("{\"a\":1}").getInt("a") == 1 }.getOrDefault(false))

    @Test fun leeElDespachoAunqueElClienteNoTengaUbicacion() {
        hayJson()
        val estado = DespachoRepository.desdeConfiguracion(OperacionRepository.parsear(JSONObject(web), 1L), "") as EstadoDespacho.Disponible
        val d = estado.despacho
        assertEquals("ABC-123", d.placa); assertEquals("Chofer de Prueba", d.programacion?.chofer)
        assertNull(d.programacion?.retorno); assertNull(d.programacion?.auxiliar); assertTrue(d.ordenLibre)
        val c = d.destinos.single()
        assertFalse(c.tieneCoordenadas); assertEquals("7", c.clienteId); assertEquals(30.5, c.pesoKg, 0.001)
        assertEquals(listOf("und.", "kg"), c.pedidos.single().productos.map { it.unidad })
    }

    @Test fun sinOrdenConfirmadaLosPedidosLleganIgual() {
        hayJson()
        val json = JSONObject(web).apply { getJSONObject("dispatch").put("number", JSONObject.NULL).put("driver", JSONObject.NULL).put("departure", JSONObject.NULL) }
        val d = OperacionRepository.parsear(json, 1L).despacho!!
        assertNull(d.programacion); assertEquals("Salida por confirmar", d.etiqueta); assertEquals(1, d.destinos.size)
    }

    @Test fun conservaElDespachoSoloSiLaWebNoPudoConsultarlo() {
        hayJson()
        fun tras(cambio: JSONObject.() -> Unit) = JSONObject(web).apply(cambio)
            .also { OperacionRepository.conservarDespacho(it, JSONObject(web)) }.let { OperacionRepository.parsear(it, 1L).despacho }
        assertEquals("OD-2026-0012", tras { remove("dispatch") }?.numero)
        assertNull(tras { put("dispatch", JSONObject.NULL) })
        assertNull("otro camión", tras { remove("dispatch"); getJSONObject("vehicle").put("plate", "XYZ-999") })
        assertEquals("un despacho dañado no quita el camión", "ABC-123",
            OperacionRepository.parsear(JSONObject(web).put("dispatch", JSONObject("{}")), 1L).vehiculo?.placa)
    }

    @Test fun laUbicacionDeLaEntregaSoloEsActualSiEsRecienteYPrecisa() {
        fun p(precision: Double, hace: Long) = com.grupopecuario.gpscamiones.ui.gp.UbicacionEntrega.posicion(-12.0, -77.0, precision, 1_000_000L - hace, 1_000_000L)
        org.junit.Assert.assertTrue(p(10.0, 3_000).reciente)
        org.junit.Assert.assertFalse(p(90.0, 0).reciente)
        org.junit.Assert.assertFalse(p(10.0, 200_000).reciente)
    }
}
