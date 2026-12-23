package com.grupopecuario.gpscamiones.ui.gp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Tasks
import com.grupopecuario.gpscamiones.GPSLocationService
import com.grupopecuario.gpscamiones.datos.PosicionDisponible
import java.util.concurrent.TimeUnit

/** Ubicación tomada en el momento de cerrar la entrega, esté o no activo el seguimiento del recorrido. */
internal object UbicacionEntrega {
    private const val ESPERA_MS = 12_000L

    /** Qué debe activar el chofer antes de confirmar; null si está todo listo. */
    fun impedimento(context: Context): String? = when {
        !GPSLocationService.ubicacionActivada(context) -> "Activa la ubicación del celular para confirmar la entrega."
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ->
            "Permite la ubicación precisa a GP Rutas para confirmar la entrega."
        else -> null
    }

    /** En un hilo de fondo. null si no hubo señal a tiempo o la ubicación es simulada. */
    @SuppressLint("MissingPermission")
    fun tomar(context: Context): PosicionDisponible? = try {
        val pedido = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(5_000).setDurationMillis(ESPERA_MS).build()
        Tasks.await(LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(pedido, null),
            ESPERA_MS + 3_000, TimeUnit.MILLISECONDS)
            ?.takeIf { !LocationCompat.isMock(it) }
            ?.let { posicion(it.latitude, it.longitude, it.accuracy.toDouble(), it.time, System.currentTimeMillis()) }
    } catch (e: Exception) {
        Log.w("GPRutas", "Sin ubicación al confirmar la entrega: ${e.javaClass.simpleName}")
        null
    }

    fun posicion(latitud: Double, longitud: Double, precision: Double, fechaMs: Long, ahoraMs: Long): PosicionDisponible {
        val antiguedad = ((ahoraMs - fechaMs) / 1000).coerceAtLeast(0)
        return PosicionDisponible(latitud = latitud, longitud = longitud, precisionMetros = precision, fechaGpsMs = fechaMs,
            antiguedadSegundos = antiguedad,
            reciente = antiguedad <= PosicionDisponible.MAXIMA_ANTIGUEDAD_S && precision <= PosicionDisponible.MAXIMA_PRECISION_M)
    }
}
