package com.grupopecuario.gpscamiones.operacion

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.grupopecuario.gpscamiones.GPSSyncClient
import com.grupopecuario.gpscamiones.auth.AuthRepository
import com.grupopecuario.gpscamiones.checklist.ChecklistEnvio
import com.grupopecuario.gpscamiones.datos.RegistroOperativo
import kotlin.concurrent.thread

/**
 * Sube las entregas, sus fotos, las paradas con su motivo y los checklists guardados en el celular aunque la app esté cerrada
 * y el GPS apagado. Android la ejecuta cuando hay internet y sobrevive al reinicio del equipo.
 */
class EnvioEnSegundoPlano : JobService() {

    companion object {
        private const val ID = 7301
        private const val REINTENTO_MS = 60_000L
        /** Android corta la tarea a los 10 minutos; lo que falte sigue en la siguiente. */
        private const val MAXIMO_MS = 8 * 60_000L

        /** Sin nada pendiente no programa nada. Se puede llamar desde la pantalla. */
        fun programar(context: Context) {
            val app = context.applicationContext
            thread(name = "programar-envio") {
                try {
                    val tareas = app.getSystemService(JobScheduler::class.java) ?: return@thread
                    if (tareas.getPendingJob(ID) != null || !hayPendientes(app)) return@thread
                    tareas.schedule(
                        JobInfo.Builder(ID, ComponentName(app, EnvioEnSegundoPlano::class.java))
                            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                            .setPersisted(true)
                            .setBackoffCriteria(REINTENTO_MS, JobInfo.BACKOFF_POLICY_LINEAR)
                            .build()
                    )
                } catch (e: Exception) {
                    Log.w("GPSCamiones", "No se pudo programar el envío en segundo plano", e)
                }
            }
        }

        private fun hayPendientes(app: Context): Boolean {
            val registro = RegistroOperativo.getInstance(app)
            return registro.entregasPendientes(1).isNotEmpty() || registro.evidenciasPorEnviar().isNotEmpty() ||
                registro.paradasPorEnviar(1).isNotEmpty() ||
                ChecklistEnvio.hayPendientes(app)
        }
    }

    @Volatile private var detenida = false

    override fun onStartJob(params: JobParameters): Boolean {
        detenida = false
        val app = applicationContext
        thread(name = "envio-segundo-plano") {
            val faltan = try {
                AuthRepository(app).renovarSesionSiHaceFalta()
                GPSSyncClient(app).vaciarPendientes()
                // Las fotos suben en sus propios hilos: la tarea sigue viva hasta que terminen
                val limite = System.currentTimeMillis() + MAXIMO_MS
                while (!detenida && System.currentTimeMillis() < limite && (EntregaFotosEnvio.ocupado || ChecklistEnvio.ocupado)) Thread.sleep(500)
                hayPendientes(app)
            } catch (e: Exception) {
                Log.w("GPSCamiones", "Envío en segundo plano pendiente: ${e.javaClass.simpleName}")
                true
            }
            Log.i("GPSCamiones", "Envío en segundo plano: ${if (faltan) "queda pendiente, se reintentará" else "todo enviado"}")
            if (!detenida) jobFinished(params, faltan)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        detenida = true
        return true
    }
}
