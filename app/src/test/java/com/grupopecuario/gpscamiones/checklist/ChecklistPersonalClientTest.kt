package com.grupopecuario.gpscamiones.checklist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecklistPersonalClientTest {
    @Test fun `una falla del servidor nunca se presenta como un DNI incorrecto`() {
        val sinActivar = ChecklistPersonalClient.mensajeDeFalla(404)
        assertTrue(sinActivar.contains("no está activado en el servidor") || sinActivar.contains("aún no está activado"))
        assertFalse(sinActivar.contains("Reintenta"))
        assertTrue(ChecklistPersonalClient.mensajeDeFalla(503).contains("503"))
        assertTrue(ChecklistPersonalClient.mensajeDeFalla(503).contains("No es un error de tu DNI"))
    }
}