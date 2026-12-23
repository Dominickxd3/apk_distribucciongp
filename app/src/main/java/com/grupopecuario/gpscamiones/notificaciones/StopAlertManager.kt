package com.grupopecuario.gpscamiones.notificaciones

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.grupopecuario.gpscamiones.ui.gp.ResponderParadaActivity

/**
 * Notificación de parada prolongada. La publica el servicio GPS (en primer plano),
 * por eso llega aunque la app esté minimizada o se esté usando Google Maps o Waze.
 * Una sola notificación por parada: su id se deriva del stopId.
 */
object StopAlertManager {

    const val CHANNEL_ALERTAS = "alertas_paradas"
    const val MENSAJE = "El vehículo permanece detenido desde hace 10 minutos. Por favor, indique el motivo."

    const val MENSAJE_CLIENTE_AJENO = "Estás detenido en un cliente que no está en tu despacho. Indica el motivo."

    fun crearCanales(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTAS, "Alertas operativas", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Paradas prolongadas y solicitudes de justificación"
                enableVibration(true)
            }
        )
    }

    private fun idNotificacion(stopId: String) = 20_000 + (stopId.hashCode() and 0x7FFF)

    fun mostrar(context: Context, stopId: String, clienteAjeno: String? = null) {
        val mensaje = if (clienteAjeno != null) MENSAJE_CLIENTE_AJENO else MENSAJE
        crearCanales(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // Sin permiso la alerta sigue registrada y visible en la bandeja de Alertas
            Log.w("GPSCamiones", "Alerta de parada $stopId registrada sin notificación (permiso denegado)")
            return
        }
        val abrir = Intent(context, ResponderParadaActivity::class.java).apply {
            putExtra(ResponderParadaActivity.EXTRA_STOP_ID, stopId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, idNotificacion(stopId), abrir,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notificacion = NotificationCompat.Builder(context, CHANNEL_ALERTAS)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Parada prolongada detectada")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(mensaje, clienteAjeno?.let { "Cliente: $it" }).joinToString("\n") + "\nResponda solo cuando sea seguro hacerlo."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pending)
            .addAction(0, "Indicar motivo", pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(idNotificacion(stopId), notificacion)
        } catch (e: SecurityException) {
            Log.w("GPSCamiones", "No se pudo mostrar la alerta de parada", e)
        }
    }

    /** Al reanudar la marcha se retira la notificación; la alerta sigue en la bandeja. */
    fun retirar(context: Context, stopId: String) {
        NotificationManagerCompat.from(context).cancel(idNotificacion(stopId))
    }
}
