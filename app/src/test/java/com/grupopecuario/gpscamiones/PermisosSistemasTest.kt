package com.grupopecuario.gpscamiones

import com.grupopecuario.gpscamiones.auth.PermisosSistemas
import com.grupopecuario.gpscamiones.auth.Role
import com.grupopecuario.gpscamiones.auth.UserSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermisosSistemasTest {

    private fun sesion(usuario: String, rol: Role, token: String? = "jwt", vence: Long = 0L) =
        UserSession(usuario, usuario, "", usuario, rol, token, 1L, expiresAtMs = vence)

    @Test
    fun dortizYAdministradoresPuedenAdministrar() {
        assertTrue(PermisosSistemas.puedeAdministrar(sesion("dortiz", Role.CONDUCTOR)))
        assertTrue(PermisosSistemas.puedeAdministrar(sesion("DOrtiz", Role.CONDUCTOR)))
        assertTrue(PermisosSistemas.puedeAdministrar(sesion("dortiz@grupopecuario.com", Role.CONDUCTOR)))
        assertTrue(PermisosSistemas.puedeAdministrar(sesion("jperez", Role.ADMIN)))
    }

    @Test
    fun conductoresYSupervisoresNoPueden() {
        assertFalse(PermisosSistemas.puedeAdministrar(sesion("jperez", Role.CONDUCTOR)))
        assertFalse(PermisosSistemas.puedeAdministrar(sesion("jperez", Role.SUPERVISOR)))
        assertFalse(PermisosSistemas.puedeAdministrar(sesion("dortizz", Role.CONDUCTOR)))
    }

    @Test
    fun sinSesionValidaNadiePuede() {
        assertFalse(PermisosSistemas.puedeAdministrar(sesion("dortiz", Role.ADMIN, token = null)))
        assertFalse(PermisosSistemas.puedeAdministrar(sesion("dortiz", Role.ADMIN, vence = 1000L)))
        assertFalse(PermisosSistemas.puedeAdministrar(sesion("invitado", Role.INVITADO)))
    }
}
