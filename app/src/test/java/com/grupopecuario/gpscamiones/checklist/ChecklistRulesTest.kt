package com.grupopecuario.gpscamiones.checklist
import org.junit.Assert.*
import org.junit.Test

class ChecklistRulesTest {
    @Test fun catalogMatchesSpecification() {
        assertEquals(listOf(6,3,4,6,5),ChecklistCatalog.sections.map{it.items.size})
        assertEquals((1..24).toSet(),ChecklistCatalog.items.map{it.number}.toSet())
        assertEquals(13,ChecklistCatalog.items.count{it.criticality==Criticality.ALTA})
        assertEquals(10,ChecklistCatalog.items.count{it.criticality==Criticality.MEDIA})
        assertEquals(1,ChecklistCatalog.items.count{it.criticality==Criticality.BAJA})
    }
    @Test fun highAndImmediateRiskBlock() {
        assertEquals(Advisory.BLOCKED,ChecklistRules.advisory(mapOf(7 to Response(Answer.NO))))
        assertEquals(Advisory.BLOCKED,ChecklistRules.advisory(mapOf(1 to Response(Answer.NO,risk=true))))
        assertEquals(Advisory.REVIEW_REQUIRED,ChecklistRules.advisory(mapOf(4 to Response(Answer.NO))))
        assertEquals(Advisory.PENDING,ChecklistRules.advisory(mapOf(7 to Response(Answer.YES))))
    }
    @Test fun noRequiresObservationAndEvidenceWhenConfigured() {
        val item=ChecklistCatalog.items.first{it.number==7}
        assertEquals(3,ChecklistRules.problems(item,Response(Answer.NO),Policy(evidenceRequired=setOf(7)),null).size)
        assertTrue(ChecklistRules.problems(item,Response(Answer.NO,"Daño",photos=listOf("photo"),reasons=listOf("Corte o deformación")),Policy(evidenceRequired=setOf(7)),null).isEmpty())
    }
    @Test fun fotoSoloEnLosControlesDefinidosYEnTodaFalla() {
        // Números tal como se ven en la pantalla y en el PDF.
        val conFoto = ChecklistCatalog.items.withIndex()
            .filter { (_, item) -> ChecklistRules.fotoObligatoria(item, Answer.YES) }.map { it.index + 1 }
        assertEquals(listOf(1, 4, 7, 9, 10, 11, 13, 14, 15, 16, 18, 19, 21, 22, 23), conFoto)
        assertTrue(ChecklistCatalog.items.all { ChecklistRules.fotoObligatoria(it, Answer.NO) })
        assertFalse(ChecklistCatalog.items.any { ChecklistRules.fotoObligatoria(it, Answer.NA) })
    }
    @Test fun dniFindsOnlyAnExactPerson() {
        val person=Inspector("00000009","Ana","Prueba","Conductora","COM DISTRIBUCION - 2020")
        assertEquals(person,ChecklistPersonal.buscar("00000009",listOf(person)))
        assertNull(ChecklistPersonal.buscar("0000000",listOf(person)))
        assertNull(ChecklistPersonal.buscar("00000008",listOf(person)))
        assertNotNull(ChecklistPersonal.buscar("00000009",listOf(person.copy(area=" com  Distribución - 2020 "))))
        listOf("COM VENTAS - 2010","COM DISTRIBUCION - 2021","COM DISTRIBUCION","").forEach {
            assertNull(ChecklistPersonal.buscar("00000009",listOf(person.copy(area=it))))
        }
        assertEquals("12345678",ChecklistPersonal.limpiar("12.345-678 99"))
    }
    @Test fun refrigerationCannotBeAssumed() {
        val item=ChecklistCatalog.items.first{it.number==24}
        assertFalse(ChecklistRules.problems(item,Response(Answer.NA),Policy(),null).isEmpty())
        assertTrue(ChecklistRules.problems(item,Response(Answer.NA),Policy(refrigeration=false),null).isEmpty())
        val noRange=Policy(refrigeration=true)
        assertTrue(ChecklistRules.problems(item,Response(Answer.YES,reading="3,5",noAlarm=true),noRange,null).isEmpty())
        assertFalse(ChecklistRules.problems(item,Response(Answer.YES,reading="",noAlarm=true),noRange,null).isEmpty())
        assertFalse(ChecklistRules.problems(item,Response(Answer.YES,reading="3"),noRange,null).isEmpty())
        assertEquals(listOf("Indica si el camión tiene equipo de frío."),ChecklistRules.problems(item,Response(),Policy(),null))
        val stopped=Response(Answer.NO,"No enciende",photos=listOf("photo"),reasons=listOf(ChecklistRules.EQUIPO_NO_FUNCIONA))
        assertTrue(ChecklistRules.problems(item,stopped,noRange,null).isEmpty())
        assertFalse(ChecklistRules.problems(item,stopped.copy(reasons=listOf("Alarma del equipo")),noRange,null).isEmpty())
        val p=Policy(refrigeration=true,minTemp=-20.0,maxTemp=-15.0)
        assertTrue(ChecklistRules.problems(item,Response(Answer.YES,reading="-18",noAlarm=true),p,null).isEmpty())
        assertFalse(ChecklistRules.problems(item,Response(Answer.YES,reading="12",noAlarm=true),p,null).isEmpty())
    }
}
