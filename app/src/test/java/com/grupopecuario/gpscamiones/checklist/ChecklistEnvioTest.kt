package com.grupopecuario.gpscamiones.checklist
import org.junit.Assert.*
import org.junit.Test

class ChecklistEnvioTest {
    private val ayer=ChecklistIdentity("u1","Ana","cel1",7,"ABC-123","2026-12-31")

    @Test fun inspeccionSigueAbiertaTrasLaMedianoche() {
        assertTrue(ayer.sigueVigente(ayer))
        assertTrue(ayer.sigueVigente(ayer.copy(name="Ana P.",date="2027-01-01")))
        assertFalse(ayer.sigueVigente(ayer.copy(date="2027-01-02")))
        assertFalse(ayer.sigueVigente(ayer.copy(date="2026-12-30")))
    }
    @Test fun otraCuentaCamionOCelularNoPuedeContinuarla() {
        val hoy=ayer.copy(date="2027-01-01")
        listOf(hoy.copy(userId="u2"),hoy.copy(unitId=8),hoy.copy(plate="XYZ-999"),hoy.copy(deviceId="cel2"))
            .forEach { assertFalse(ayer.sigueVigente(it)) }
    }
    @Test fun variosChecklistsDelMismoDiaNoSeMezclan() {
        val segundo=ayer.copy(numero=2)
        assertEquals("u1|cel1|7|ABC-123|2026-12-31",ayer.key) // Los guardados por versiones anteriores siguen abriendo.
        assertEquals(3,setOf(ayer.key,segundo.key,ayer.copy(numero=3).key).size)
        assertTrue(segundo.sigueVigente(ayer))
        assertTrue(segundo.sigueVigente(ayer.copy(date="2027-01-01")))
        assertFalse(segundo.sigueVigente(ayer.copy(plate="XYZ-999")))
        assertEquals(listOf(MotivoNuevo.DNI),MotivoNuevo.entries.filter{it.conservaRespuestas})
    }
    @Test fun candadosAceptanUnaFallaConSuMotivo() {
        val item=ChecklistCatalog.items.first{it.number==16}
        val falla=Response(Answer.NO,"El de la puerta trasera no cierra",reasons=listOf("Candado o llave dañados"))
        assertTrue(ChecklistRules.problems(item,falla,Policy(),2).isEmpty())
        assertFalse(ChecklistRules.problems(item,falla.copy(reasons=emptyList()),Policy(),2).isEmpty())
        assertFalse(ChecklistRules.problems(item,falla,Policy(),null).isEmpty())
        assertTrue(ChecklistRules.problems(item,Response(),Policy(),0).isEmpty())
        assertEquals(Advisory.REVIEW_REQUIRED,ChecklistRules.advisory(mapOf(16 to falla)))
    }
    @Test fun soloSeDaPorEnviadaCuandoLlegaronTodasLasFotos() {
        assertFalse(EstadoEnvio().completo)
        assertFalse(EstadoEnvio(recibida=true,fotosPendientes=listOf("a")).completo)
        assertTrue(EstadoEnvio(recibida=true).completo)
        assertEquals("Enviando fotos · faltan 1",EstadoEnvio(true,listOf("a")).texto())
        assertEquals("Enviado al servidor",EstadoEnvio(true).texto())
    }
    @Test fun unRegistroRechazadoNoDetieneALosDemas() {
        listOf(400,409,413).forEach { assertTrue(ChecklistEnvio.soloEsteRegistro(it)) }
        listOf(401,404,429,503).forEach { assertFalse(ChecklistEnvio.soloEsteRegistro(it)) }
        assertTrue(ChecklistEnvio.espera(404)>ChecklistEnvio.espera(503))
    }
}
