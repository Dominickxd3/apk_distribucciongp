package com.grupopecuario.gpscamiones

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.datos.RegistroOperativo

internal object EstadoUbicacionMovil {
    fun registrar(context: Context, apagando: Boolean = false): Boolean {
        if (!AuthManager.getInstance(context).getCurrentSession().isAuthenticated) return false
        val estado = when {
            apagando -> "APAGADO_REPORTADO"
            !GPSLocationService.ubicacionActivada(context) -> "UBICACION_DESACTIVADA"
            !concedido(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                (Build.VERSION.SDK_INT >= 29 && !concedido(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) ->
                "PERMISO_UBICACION_FALTANTE"
            else -> "UBICACION_ACTIVADA"
        }
        return RegistroOperativo.getInstance(context).registrarEstadoUbicacion(estado)
    }

    private fun concedido(context: Context, permiso: String): Boolean =
        ContextCompat.checkSelfPermission(context, permiso) == PackageManager.PERMISSION_GRANTED
}
