package com.grupopecuario.gpscamiones.ui.gp

import android.Manifest
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.storage.StorageManager
import android.provider.Settings
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.grupopecuario.gpscamiones.GPSDatabaseHelper
import com.grupopecuario.gpscamiones.GPSLocationService
import java.net.Inet4Address

/**
 * Datos técnicos del celular para "Información del dispositivo". Solo usa APIs
 * públicas que no piden permisos nuevos: Android no deja leer IMEI ni número de
 * serie a una app normal (desde Android 10), por eso se muestran "No disponible".
 */
data class InfoDispositivo(
    /** Nombre que el usuario le puso al celular (Ajustes → Acerca del teléfono). */
    val nombre: String?,
    val fabricante: String,
    val modelo: String,
    val android: String,
    val parcheSeguridad: String?,
    val bateriaPct: Int?,
    val cargando: Boolean,
    val temperaturaC: Double?,
    val ahorroEnergia: Boolean,
    val sinRestriccionBateria: Boolean,
    val almacenamientoTotal: Long?,
    val almacenamientoLibre: Long?,
    val operador: String?,
    val estadoSim: String,
    /** "4G LTE", "5G", "3G", "2G" o null si no se pudo leer. */
    val redMovil: String?,
    /** 0 a 4, como las barras de Android. */
    val nivelSenal: Int?,
    val dbm: Int?,
    /** "WiFi", "Datos móviles" o "Sin conexión". */
    val conexionActiva: String,
    val ipLocal: String?,
    val servicioGps: Boolean,
    val ubicacionHabilitada: Boolean,
    val ubicacionPrecisa: Boolean,
    val ubicacionSegundoPlano: Boolean,
    val ultimaPrecisionM: Double?,
    val ultimaUbicacionMs: Long?,
    val ubicacionSimulada: Boolean?,
    /** Registrados por Sistemas en la web (Android no deja leerlos). */
    val imei: String? = null,
    val imei2: String? = null,
    val numeroSerie: String? = null
) {
    val almacenamientoUsadoPct: Int?
        get() {
            val total = almacenamientoTotal ?: return null
            val libre = almacenamientoLibre ?: return null
            if (total <= 0) return null
            return (((total - libre) * 100) / total).toInt().coerceIn(0, 100)
        }

    companion object {
        /** Se ejecuta en segundo plano (lee SQLite y servicios del sistema). */
        fun leer(context: Context): InfoDispositivo {
            val ctx = context.applicationContext
            val bateria = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val nivel = bateria?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val escala = bateria?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val estado = bateria?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val temperatura = bateria?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            val power = ctx.getSystemService(PowerManager::class.java)
            val (total, libre) = almacenamiento(ctx)
            val tel = ctx.getSystemService(TelephonyManager::class.java)
            val (red, nivelSenal, dbm) = senal(tel)
            val ultima = ultimaPosicion(ctx)
            val (imei, imei2, serie) = com.grupopecuario.gpscamiones.operacion.OperacionRepository
                .getInstance(ctx).identidadRegistrada()

            return InfoDispositivo(
                nombre = leerNombre(ctx),
                fabricante = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
                modelo = Build.MODEL,
                android = Build.VERSION.RELEASE,
                parcheSeguridad = Build.VERSION.SECURITY_PATCH.takeIf { it.isNotBlank() },
                bateriaPct = if (nivel >= 0 && escala > 0) nivel * 100 / escala else null,
                cargando = estado == BatteryManager.BATTERY_STATUS_CHARGING || estado == BatteryManager.BATTERY_STATUS_FULL,
                temperaturaC = if (temperatura != Int.MIN_VALUE) temperatura / 10.0 else null,
                ahorroEnergia = power?.isPowerSaveMode == true,
                sinRestriccionBateria = power?.isIgnoringBatteryOptimizations(ctx.packageName) == true,
                almacenamientoTotal = total,
                almacenamientoLibre = libre,
                operador = operador(tel),
                estadoSim = when (tel?.simState) {
                    TelephonyManager.SIM_STATE_READY -> "Activa"
                    TelephonyManager.SIM_STATE_ABSENT -> "Sin SIM"
                    TelephonyManager.SIM_STATE_PIN_REQUIRED, TelephonyManager.SIM_STATE_PUK_REQUIRED -> "Bloqueada"
                    null -> "No disponible"
                    else -> "No disponible"
                },
                redMovil = red,
                nivelSenal = nivelSenal,
                dbm = dbm,
                conexionActiva = conexion(ctx),
                ipLocal = ipLocal(ctx),
                servicioGps = GPSLocationService.isServiceRunning,
                ubicacionHabilitada = GPSLocationService.ubicacionActivada(ctx),
                ubicacionPrecisa = concedido(ctx, Manifest.permission.ACCESS_FINE_LOCATION),
                ubicacionSegundoPlano = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    concedido(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                ultimaPrecisionM = ultima?.first,
                ultimaUbicacionMs = ultima?.second,
                ubicacionSimulada = ultima?.third,
                imei = imei,
                imei2 = imei2,
                numeroSerie = serie
            )
        }

        /** Operadores de Perú por código MCC-MNC de la SIM. */
        private val OPERADORES_PE = mapOf(
            "71606" to "Movistar", "71610" to "Claro", "71617" to "Entel", "71615" to "Bitel", "71607" to "Entel"
        )

        /**
         * Operador de la SIM (no el nombre que transmite la antena, que puede ser
         * publicitario, p. ej. "TuCeluConRegalo" en Movistar). Sin permisos.
         */
        private fun operador(tel: TelephonyManager?): String? {
            if (tel == null) return null
            OPERADORES_PE[tel.simOperator]?.let { return it }
            val sim = tel.simOperatorName?.trim().orEmpty()
            if (sim.isNotEmpty()) return sim.replaceFirstChar { it.uppercase() }
            return tel.networkOperatorName?.trim()?.takeIf { it.isNotEmpty() }
        }

        private fun concedido(ctx: Context, permiso: String) =
            ContextCompat.checkSelfPermission(ctx, permiso) == PackageManager.PERMISSION_GRANTED

        private fun leerNombre(ctx: Context): String? = try {
            Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME)
                ?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) { null }

        private fun almacenamiento(ctx: Context): Pair<Long?, Long?> = try {
            val stats = ctx.getSystemService(StorageStatsManager::class.java)
            stats.getTotalBytes(StorageManager.UUID_DEFAULT) to stats.getFreeBytes(StorageManager.UUID_DEFAULT)
        } catch (_: Exception) {
            null to null
        }

        /** Tipo de red y nivel según la señal actual (no requiere permiso de teléfono). */
        private fun senal(tel: TelephonyManager?): Triple<String?, Int?, Int?> {
            if (tel == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return Triple(null, null, null)
            return try {
                val s = tel.signalStrength ?: return Triple(null, null, null)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return Triple(null, s.level, null)
                val celda = s.cellSignalStrengths.firstOrNull()
                val red = when (celda) {
                    is CellSignalStrengthNr -> "5G"
                    is CellSignalStrengthLte -> "4G LTE"
                    is CellSignalStrengthWcdma, is CellSignalStrengthTdscdma -> "3G"
                    is CellSignalStrengthGsm, is CellSignalStrengthCdma -> "2G"
                    else -> null
                }
                val dbm = celda?.dbm?.takeIf { it != Int.MAX_VALUE && it < 0 }
                Triple(red, s.level, dbm)
            } catch (_: Exception) {
                Triple(null, null, null)
            }
        }

        private fun conexion(ctx: Context): String {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return "Sin conexión"
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Sin conexión"
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos móviles"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cable"
                else -> "Otra"
            }
        }

        private fun ipLocal(ctx: Context): String? = try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            cm?.getLinkProperties(cm.activeNetwork)?.linkAddresses
                ?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
        } catch (_: Exception) { null }

        /** Precisión, hora y si era simulada, de la última posición guardada. */
        private fun ultimaPosicion(ctx: Context): Triple<Double, Long, Boolean>? = try {
            GPSDatabaseHelper.getInstance(ctx).readableDatabase.rawQuery(
                "SELECT precision_m, fecha_gps_utc, es_simulada FROM ubicaciones ORDER BY fecha_gps_utc DESC LIMIT 1", null
            ).use { c -> if (c.moveToFirst()) Triple(c.getDouble(0), c.getLong(1), c.getInt(2) == 1) else null }
        } catch (_: Exception) { null }
    }
}
