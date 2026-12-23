package com.grupopecuario.gpscamiones.notificaciones

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.grupopecuario.gpscamiones.MainActivity
import com.grupopecuario.gpscamiones.R

/** Aviso en el celular y en la campana cuando la web cambia los pedidos del camión. */
object AvisoPedidos {
    private const val CANAL = "pedidos_camion"
    private const val ID_AVISO = 42_000

    fun mostrar(context: Context, titulo: String, detalle: String) {
        Notificaciones.agregar(context, titulo, detalle)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CANAL, "Pedidos del camión", NotificationManager.IMPORTANCE_HIGH))
        val abrir = PendingIntent.getActivity(context, ID_AVISO,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        NotificationManagerCompat.from(context).notify(ID_AVISO + (System.currentTimeMillis() and 0x3FF).toInt(),
            NotificationCompat.Builder(context, CANAL)
                .setSmallIcon(R.drawable.lucide_package)
                .setContentTitle(titulo).setContentText(detalle)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detalle))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(abrir).setAutoCancel(true)
                .build())
    }
}
