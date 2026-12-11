package com.grupopecuario.gpscamiones.operacion

/**
 * Limpia el recorrido que se DIBUJA en el mapa. No modifica ni borra posiciones de SQLite:
 * la web sigue recibiendo todas las lecturas originales.
 *
 * Con el vehículo quieto (sobre todo bajo techo) el GPS da lecturas que saltan 10–60 m
 * alrededor del punto real; unirlas todas dibuja una "estrella". Reglas:
 *  1. Se descartan lecturas imprecisas (peor que [precisionMaximaM]) y saltos imposibles
 *     para un camión (más de [velocidadMaximaMs]).
 *  2. Lecturas con movimiento informado por el GPS (≥ [velocidadMovimientoMs]) se dibujan
 *     si se alejaron al menos [desplazamientoMinimoM] del último punto.
 *  3. Lecturas sin movimiento (o sin velocidad) se agrupan: se dibuja solo el centro del
 *     grupo. Para empezar un tramo nuevo sin velocidad informada, hacen falta dos lecturas
 *     seguidas a más de [salidaGrupoM] del centro.
 *  4. Se eliminan "picos": ir a un punto lejano y volver de inmediato al de antes.
 */
object FiltroRecorrido {

    data class Punto(
        val latitud: Double,
        val longitud: Double,
        val precisionM: Float,
        val fechaMs: Long,
        val velocidadMs: Float?
    )

    const val precisionMaximaM = 35f
    const val desplazamientoMinimoM = 10.0
    const val velocidadMovimientoMs = 1.5f
    const val salidaGrupoM = 100.0
    const val velocidadMaximaMs = 45.0 // ≈ 160 km/h

    fun limpiar(puntos: List<Punto>): List<Punto> {
        val ordenados = puntos
            .filter { it.precisionM in 0f..precisionMaximaM }
            .sortedBy { it.fechaMs }
        if (ordenados.isEmpty()) return emptyList()

        val resultado = ArrayList<Punto>(ordenados.size)
        var grupo: Grupo? = null
        var candidato: Punto? = null

        for (p in ordenados) {
            val ultimo = resultado.lastOrNull()
            if (ultimo != null) {
                val segundos = (p.fechaMs - ultimo.fechaMs) / 1000.0
                if (segundos > 0 && distancia(ultimo, p) / segundos > velocidadMaximaMs) continue
            }
            val enMovimiento = p.velocidadMs != null && p.velocidadMs >= velocidadMovimientoMs

            if (enMovimiento) {
                grupo = null; candidato = null
                if (ultimo == null || distancia(ultimo, p) >= desplazamientoMinimoM) resultado += p
                continue
            }

            val g = grupo
            if (g == null) {
                grupo = Grupo(p)
                if (ultimo == null || distancia(ultimo, p) >= desplazamientoMinimoM) resultado += p
                else grupo = Grupo(ultimo)
                continue
            }
            if (distancia(g.centro(p), p) <= salidaGrupoM) {
                candidato = null
                g.agregar(p)
                resultado[resultado.size - 1] = g.centro(resultado.last())
            } else {
                val c = candidato
                if (c != null && distancia(g.centro(c), p) > salidaGrupoM) {
                    // Dos lecturas seguidas fuera del grupo: el vehículo se movió
                    resultado += c
                    resultado += p
                    grupo = Grupo(p); candidato = null
                } else {
                    candidato = p
                }
            }
        }
        return quitarPicos(resultado)
    }

    private class Grupo(primero: Punto) {
        private var sumaLat = primero.latitud
        private var sumaLon = primero.longitud
        private var n = 1
        fun agregar(p: Punto) { sumaLat += p.latitud; sumaLon += p.longitud; n++ }
        fun centro(plantilla: Punto) = plantilla.copy(latitud = sumaLat / n, longitud = sumaLon / n)
    }

    /** A → B → C donde C vuelve cerca de A y B quedó lejos: B es ruido. */
    private fun quitarPicos(puntos: List<Punto>): List<Punto> {
        if (puntos.size < 3) return puntos
        val r = puntos.toMutableList()
        var i = 1
        while (i < r.size - 1) {
            val a = r[i - 1]; val b = r[i]; val c = r[i + 1]
            val ac = distancia(a, c)
            val ab = distancia(a, b)
            val tolerancia = maxOf(20.0, (a.precisionM + c.precisionM).toDouble())
            if (ac < tolerancia && ab > ac * 2) {
                r.removeAt(i)
                if (i > 1) i--
            } else {
                i++
            }
        }
        return r
    }

    private fun distancia(a: Punto, b: Punto) = Geo.distanciaMetros(a.latitud, a.longitud, b.latitud, b.longitud)
}
