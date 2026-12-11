package com.grupopecuario.gpscamiones.auth

/**
 * Quién puede administrar el celular: entrar a Sistemas (configuración, SQLite, servidor,
 * asignación manual), activar datos de demostración, detener el seguimiento GPS y cerrar
 * la sesión. Solo el usuario de Sistemas (dortiz) o una cuenta administradora de la web.
 * El personal de distribución no puede hacerlo.
 */
object PermisosSistemas {

    /** Usuarios del ERP autorizados además de los administradores. */
    val USUARIOS_SISTEMAS = setOf("dortiz")

    fun puedeAdministrar(sesion: UserSession): Boolean =
        sesion.isAuthenticated && (sesion.role == Role.ADMIN || esUsuarioSistemas(sesion.username))

    fun puedeAbrirConfiguracionTecnica(sesion: UserSession): Boolean =
        sesion.isAuthenticated && sesion.role == Role.ADMIN

    /** Acepta "dortiz", "DOrtiz" o "dortiz@dominio" (correo con el mismo usuario). */
    fun esUsuarioSistemas(usuario: String?): Boolean {
        val base = usuario?.trim()?.substringBefore('@')?.lowercase().orEmpty()
        return base.isNotEmpty() && base in USUARIOS_SISTEMAS
    }
}
