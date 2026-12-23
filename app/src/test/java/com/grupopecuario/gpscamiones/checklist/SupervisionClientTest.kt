package com.grupopecuario.gpscamiones.checklist

import com.grupopecuario.gpscamiones.auth.Role
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SupervisionClientTest {
    private fun recibido(id: String, hallazgos: Int = 0, riesgos: Int = 0) =
        ChecklistRecibido("cel", id, "ABC-123", "Persona de prueba", 0L, hallazgos, riesgos, null)

    @Test fun avisaSoloDeLosChecklistsQueNoConocia() {
        val lista = listOf(recibido("2"), recibido("1"))
        assertTrue("la primera consulta no avisa de lo antiguo", AvisosSupervisor.nuevos(null, lista).isEmpty())
        assertEquals(listOf("2"), AvisosSupervisor.nuevos(setOf("cel|1"), lista).map { it.id })
        assertTrue(AvisosSupervisor.nuevos(setOf("cel|1", "cel|2"), lista).isEmpty())
    }

    @Test fun elAvisoDestacaRiesgoYFallas() {
        assertEquals("Checklist nuevo: ABC-123", AvisosSupervisor.texto(listOf(recibido("1"))).first)
        assertTrue("Riesgo inmediato" in AvisosSupervisor.texto(listOf(recibido("1", 2, 1))).second)
        assertTrue("2 fallas" in AvisosSupervisor.texto(listOf(recibido("1", 2))).second)
        assertEquals("2 checklists nuevos" to "ABC-123", AvisosSupervisor.texto(listOf(recibido("1"), recibido("2"))))
    }

    /** En la PC, Android solo trae un org.json vacío: sin uno real estas pruebas se omiten. */
    private fun conJson() = assumeTrue(runCatching { JSONObject().put("a", 1) }.isSuccess)

    @Test fun `solo supervisor y administrador ven la revision`() {
        assertEquals(listOf(Role.ADMIN, Role.SUPERVISOR), Role.entries.filter { SupervisionClient.puedeRevisar(it) })
    }

    @Test fun `lee la lista con y sin supervisor`() {
        conJson()
        val fila = """{"celular":"c","id":"i","placa":"ABC-123","inspector":"Ana","cerrada":5,"hallazgos":1,"riesgos":0,"supervisor":"""
        val lista = SupervisionClient.leerLista("""{"checklists":[${fila}null},$fila"Rosa"}]}""")
        assertNull(lista[0].supervisor)
        assertEquals("Rosa", lista[1].supervisor)
        assertNull(lista[0].programado)
        val otro = SupervisionClient.leerLista("""{"checklists":[${fila}null,"programado":{"chofer":"José Uno","coincide":false,"esAuxiliar":true}}]}""")[0]
        assertTrue("José Uno" in otro.programado!!.aviso!! && "auxiliar" in otro.programado!!.aviso!!)
        assertTrue("No es el chofer programado (José Uno)" in AvisosSupervisor.texto(listOf(otro)).second)
        assertNull(ChoferProgramado("José Uno", true, false).aviso)
    }

    @Test fun `muestra respuestas, fallas, candados y fotos`() {
        conJson()
        val d = SupervisionClient.leerDetalle("""{"registro":{"inspector":{"dni":"00000001","cargo":"Conductor"},"padlocks":"3","notes":"",
            "signature":[[[0.1,0.2],[0.3,0.4]]],
            "catalog":[{"number":7,"section":"S","name":"Neumáticos","criterion":"x"},{"number":16,"section":"S","name":"Candados"},{"number":1,"section":"S","name":"Tarjeta"}],
            "answers":{"7":{"answer":"NO","risk":true,"reasons":["Corte"],"observation":"Lado derecho","photos":["AB"]},"16":{"answer":""},"1":{"answer":"YES"}}},
            "fotosRecibidas":["ab"],"conformidad":null}""")
        assertTrue(d.controles[0].falla && d.controles[0].riesgo)
        assertEquals("Corte. Lado derecho", d.controles[0].detalle)
        assertTrue(d.controles[0].fotos.single() in d.fotosRecibidas)
        assertEquals(listOf("No", "3 candados", "Sí"), d.controles.map { it.respuesta })
        assertEquals(2, d.firma.single().size)
        assertNull(d.conformidad)
    }

    @Test fun `la firma viaja como coordenadas`() {
        conJson()
        val o = JSONObject(SupervisionClient.cuerpoFirma(listOf(listOf(0f to 0.5f, 1f to 1f)), " Conforme "))
        assertEquals("Conforme", o.getString("observacion"))
        assertEquals(0.5, o.getJSONArray("firma").getJSONArray(0).getJSONArray(0).getDouble(1), 0.0001)
    }

    @Test fun `explica cada falla`() {
        assertTrue(SupervisionClient.mensajeDeFalla(404, "Cannot GET /x").contains("aún no está activada"))
        assertEquals("Ya firmado por Rosa", SupervisionClient.mensajeDeFalla(409, "Ya firmado por Rosa"))
        assertFalse(SupervisionClient.mensajeDeFalla(403, null).contains("código"))
    }
}
