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

    /** [omitir]: por qué no se avisa, o null si se avisa. */
    data class Decision(val omitir: String? = null, val clienteAjeno: String? = null)

    /** La web ubica al cliente en el centro de su geocerca, que en un polígono irregular puede quedar algo afuera. */
    private const val MARGEN_M = 30.0

    fun decidir(dentro: List<Geocerca>, despacho: Despacho?, avance: Map<String, AvanceDestino>): Decision {
        if (dentro.any { it.tipo == TipoGeocerca.BASE }) return Decision("en la base")
        if (despacho == null) return Decision("sin despacho en curso")
        if (CalculoDespacho.resumen(despacho, avance).pendientes <= 0) return Decision("despacho terminado")

        val clientes = dentro.filter { it.tipo == TipoGeocerca.CLIENTE }
        if (clientes.isEmpty()) return Decision()
        if (clientes.any { g -> despacho.destinos.any { esDe(g, it) } }) return Decision("en un cliente del despacho")
        // Sin ubicación en la web no hay con qué comparar: vale la llegada que registró el chofer
        val estados = CalculoDespacho.estados(despacho, avance)
        if (despacho.destinos.any { !it.tieneCoordenadas && estados[it.id] == EstadoDestino.LLEGADA_REGISTRADA })
            return Decision("atendiendo a un cliente sin ubicación")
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
