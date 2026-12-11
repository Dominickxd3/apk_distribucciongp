package com.grupopecuario.gpscamiones

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitesServidorTest {
    @Test
    fun paradaDeMasDeSieteDiasNoSeEnvia() {
        // Caso real del Samsung A03: celular quieto 8,8 días
        assertTrue(GPSSyncClient.excedeLimitesServidor("""{"durationSeconds":763235}"""))
    }

    @Test
    fun paradasNormalesYEventosSinDuracionSiSeEnvian() {
        assertFalse(GPSSyncClient.excedeLimitesServidor("""{"durationSeconds":155088}"""))
        assertFalse(GPSSyncClient.excedeLimitesServidor("""{"durationSeconds":604800}"""))
        assertFalse(GPSSyncClient.excedeLimitesServidor("{}"))
        assertFalse(GPSSyncClient.excedeLimitesServidor(null))
        assertFalse(GPSSyncClient.excedeLimitesServidor("no es json"))
    }
}
