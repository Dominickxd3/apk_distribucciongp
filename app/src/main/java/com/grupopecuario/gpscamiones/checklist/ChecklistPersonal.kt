package com.grupopecuario.gpscamiones.checklist

/** Persona que realiza la inspección. Se guarda una copia, para que el registro no cambie si luego cambia de cargo. */
data class Inspector(val dni: String, val nombres: String, val apellidos: String, val cargo: String, val area: String) {
    val nombreCompleto get() = "$nombres $apellidos".trim()
    fun resumen() = "$nombreCompleto · DNI $dni · $cargo · $area"
}

object ChecklistPersonal {
    const val LARGO_DNI = 8
    fun limpiar(texto: String) = texto.filter { it in '0'..'9' }.take(LARGO_DNI)
    /** Única área que puede hacer el checklist. El servidor también debe aplicar este filtro. */
    const val AREA_AUTORIZADA = "COM DISTRIBUCION - 2020"
    private fun normalizar(texto: String) = java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ").trim().uppercase(java.util.Locale.ROOT)
    fun autorizado(persona: Inspector) = normalizar(persona.area) == AREA_AUTORIZADA
    /** Personas ficticias del piloto. En producción responde el servidor: ver ChecklistPersonalClient. */
    fun buscar(dni: String, personas: List<Inspector> = PersonalDemostracion.personas): Inspector? =
        dni.takeIf { it.length == LARGO_DNI }?.let { buscado -> personas.firstOrNull { it.dni == buscado && autorizado(it) } }
}
