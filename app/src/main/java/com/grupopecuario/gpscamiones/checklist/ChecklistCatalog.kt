package com.grupopecuario.gpscamiones.checklist

enum class Criticality { ALTA, MEDIA, BAJA }
enum class Answer { YES, NO, NA }
data class Item(val number: Int, val name: String, val criterion: String, val criticality: Criticality)
data class Section(val name: String, val items: List<Item>)
/** Snapshot version 1, transcribed from approved-for-review specification pages 6–8.
 * Not a production approval of the catalog. */
object ChecklistCatalog {
    const val VERSION = 1
    private fun i(no: Int, name: String, criterion: String, c: Criticality) = Item(no, name, criterion, c)
    private val A = Criticality.ALTA
    private val M = Criticality.MEDIA
    private val B = Criticality.BAJA
    val sections = listOf(
        Section("Tarjeta y niveles", listOf(
            i(1,"Tarjeta REDCOL","Tarjeta asignada disponible, legible y habilitada para abastecer la unidad.",B),
            i(2,"Nivel de aceite del motor","Nivel entre las marcas del fabricante, medido según el manual. Sin fugas visibles.",A),
            i(3,"Nivel de hidrolina","Nivel del fluido de dirección dentro del rango del fabricante. Sin fugas ni alertas.",A),
            i(4,"Nivel de combustible","Combustible suficiente para la ruta y la reserva definida por Distribución. Sin alerta de nivel bajo.",M),
            i(5,"Nivel de refrigerante","Con el motor frío, nivel visible entre las marcas del depósito y sin fugas. No abrir en caliente.",A),
            i(6,"Líquido de freno","Nivel dentro del rango del depósito, sin fugas ni alerta de frenos. No sustituye la prueba funcional.",A)
        )),
        Section("Neumáticos, arranque y luces", listOf(
            i(7,"Estado de neumáticos","Presión según especificación de la unidad. Sin cortes profundos, bultos, lonas visibles ni desgaste hasta el testigo.",A),
            i(8,"Sistema de arranque","Motor arranca normalmente, se mantiene estable y no presenta ruidos ni alertas de falla.",M),
            i(9,"Sistema de luces","Funcionan luces altas, bajas, posición, freno, giro, emergencia, retroceso y placa. Lentes limpios y firmes.",A)
        )),
        Section("Cabina y seguridad del conductor", listOf(
            i(10,"Cinturón de seguridad","Banda sin cortes. La hebilla traba y libera, y el mecanismo de retención funciona.",A),
            i(11,"Espejos laterales y retrovisores","Espejos completos, limpios, firmes y ajustados al conductor, sin daños que limiten la visión.",A),
            i(12,"Claxon operativo","Al accionar el claxon se escucha una señal clara y continua, sin interrupciones.",A),
            i(22,"Condición de la cabina (chapas, timón, palanca de cambios, etc.)","Puertas y chapas aseguran el cierre. Timón y palanca sin trabas ni holguras anormales.",A)
        )),
        Section("Herramientas y equipos de emergencia", listOf(
            i(13,"Llave de ruedas","Llave disponible, compatible con las tuercas de la unidad, sin fisuras ni deformación.",M),
            i(14,"Conos de seguridad","Cantidad según dotación de la unidad. Conos estables, visibles y con bandas reflectantes íntegras.",M),
            i(15,"Botiquín de emergencia","Botiquín accesible y completo según inventario. Insumos íntegros y dentro de su vigencia.",M),
            i(17,"Gata hidráulica","Gata de capacidad adecuada según la ficha del vehículo, sin fugas, deformaciones ni piezas faltantes.",M),
            i(18,"Extintor contra incendios","Extintor sujeto y accesible, con mantenimiento vigente, precinto intacto y presión en rango si lleva manómetro.",A),
            i(19,"Caja de herramientas","Herramientas completas según inventario, en buen estado y dentro de una caja cerrada y asegurada.",M)
        )),
        Section("Carga, orden y refrigeración", listOf(
            i(16,"Cantidad de candados al salir","Registrar la cantidad real de candados presentes al iniciar la jornada; no se compara con una dotación predeterminada.",M),
            i(20,"Camión limpio y ordenado","Sin residuos, derrames ni objetos sueltos. Piso y zona de pedales despejados.",M),
            i(21,"Carreta asignada","Carreta de reparto asignada presente, con ruedas y estructura íntegras, asegurada para el traslado.",M),
            i(23,"Estado del furgón","Puertas, bisagras y cierres firmes. Interior limpio, sin filtraciones, daños ni olores que afecten la carga.",A),
            i(24,"Estado del sistema de refrigeración","Equipo sin alarmas. Temperatura de precarga dentro del rango definido por Calidad para el producto. Anotar lectura y rango en °C.",A)
        ))
    )
    val items = sections.flatMap { it.items }
}
data class Response(val answer: Answer? = null, val observation: String = "", val risk: Boolean = false,
                    val photos: List<String> = emptyList(), val reading: String = "", val noAlarm: Boolean = false,
                    val reasons: List<String> = emptyList(),
                    /** Solo refrigeración: si quien inspecciona declara que el camión tiene equipo de frío. */
                    val equipment: Boolean? = null)
