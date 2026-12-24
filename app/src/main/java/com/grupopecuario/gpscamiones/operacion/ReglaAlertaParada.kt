package com.grupopecuario.gpscamiones.operacion

import com.grupopecuario.gpscamiones.despacho.AvanceDestino
import com.grupopecuario.gpscamiones.despacho.CalculoDespacho
import com.grupopecuario.gpscamiones.despacho.Despacho
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.EstadoDestino

/**
 * Decide si una parada de 10 minutos pide el motivo. Solo la base y los clientes del
 * propio despacho quedan sin alerta; en un cliente ajeno se avisa y se dice cuál es.
 */
object ReglaAlertaParada {

    /** Por qué una parada de más de 10 minutos no pide el motivo. El nombre se envía tal cual a la web. */
    enum class Omision { BASE, CLIENTE_DEL_DESPACHO, SIN_DESPACHO, TODO_ENTREGADO }

    /** [omitir]: por qué no se avisa, o null si se avisa. */
    data class Decision(val omitir: Omision? = null, val clienteAjeno: String? = null)

    /** La web ubica al cliente en el centro de su geocerca, que en un polígono irregular puede quedar algo afuera. */
    private const val MARGEN_M = 30.0

    fun decidir(dentro: List<Geocerca>, despacho: Despacho?, avance: Map<String, AvanceDestino>): Decision {
        if (dentro.any { it.tipo == TipoGeocerca.BASE }) return Decision(Omision.BASE)
        if (despacho == null) return Decision(Omision.SIN_DESPACHO)
        if (CalculoDespacho.resumen(despacho, avance).pendientes <= 0) return Decision(Omision.TODO_ENTREGADO)

        val clientes = dentro.filter { it.tipo == TipoGeocerca.CLIENTE }
        if (clientes.isEmpty()) return Decision()
        if (clientes.any { g -> despacho.destinos.any { esDe(g, it) } }) return Decision(Omision.CLIENTE_DEL_DESPACHO)
        // Sin ubicación en la web no hay con qué comparar: vale la llegada que registró el chofer
        val estados = CalculoDespacho.estados(despacho, avance)
        if (despacho.destinos.any { !it.tieneCoordenadas && estados[it.id] == EstadoDestino.LLEGADA_REGISTRADA })
            return Decision(Omision.CLIENTE_DEL_DESPACHO)
        return Decision(clienteAjeno = clientes.first().nombre)
    }

    private fun esDe(g: Geocerca, d: Destino): Boolean {
        val lat = d.latitud
        val lon = d.longitud
        return lat != null && lon != null && g.contiene(lat, lon, MARGEN_M) ||
            normal(g.nombre).let { it.isNotEmpty() && it == normal(d.clienteNombre) }
    }

    private fun normal(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").uppercase().replace(Regex("[^A-Z0-9]+"), " ").trim()
}
