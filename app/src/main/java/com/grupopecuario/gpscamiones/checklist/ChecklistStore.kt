package com.grupopecuario.gpscamiones.checklist

import android.content.Context
import android.util.AtomicFile
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class ChecklistIdentity(val userId: String, val name: String, val deviceId: String,
                             val unitId: Int, val plate: String, val date: String,
                             /** 1 = el primero del día; 2 o más si otro conductor revisa el mismo camión. */
                             val numero: Int = 1) {
    val key = (listOf(userId, deviceId, unitId.toString(), plate, date) + listOfNotNull(numero.takeIf { it > 1 }?.toString())).joinToString("|")
    /** Misma cuenta, celular y camión que [actual], en la jornada de hoy o la de ayer. */
    fun sigueVigente(actual: ChecklistIdentity): Boolean =
        copy(date = actual.date, numero = actual.numero).key == actual.key && ChecklistJornada.vigente(date, actual.date)
}
/** La inspección conserva el día en que empezó, aunque se cierre pasada la medianoche. */
object ChecklistJornada {
    fun ayer(hoy: String): String = LocalDate.parse(hoy).minusDays(1).toString()
    fun vigente(fecha: String, hoy: String): Boolean = fecha == hoy || fecha == ayer(hoy)
}
/** Por qué se hace otro checklist del mismo camión el mismo día. */
enum class MotivoNuevo(val texto: String) {
    CONDUCTOR("Cambio de conductor"), RETORNO("Retorno del vehículo"), DNI("DNI equivocado");
    /** Solo se equivocaron de persona: la revisión sirve y falta identificarse y firmar de nuevo. */
    val conservaRespuestas get() = this == DNI
}
data class AuditEntry(val at:Long,val actorId:String,val actorName:String,val deviceId:String,
                      val action:String,val field:String,val before:String,val after:String)

data class Draft(val id: String = UUID.randomUUID().toString(), val startedAt: Long = System.currentTimeMillis(),
                 val departure: String = "", val padlocks: String = "", val notes: String = "",
                 val answers: Map<Int, Response> = emptyMap(), val signature: List<List<Pair<Float, Float>>> = emptyList(), val completedAt: Long? = null, val audit:List<AuditEntry> = emptyList(),
                 val inspector: Inspector? = null, val motivo: String = "")