data class Policy(val supervisor: String? = null, val refrigeration: Boolean? = null, val padlocks: Int? = null,
                  val minTemp: Double? = null, val maxTemp: Double? = null, val evidenceRequired: Set<Int> = emptySet())
enum class Advisory { BLOCKED, REVIEW_REQUIRED, PENDING }
object ChecklistRules {
    const val EQUIPO_NO_FUNCIONA = "Equipo no funciona"
    /** Números del catálogo (no los que se ven en pantalla): niveles de aceite, hidrolina, refrigerante y freno, arranque, claxon, candados, gata y refrigeración. */
    private val SIN_FOTO = setOf(2, 3, 5, 6, 8, 12, 16, 17, 24)
    /** Definido por Distribución. Una falla siempre lleva foto como evidencia. */
    fun fotoObligatoria(item: Item, answer: Answer?): Boolean =
        answer != Answer.NA && (answer == Answer.NO || item.number !in SIN_FOTO)
    fun advisory(answers: Map<Int, Response>): Advisory = when {
        ChecklistCatalog.items.any { val r = answers[it.number]; r?.risk == true || (r?.answer == Answer.NO && it.criticality == Criticality.ALTA) } -> Advisory.BLOCKED
        answers.values.any { it.answer == Answer.NO } -> Advisory.REVIEW_REQUIRED
        else -> Advisory.PENDING
    }
    fun problems(item: Item, r: Response, policy: Policy, quantity: Int?): List<String> = buildList {
        if (r.answer == null && item.number != 16 && !(item.number == 24 && policy.refrigeration == null)) add("Selecciona una respuesta.")
        if (r.answer == Answer.NA && !(item.number == 24 && policy.refrigeration != true)) add("N/A no está autorizado.")
        if ((r.answer == Answer.NO || r.risk) && r.reasons.none { it.isNotBlank() }) add("Selecciona al menos un motivo.")
        if ((r.answer == Answer.NO || r.risk) && (r.observation.isBlank() || r.reasons.any { it.equals(r.observation.trim(),ignoreCase=true) })) add("Describe el problema sin repetir el motivo.")
        if (r.risk && r.answer != Answer.NO) add("Un riesgo inmediato requiere marcar No.")
        if (r.answer == Answer.NO && item.number in policy.evidenceRequired && r.photos.isEmpty()) add("Adjunta evidencia.")
        if (item.number == 16 && (quantity == null || quantity < 0)) add("Registra la cantidad de candados al salir.")
        if (item.number == 24) {
            if (policy.refrigeration == null) add("Indica si el camión tiene equipo de frío.")
            if (policy.refrigeration == false && r.answer != Answer.NA) add("Sin equipo: corresponde N/A.")
            if (policy.refrigeration == true) {
                val reading = r.reading.replace(',', '.').toDoubleOrNull()
                val minimum = policy.minTemp
                val maximum = policy.maxTemp
                // Un equipo que no funciona puede no mostrar temperatura.
                val stopped = r.answer == Answer.NO && EQUIPO_NO_FUNCIONA in r.reasons
                if (!stopped && (reading == null || !reading.isFinite())) add("Registra la lectura de temperatura.")
                // Sin rango definido se registra la lectura y la evalúa el supervisor.
                if (minimum != null && maximum != null && !(minimum <= maximum)) add("El rango de temperatura no es válido.")
                if (r.answer == Answer.YES && !r.noAlarm) add("Indica cómo está el equipo.")
                if (r.answer == Answer.YES && reading != null && minimum != null && maximum != null && reading !in minimum..maximum) add("Temperatura fuera de rango: márcala como falla.")
            }
        }
    }
}
