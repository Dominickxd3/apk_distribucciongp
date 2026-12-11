package com.grupopecuario.gpscamiones.operacion

/**
 * Ciclo de vida de una parada tal como lo ve el personal y la web:
 *
 *   STOP_STARTED → (10 min continuos detenido) STOP_ALERT_CREATED → STOP_ENDED
 *
 * La respuesta del trabajador (STOP_REASON_SUBMITTED) no la genera el motor: la
 * registra la pantalla de respuesta sobre el mismo [stopId].
 */
sealed class EventoCicloParada {
    abstract val stopId: String
    abstract val fechaMs: Long

    data class Iniciada(
        override val stopId: String,
        override val fechaMs: Long,
        val latitud: Double,
        val longitud: Double,
        val precisionMetros: Double
    ) : EventoCicloParada()

    /** Una sola por parada, aunque siga detenido muchos más minutos. */
    data class AlertaCreada(
        override val stopId: String,
        override val fechaMs: Long,
        val inicioMs: Long,
        val segundosDetenido: Long
    ) : EventoCicloParada()

    data class Finalizada(
        override val stopId: String,
        override val fechaMs: Long,
        val inicioMs: Long,
        val latitud: Double,
        val longitud: Double,
        val tipo: TipoParada,
        val geocerca: Geocerca?
    ) : EventoCicloParada() {
        val duracionSegundos: Long get() = (fechaMs - inicioMs) / 1000
    }
}

/**
 * Parámetros de la alerta de parada prolongada (valores iniciales documentados en
 * docs/GP_RUTAS.md). La detección de la parada en sí usa [UmbralesParada].
 */
data class ParametrosAlertaParada(
    /** Tiempo detenido, con señal GPS continua, para pedir el motivo: 10 minutos. */
    val alertaSegundos: Long = 600,
    /**
     * Si entre dos lecturas válidas pasa más que esto, la señal se considera
     * perdida: el tiempo sin datos NO cuenta como tiempo detenido y el conteo
     * para la alerta vuelve a empezar desde la siguiente lectura.
     */
    val maximoHuecoSegundos: Long = 120
)

/** Estado persistible del motor (además del estado del [DetectorParadas]). */
data class EstadoMotorParadas(
    val detector: EstadoDetector = EstadoDetector(),
    val stopId: String = "",
    val inicioMs: Long = 0L,
    /** Desde cuándo hay lecturas continuas (sin huecos) estando detenido. */
    val continuoDesdeMs: Long = 0L,
    val ultimaLecturaValidaMs: Long = 0L,
    val alertaCreada: Boolean = false
)

/**
 * Detecta paradas y genera una alerta única cuando el vehículo lleva 10 minutos
 * detenido. Kotlin puro: se prueba con lecturas simuladas, sin esperar el tiempo real
 * (el "reloj" es la hora de cada lectura GPS).
 *
 * Reglas:
 *  - La detención y la reanudación las decide [DetectorParadas] (velocidad,
 *    desplazamiento respecto del centro y precisión).
 *  - Las lecturas con precisión peor que [UmbralesParada.precisionMaximaMetros]
 *    se ignoran: no inician, no alargan ni terminan paradas.
 *  - La falta de lecturas (GPS sin señal) nunca confirma una parada ni cuenta para
 *    la alerta: la alerta exige [ParametrosAlertaParada.alertaSegundos] de lecturas
 *    continuas estando detenido.
 *  - Cada parada tiene un único [EventoCicloParada.stopId] desde que empieza hasta
 *    que termina; la alerta se genera una sola vez.
 */
class StopDetectionEngine(
    estadoInicial: EstadoMotorParadas = EstadoMotorParadas(),
    private val parametros: ParametrosAlertaParada = ParametrosAlertaParada(),
    private val nuevoId: () -> String = { java.util.UUID.randomUUID().toString() }
) {
    private val detector = DetectorParadas(estadoInicial.detector)

    var estado: EstadoMotorParadas = estadoInicial
        private set

    /** Parada en curso (id e inicio), o null si el vehículo está en marcha. */
    val paradaActual: Pair<String, Long>?
        get() = estado.stopId.takeIf { it.isNotEmpty() }?.let { it to estado.inicioMs }

    data class Resultado(
        /** Eventos que ya existían (STOP_START/STOP_END) para la sincronización actual. */
        val eventosDetector: List<EventoOperativo>,
        val ciclo: List<EventoCicloParada>
    )

    fun procesar(
        punto: PuntoGps,
        geocercas: List<Geocerca>,
        umbrales: UmbralesParada
    ): Resultado {
        if (punto.precisionMetros > umbrales.precisionMaximaMetros) return Resultado(emptyList(), emptyList())
        val anterior = estado
        if (anterior.ultimaLecturaValidaMs > 0 && punto.fechaMs <= anterior.ultimaLecturaValidaMs) {
            return Resultado(emptyList(), emptyList())
        }

        val eventosDetector = detector.procesar(punto, geocercas, umbrales)
        val ciclo = mutableListOf<EventoCicloParada>()
        var e = anterior.copy(detector = detector.estado)

        val hueco = anterior.ultimaLecturaValidaMs > 0 &&
            (punto.fechaMs - anterior.ultimaLecturaValidaMs) / 1000 > parametros.maximoHuecoSegundos

        for (ev in eventosDetector) {
            when (ev) {
                is EventoOperativo.ParadaIniciada -> {
                    val id = nuevoId()
                    // Si la parada se confirmó justo después de un hueco de señal, el
                    // conteo continuo empieza en esta lectura, no en el inicio estimado.
                    val continuo = if (hueco) punto.fechaMs else ev.fechaMs
                    e = e.copy(stopId = id, inicioMs = ev.fechaMs, continuoDesdeMs = continuo, alertaCreada = false)
                    ciclo += EventoCicloParada.Iniciada(id, ev.fechaMs, ev.latitud, ev.longitud, punto.precisionMetros)
                }
                is EventoOperativo.ParadaFinalizada -> {
                    if (e.stopId.isNotEmpty()) {
                        ciclo += EventoCicloParada.Finalizada(
                            stopId = e.stopId,
                            fechaMs = ev.fechaMs,
                            inicioMs = ev.inicioMs,
                            latitud = ev.latitud,
                            longitud = ev.longitud,
                            tipo = ev.tipo,
                            geocerca = ev.geocerca
                        )
                    }
                    e = e.copy(stopId = "", inicioMs = 0L, continuoDesdeMs = 0L, alertaCreada = false)
                }
                else -> Unit
            }
        }

        if (e.stopId.isNotEmpty() && detector.estado.detenido && eventosDetector.none { it is EventoOperativo.ParadaIniciada }) {
            if (hueco) e = e.copy(continuoDesdeMs = punto.fechaMs)
            val continuo = (punto.fechaMs - e.continuoDesdeMs) / 1000
            if (!e.alertaCreada && continuo >= parametros.alertaSegundos) {
                e = e.copy(alertaCreada = true)
                ciclo += EventoCicloParada.AlertaCreada(
                    stopId = e.stopId,
                    fechaMs = punto.fechaMs,
                    inicioMs = e.inicioMs,
                    segundosDetenido = (punto.fechaMs - e.inicioMs) / 1000
                )
            }
        }

        estado = e.copy(ultimaLecturaValidaMs = punto.fechaMs)
        return Resultado(eventosDetector, ciclo)
    }
}