/** Separate private files; no mutation or migration of existing GPS SQLite. */
class ChecklistStore(private val context: Context) {
    companion object {
        fun carpeta(context: Context): File = File(context.filesDir,"checklists").apply { mkdirs() }
        fun archivo(context: Context, identity: ChecklistIdentity): File {
            val key = MessageDigest.getInstance("SHA-256").digest(identity.key.toByteArray()).joinToString("") { "%02x".format(it) }
            return File(carpeta(context),"$key.json")
        }
        fun identity(context: Context): ChecklistIdentity? {
            if (com.grupopecuario.gpscamiones.BuildConfig.DEBUG &&
                context.packageName == "com.grupopecuario.gpscamiones.piloto") {
                return ChecklistIdentity(
                    "PILOTO-DEMO", "Conductor de prueba",
                    "DISPOSITIVO-DEMO", 1, "DEMO-001",
                    LocalDate.now(ZoneId.of("America/Lima")).toString()
                )
            }
            val s = AuthManager.getInstance(context).getCurrentSession()
            val c = ConfigManager.getInstance(context)
            val cfg = OperacionRepository.getInstance(context).actual()
            val v = cfg.vehiculo ?: return null
            if (!s.isAuthenticated || s.isLocalSession || !cfg.asignado || v.providerUnitId <= 0 || v.placa.isBlank()) return null
            return ChecklistIdentity(s.userId.ifBlank { s.username }, s.displayName.ifBlank { s.username },
                c.androidId, v.providerUnitId, v.placa, LocalDate.now(ZoneId.of("America/Lima")).toString())
        }
    }
    private fun file(identity: ChecklistIdentity) = AtomicFile(archivo(context, identity))
    /** El checklist más reciente de ese día. */
    fun ultimo(identity: ChecklistIdentity): ChecklistIdentity {
        var actual = identity.copy(numero = 1)
        while (archivo(context, actual.copy(numero = actual.numero + 1)).exists()) actual = actual.copy(numero = actual.numero + 1)
        return actual
    }
    /** Empieza otro checklist del día. El cerrado no se toca: conserva su archivo, sus fotos y su envío. */
    fun otro(cerrado: ChecklistIdentity, motivo: MotivoNuevo): ChecklistIdentity {
        val previo = checkNotNull(read(cerrado))
        check(previo.completedAt != null && ultimo(cerrado) == cerrado) { "Primero cierra el checklist actual." }
        val nuevo = cerrado.copy(numero = cerrado.numero + 1)
        val base = Draft(motivo = motivo.texto, notes = "Checklist ${nuevo.numero} del día. Motivo: ${motivo.texto.lowercase()}.")
        val draft = if (!motivo.conservaRespuestas) base else base.copy(departure = previo.departure, padlocks = previo.padlocks,
            // Copias propias: borrar una foto aquí no puede afectar al registro cerrado.
            answers = previo.answers.mapValues { (_, r) ->
                r.copy(photos = r.photos.map(::File).filter { it.isFile }.map { it.copyTo(photoFile(base)).absolutePath })
            })
        save(nuevo, draft)
        return nuevo
    }
    /** Descarta un checklist adicional abierto por error, si todavía nadie se identificó en él. */
    fun descartar(identity: ChecklistIdentity) {
        val draft = checkNotNull(read(identity))
        check(identity.numero > 1 && draft.completedAt == null && draft.inspector == null) { "Este registro no se puede descartar." }
        file(identity).delete()
        File(context.filesDir, "evidencias/checklist/${draft.id}").deleteRecursively()
    }
    /** Inspección empezada ayer y sin cerrar, mientras no haya otra de hoy. */
    fun sinTerminarDeAyer(hoy: ChecklistIdentity): ChecklistIdentity? {
        if (archivo(context, hoy).exists()) return null
        return ultimo(hoy.copy(date = ChecklistJornada.ayer(hoy.date)))
            .takeIf { ayer -> runCatching { read(ayer) }.getOrNull()?.let { it.completedAt == null } == true }
    }
    fun read(identity: ChecklistIdentity): Draft? {
        val f = file(identity)
        if (!f.baseFile.exists() && !File(f.baseFile.path + ".bak").exists()) return null
        val o = JSONObject(f.readFully().toString(Charsets.UTF_8))
        check(o.getInt("catalogVersion") == ChecklistCatalog.VERSION) { "Versión de catálogo distinta; se conserva el borrador." }
        check(o.getString("key") == identity.key)
        val a = o.getJSONObject("answers")
        val answers = a.keys().asSequence().associate { k ->
            val r = a.getJSONObject(k)
            val photos = r.optJSONArray("photos") ?: JSONArray()
            val reasons = r.optJSONArray("reasons") ?: JSONArray()
            k.toInt() to Response(r.optString("answer").takeIf { it.isNotBlank() }?.let { Answer.valueOf(it) },
                r.optString("observation"), r.optBoolean("risk"),
                (0 until photos.length()).map { photos.getString(it) }, r.optString("reading"), r.optBoolean("noAlarm"), (0 until reasons.length()).map{reasons.getString(it)},
                if(r.has("equipment") && !r.isNull("equipment")) r.getBoolean("equipment") else null)
        }
        val ink = o.optJSONArray("signature") ?: JSONArray()
        val history=o.optJSONArray("audit") ?: JSONArray()
        val audit=(0 until history.length()).map { idx ->
            val e=history.getJSONObject(idx)
            AuditEntry(e.getLong("at"),e.getString("actorId"),e.getString("actorName"),e.getString("deviceId"),
                e.getString("action"),e.getString("field"),e.getString("before"),e.getString("after"))
        }
        return Draft(o.getString("id"),o.getLong("startedAt"),o.optString("departure"),o.optString("padlocks"),
            o.optString("notes"), answers, (0 until ink.length()).map { idx ->
                val line = ink.getJSONArray(idx); (0 until line.length()).map { j ->
                    val point = line.getJSONArray(j); point.getDouble(0).toFloat() to point.getDouble(1).toFloat()
                }
            }, o.optLong("completedAt",0).takeIf { it>0 },audit,
            o.optJSONObject("inspector")?.let { Inspector(it.getString("dni"),it.getString("nombres"),it.getString("apellidos"),it.getString("cargo"),it.getString("area")) }, o.optString("motivo"))
    }
    private fun snapshot(r:Response?):String {
        if(r==null)return ""
        return listOfNotNull(
            r.answer?.let{"Respuesta: ${it.name}"},
            r.equipment?.let{if(it)"Tiene equipo de frío" else "No tiene equipo de frío"},
            r.reasons.takeIf{it.isNotEmpty()}?.let{"Motivos: "+it.joinToString(" · ")},
            r.observation.takeIf{it.isNotBlank()}?.let{"Detalle: $it"},
            if(r.risk)"Riesgo inmediato" else null,
            r.photos.takeIf{it.isNotEmpty()}?.let{"Fotografías: "+it.joinToString(", "){path->File(path).name}},
            r.reading.takeIf{it.isNotBlank()}?.let{"Lectura: $it"},
            if(r.noAlarm)"Equipo sin alarmas" else null
        ).joinToString("\n")
    }
    @Synchronized fun save(identity: ChecklistIdentity, draft: Draft): Draft {
        val actor=checkNotNull(Companion.identity(context)) { "La sesión ya no está disponible." }
        check(identity.sigueVigente(actor)) { "La cuenta, unidad o jornada cambió. Vuelve a Inicio." }
        val prior=read(identity)
        check(prior?.completedAt==null) { "La inspección está cerrada. No puede editarse." }
        check(prior==null || prior.id==draft.id) { "El registro cambió." }
        val events=mutableListOf<AuditEntry>()
        val now=System.currentTimeMillis()
        fun record(action:String,field:String,before:String,after:String) {
            events.add(AuditEntry(now,actor.userId,actor.name,actor.deviceId,action,field,before,after))
        }
        fun compare(field:String,before:String,after:String) { if(before!=after)record("Modificación",field,before,after) }
        if(prior==null) record("Creación","Inspección","",listOf(draft.id,draft.motivo).filter{it.isNotBlank()}.joinToString(" · "))
        else if(prior.audit.isEmpty()) record("Inicio de auditoría","Registro previo","","Historial disponible desde esta actualización.")
        compare("Persona que inspecciona",prior?.inspector?.resumen().orEmpty(),draft.inspector?.resumen().orEmpty())
        compare("Hora prevista",prior?.departure.orEmpty(),draft.departure)
        compare("Candados al salir",prior?.padlocks.orEmpty(),draft.padlocks)
        compare("Observaciones generales",prior?.notes.orEmpty(),draft.notes)
        (prior?.answers.orEmpty().keys+draft.answers.keys).sorted().forEach { number ->
            val item=ChecklistCatalog.items.firstOrNull{it.number==number}
            compare(item?.name ?: "Control $number",snapshot(prior?.answers?.get(number)),snapshot(draft.answers[number]))
        }
        if(prior?.signature.orEmpty()!=draft.signature) record("Modificación","Firma",
            if(prior?.signature.isNullOrEmpty())"Sin firma" else "Firma registrada",
            if(draft.signature.isEmpty())"Sin firma" else "Firma registrada o modificada")
        if(draft.completedAt!=null) record("Cierre de inspección","Estado","Borrador","Cerrado localmente")
        val saved=draft.copy(audit=prior?.audit.orEmpty()+events)
        val history=JSONArray(saved.audit.map { e -> JSONObject().put("at",e.at).put("actorId",e.actorId)
            .put("actorName",e.actorName).put("deviceId",e.deviceId).put("action",e.action)
            .put("field",e.field).put("before",e.before).put("after",e.after) })
        val a = JSONObject()
        draft.answers.forEach { (id,r) -> a.put(id.toString(), JSONObject().put("answer",r.answer?.name ?: "")
            .put("observation",r.observation).put("risk",r.risk).put("photos",JSONArray(r.photos))
            .put("reading",r.reading).put("noAlarm",r.noAlarm).put("reasons",JSONArray(r.reasons))
            .put("equipment",r.equipment ?: JSONObject.NULL)) }
        val catalog = JSONArray()
        ChecklistCatalog.sections.forEach { s -> s.items.forEach { i -> catalog.put(JSONObject().put("number",i.number)
            .put("section",s.name).put("name",i.name).put("criterion",i.criterion).put("criticality",i.criticality.name)) } }
        val ink = JSONArray(draft.signature.map { line -> JSONArray(line.map { point -> JSONArray(listOf(point.first.toDouble(),point.second.toDouble())) }) })
        val payload = JSONObject().put("id",draft.id).put("key",identity.key).put("startedAt",draft.startedAt)
            .put("plate",identity.plate).put("unitId",identity.unitId).put("userId",identity.userId)
            .put("operationalDate",identity.date).put("numeroDelDia",identity.numero).put("motivo",draft.motivo).put("catalogVersion",ChecklistCatalog.VERSION)
            .put("catalog",catalog).put("departure",draft.departure).put("padlocks",draft.padlocks)
            .put("notes",draft.notes).put("inspector",draft.inspector?.let { JSONObject().put("dni",it.dni).put("nombres",it.nombres)
                .put("apellidos",it.apellidos).put("cargo",it.cargo).put("area",it.area) } ?: JSONObject.NULL).put("answers",a).put("signature",ink)
            .put("inspectionStatus",if(draft.completedAt!=null)"COMPLETED_LOCAL" else "DRAFT")
            .put("completedAt",draft.completedAt ?: JSONObject.NULL).put("releaseStatus","PENDING").put("audit",history)
        val f = file(identity); val out = f.startWrite()
        try { out.write(payload.toString().toByteArray(Charsets.UTF_8)); f.finishWrite(out) }
        catch (e: Exception) { f.failWrite(out); throw e }
        return saved
    }
    fun photoFile(draft: Draft): File = File(context.filesDir, "evidencias/checklist/${draft.id}").apply { mkdirs() }
        .let { File(it, "${UUID.randomUUID()}.jpg") }
}
