package com.grupopecuario.gpscamiones.despacho

/**
 * Modelo del despacho del día tal como lo usa el personal de distribución.
 * Un destino (cliente) puede tener varios pedidos y varias guías de remisión.
 * Kotlin puro para poder probarlo sin Android.
 */

data class Producto(val nombre: String, val cantidad: Double, val unidad: String)

data class Pedido(
    val id: String,
    val numero: String,
    val pesoKg: Double,
    val productos: List<Producto>
)

data class GuiaRemision(
    /** Serie y número, ej. T001-001256. */
    val numero: String,
    val pesoKg: Double,
    val pedidoId: String?
)

data class Destino(
    val id: String,
    val orden: Int,
    val clienteId: String,
    val clienteNombre: String,
    /** Dirección de entrega; null si la web todavía no la envía. */
    val direccion: String?,
    /** Coordenadas autorizadas del destino (no se muestran radios ni geocercas). */
    val latitud: Double?,
    val longitud: Double?,
    val pedidos: List<Pedido>,
    val guias: List<GuiaRemision>
) {
    val pesoKg: Double
        get() = if (pedidos.isNotEmpty()) pedidos.sumOf { it.pesoKg } else guias.sumOf { it.pesoKg }
    val tieneCoordenadas: Boolean get() = latitud != null && longitud != null
}

enum class OrigenDespacho {
    /** Ruta asignada desde la web administrativa. */
    WEB,
    /** Datos ilustrativos: solo existen en la compilación de desarrollo. */
    DEMOSTRACION
}

data class Despacho(
    val id: String,
    val fecha: String,
    val placa: String,
    val destinos: List<Destino>,
    val origen: OrigenDespacho,
    val programacion: Programacion? = null,
    /** El chofer decide el orden de visita: no se marca ningún cliente como "siguiente". */
    val ordenLibre: Boolean = false,
    /** Número de la orden confirmada; null si los pedidos ya están en el camión y falta confirmarla. */
    val numero: String? = null
) {
    val etiqueta: String get() = when {
        numero != null -> "Despacho $numero"
        ordenLibre -> "Salida por confirmar"
        else -> "Despacho $id"
    }
    val pesoTotalKg: Double get() = destinos.sumOf { it.pesoKg }
}

/** Salida programada en la web. Horas en formato HH:mm. */
data class Programacion(val chofer: String, val auxiliar: String?, val salida: String, val retorno: String?) {
    /** Texto del aviso si la persona no es el chofer programado; null si coincide. No bloquea nada. */
    fun avisoPara(persona: String): String? = when {
        chofer.isBlank() || igual(persona, chofer) -> null
        auxiliar != null && igual(persona, auxiliar) -> "En la web figuras como auxiliar. El chofer programado es $chofer."
        else -> "El chofer programado para este camión es $chofer."
    }

    private fun igual(a: String, b: String) = normal(a) == normal(b)
    private fun normal(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").uppercase().split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ")
}

/** Resultado que el auxiliar declara al confirmar la entrega. */
enum class ResultadoEntrega(val etiqueta: String) {
    COMPLETA("Entrega completa"),
    PARCIAL("Entrega parcial"),
    RECHAZADA("Rechazada por el cliente"),
    NO_REALIZADA("No realizada");

    /** Si exige nombre y firma del receptor. */
    val requiereConformidad: Boolean get() = this == COMPLETA || this == PARCIAL
    val requiereObservacion: Boolean get() = this != COMPLETA

    companion object {
        fun desde(valor: String?): ResultadoEntrega? = entries.firstOrNull { it.name == valor }
    }
}

/** Estado del destino para el trabajador (no incluye validaciones geográficas). */
enum class EstadoDestino(val etiqueta: String) {
    PENDIENTE("Pendiente"),
    SIGUIENTE("Siguiente destino"),
    LLEGADA_REGISTRADA("Llegada registrada"),
    ENTREGADO("Entregado"),
    PARCIAL("Entrega parcial"),
    RECHAZADO("Rechazado"),
    NO_REALIZADO("No realizado");

    val atendido: Boolean get() = this == ENTREGADO || this == PARCIAL || this == RECHAZADO || this == NO_REALIZADO
}

data class AvanceDestino(
    val llegadaMs: Long?,
    val resultado: ResultadoEntrega?
)

/** Resumen del despacho para la pantalla de inicio. */
data class ResumenDespacho(
    val clientes: Int,
    val atendidos: Int,
    val pendientes: Int,
    val cargaInicialKg: Double,
    val cargaPendienteKg: Double,
    val porcentajeAvance: Int,
    val proximo: Destino?
)

object CalculoDespacho {

    fun estados(despacho: Despacho, avance: Map<String, AvanceDestino>): Map<String, EstadoDestino> {
        val base = despacho.destinos.associate { d ->
            val a = avance[d.id]
            d.id to when (a?.resultado) {
                ResultadoEntrega.COMPLETA -> EstadoDestino.ENTREGADO
                ResultadoEntrega.PARCIAL -> EstadoDestino.PARCIAL
                ResultadoEntrega.RECHAZADA -> EstadoDestino.RECHAZADO
                ResultadoEntrega.NO_REALIZADA -> EstadoDestino.NO_REALIZADO
                null -> if (a?.llegadaMs != null) EstadoDestino.LLEGADA_REGISTRADA else EstadoDestino.PENDIENTE
            }
        }.toMutableMap()
        // El siguiente destino es el primero en orden que sigue pendiente (si no hay uno con llegada en curso)
        if (!despacho.ordenLibre && base.values.none { it == EstadoDestino.LLEGADA_REGISTRADA }) {
            despacho.destinos.sortedBy { it.orden }
                .firstOrNull { base[it.id] == EstadoDestino.PENDIENTE }
                ?.let { base[it.id] = EstadoDestino.SIGUIENTE }
        }
        return base
    }

    fun resumen(despacho: Despacho, avance: Map<String, AvanceDestino>): ResumenDespacho {
        val estados = estados(despacho, avance)
        val atendidos = despacho.destinos.filter { estados[it.id]?.atendido == true }
        val total = despacho.destinos.size
        val proximo = despacho.destinos.sortedBy { it.orden }.firstOrNull {
            estados[it.id] == EstadoDestino.LLEGADA_REGISTRADA
        } ?: despacho.destinos.sortedBy { it.orden }.firstOrNull { estados[it.id] == EstadoDestino.SIGUIENTE }
        val entregadoKg = despacho.destinos
            .filter { estados[it.id] == EstadoDestino.ENTREGADO }
            .sumOf { it.pesoKg }
        return ResumenDespacho(
            clientes = total,
            atendidos = atendidos.size,
            pendientes = total - atendidos.size,
            cargaInicialKg = despacho.pesoTotalKg,
            // Lo parcial, rechazado o no realizado sigue a bordo hasta que la web lo concilie
            cargaPendienteKg = (despacho.pesoTotalKg - entregadoKg).coerceAtLeast(0.0),
            porcentajeAvance = if (total == 0) 0 else (atendidos.size * 100) / total,
            proximo = proximo
        )
    }
}
