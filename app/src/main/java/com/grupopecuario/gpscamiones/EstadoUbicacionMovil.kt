package com.grupopecuario.gpscamiones

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import java.util.concurrent.Executors

internal object EstadoUbicacionMovil {
    private val envio = Executors.newSingleThreadExecutor()

    fun registrar(context: Context, apagando: Boolean = false): Boolean {
        if (!AuthManager.getInstance(context).getCurrentSession().isAuthenticated) return false
        return RegistroOperativo.getInstance(context)
            .registrarEstadoUbicacion(if (apagando) "APAGADO_REPORTADO" else estadoActual(context))
    }

    fun estadoActual(context: Context): String =
        when {
            !GPSLocationService.ubicacionActivada(context) -> "UBICACION_DESACTIVADA"
            !concedido(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                (Build.VERSION.SDK_INT >= 29 && !concedido(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) ->
                "PERMISO_UBICACION_FALTANTE"
            else -> "UBICACION_ACTIVADA"
        }

    fun enviarPendientes(context: Context) {
        val app = context.applicationContext
        envio.execute {
            if (OperacionRepository.hayInternet(app)) GPSSyncClient(app).sincronizarEstadosUbicacion()
        }
    }

    private fun concedido(context: Context, permiso: String): Boolean =
        ContextCompat.checkSelfPermission(context, permiso) == PackageManager.PERMISSION_GRANTED
}
