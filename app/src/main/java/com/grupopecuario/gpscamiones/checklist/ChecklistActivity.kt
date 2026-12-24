package com.grupopecuario.gpscamiones.checklist

import androidx.compose.foundation.layout.PaddingValues
import android.widget.Toast
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.app.TimePickerDialog
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.painterResource
import com.grupopecuario.gpscamiones.R
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import com.grupopecuario.gpscamiones.ui.ds.*
import java.io.File
import java.util.concurrent.Executors

class ChecklistActivity : AppCompatActivity() {
    companion object {
        const val MAX_PHOTOS = 4
        fun abrir(context: Context) = context.startActivity(Intent(context, ChecklistActivity::class.java))
    }
    private val store by lazy { ChecklistStore(this) }
    private var identity by mutableStateOf<ChecklistIdentity?>(null)
    private var draft by mutableStateOf(Draft())
    private var error by mutableStateOf<String?>(null)
    private var page by mutableStateOf(0)
    private var reviewFromSummary by mutableStateOf(false)

    private fun navigateBack() { if(draft.completedAt!=null) { finish(); return }
        validationMessage = null

        if (reviewFromSummary) {
            reviewFromSummary = false
            page = 7
            return
        }

        when (page) {
            0 -> finish()
            1, 2 -> page = 0
            else -> page--
        }
    }
    private var validationMessage by mutableStateOf<String?>(null)
    private var validationEvent by mutableStateOf(0)
    private var successNotice by mutableStateOf(false)
    private var finishedNotice by mutableStateOf(false)
    private var showAudit by mutableStateOf(false)
    private var showCloseConfirm by mutableStateOf(false)
    private var showAnother by mutableStateOf(false)
    /** Solo sobre el último de hoy: uno de ayer se cierra y el de hoy se abre desde Inicio. */
    private fun canStartAnother(id:ChecklistIdentity):Boolean = id.date==ChecklistStore.identity(this)?.date
    private fun startAnother(reason:MotivoNuevo) {
        val closed=identity ?: return
        showAnother=false
        try { val next=store.otro(closed,reason);page=0;reviewFromSummary=false;load(next) }
        catch(e:Exception) { Toast.makeText(this,"No se pudo empezar otro checklist. El anterior sigue guardado.",Toast.LENGTH_LONG).show() }
    }
    private fun discardAnother() {
        val current=identity ?: return
        try { store.descartar(current);page=0;load(store.ultimo(current)) }
        catch(e:Exception) { notifyValidation("No se pudo volver al checklist anterior.") }
    }
    private fun notifySuccess(message:String) {
        successNotice=true
        validationMessage=message
        validationEvent++
    }
    private fun notifyValidation(message:String) {
        successNotice=false
        validationMessage=message
        validationEvent++
    }
    private fun selectDepartureTime() {
        val now=LocalTime.now(ZoneId.of("America/Lima"))
        val previous=runCatching { LocalTime.parse(draft.departure) }.getOrNull() ?: now
        TimePickerDialog(this,{ _,hour,minute ->
            val time=String.format(Locale.ROOT,"%02d:%02d",hour,minute)
            if(time!=draft.departure) change(draft.copy(departure=time,signature=emptyList()))
        },previous.hour,previous.minute,true).show()
    }
    private var loadFailed by mutableStateOf(false)
    /** Inspección de ayer sin cerrar: se pregunta antes de abrir la de hoy. */
    private var unfinished by mutableStateOf<ChecklistIdentity?>(null)
    private var pendingPhoto: Pair<Int, File>? = null
    // No administrative policy is fabricated; the authenticated endpoint supplies it.
    private var policy by mutableStateOf(Policy())
    private val io = Executors.newSingleThreadExecutor()
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val pending = pendingPhoto
        pendingPhoto = null
        if (pending != null) {
            val (number, file) = pending
            if (ok && file.isFile && file.length() > 0) {
                val r = draft.answers[number] ?: Response()
                change(draft.copy(answers = draft.answers + (number to r.copy(photos = r.photos + file.absolutePath)),signature=emptyList()))
                if(!io.isShutdown) io.execute { if(ChecklistFotos.reducir(file)) runOnUiThread { photoVersion++ } }
            } else file.delete()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBack()
                }
            }
        )
        val today = ChecklistStore.identity(this)
        val savedDate = savedInstanceState?.getString("date")
        val savedNumber = savedInstanceState?.getInt("numero",1) ?: 1
        identity = today?.let { t -> savedDate?.let { t.copy(date=it,numero=savedNumber) }?.takeIf { it.sigueVigente(t) } ?: store.ultimo(t) }
        if(savedDate==null) unfinished = today?.let { store.sinTerminarDeAyer(it) }
        // Explicit fictitious configuration only in the disconnected pilot.
        if(packageName.endsWith(".piloto")) policy=Policy(supervisor="Supervisor de prueba")
        identity?.let(::load)
        page = savedInstanceState?.getInt("page") ?: 0
        reviewFromSummary = savedInstanceState?.getBoolean("reviewFromSummary") ?: false
        savedInstanceState?.getString("photoPath")?.let { path ->
            pendingPhoto = savedInstanceState.getInt("photoItem") to File(path)
        }
        identity?.takeUnless { packageName.endsWith(".piloto") }?.let { id ->
            io.execute {
                val result=runCatching{ChecklistPolicyClient(this).fetch(id)}.getOrNull()
                runOnUiThread { if(!isFinishing && result!=null) policy=result }
            }
        }
        setContentView(ComposeView(this).apply { setContent { GpTheme { Screen() } } })
    }
    private fun load(id: ChecklistIdentity) {
        identity = id
        try {
                draft=store.read(id) ?: Draft()
                val migrated=draft.answers.mapValues { (number,response) ->
                    val item=ChecklistCatalog.items.firstOrNull { it.number==number }
                    if(response.answer!=Answer.NO || response.reasons.isNotEmpty() || item==null) response
                    else {
                        val legacy=quick(item).reasons.firstOrNull { response.observation==it || response.observation.startsWith("$it:") }
                        if(legacy==null) response
                        else response.copy(reasons=listOf(legacy),observation=response.observation.removePrefix(legacy).trimStart(':',' '))
                    }
                }
                if(draft.completedAt==null && migrated!=draft.answers) {
                    val revised=draft.copy(answers=migrated,signature=emptyList())
                    draft=store.save(id,revised)
                }
                // A previously finalized record remains immutable, including legacy records.
        } catch (e: Exception) {
            loadFailed = true
            error = "No fue posible abrir el borrador. Se conservó el archivo original."
        }
    }
    override fun onDestroy() { io.shutdownNow(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("page",page)
        if(unfinished==null) identity?.let { outState.putString("date",it.date);outState.putInt("numero",it.numero) }
        outState.putBoolean("reviewFromSummary",reviewFromSummary)
        pendingPhoto?.let { (number,file) -> outState.putInt("photoItem",number); outState.putString("photoPath",file.absolutePath) }
    }
    override fun onResume() {
        super.onResume()
        if (!stillValid()) {
            loadFailed = true
            error = "Cambió la cuenta, el vehículo o la jornada. Vuelve a Inicio."
        }
    }
    private fun stillValid():Boolean {
        val current=ChecklistStore.identity(this)
        return identity?.key==current?.key || (current!=null && identity?.sigueVigente(current)==true)
    }
    private fun change(next: Draft, finalizing:Boolean=false) {
        val id = identity ?: return
        if (loadFailed) return
        if(draft.completedAt!=null) {
            notifyValidation("Registro cerrado. No se permite editar.")
            return
        }
        try {
            val saved=if(finalizing) next else next.copy(completedAt=null)
            draft=store.save(id,saved)
            error = null
            validationMessage=null
        } catch (e: Exception) { error = "No se guardó el cambio; revisa el almacenamiento o la sesión." }
    }
    private fun photo(number: Int) {
        if((draft.answers[number]?.photos?.size ?: 0)>=MAX_PHOTOS) { notifyValidation("Máximo $MAX_PHOTOS fotos por punto. Elimina una para repetirla."); return }
        if (loadFailed || !stillValid()) return
        val file = store.photoFile(draft)
        try {
            pendingPhoto = number to file
            camera.launch(FileProvider.getUriForFile(this, "$packageName.evidencias",file))
        } catch (e: Exception) { error = "No se pudo abrir la cámara."; pendingPhoto = null; file.delete() }
    }
    private var photoVersion by mutableStateOf(0)
    /** Quita la foto del borrador; el cambio queda en el historial. */
    private fun deletePhoto(number:Int,path:String) {
        val response=draft.answers[number] ?: return
        change(draft.copy(answers=draft.answers+(number to response.copy(photos=response.photos-path)),signature=emptyList()))
        if(error==null && draft.completedAt==null) File(path).delete()
    }
    private fun displayNumber(item:Item):Int = ChecklistCatalog.items.indexOfFirst { it.number==item.number }+1
    private fun photoRequired(item:Item):Boolean = ChecklistRules.fotoObligatoria(item,draft.answers[item.number]?.answer)
    private fun checkItem(item:Item):List<String> {
        val r=draft.answers[item.number] ?: Response()
        val validPhotos=r.photos.filter{ChecklistFotos.existe(it)}
        val issues=ChecklistRules.problems(item,r.copy(photos=validPhotos),effectivePolicy(),draft.padlocks.toIntOrNull()).toMutableList()
        if(r.answer!=null && photoRequired(item) && validPhotos.isEmpty())
            { issues.remove("Adjunta evidencia."); issues.add("Toma la foto de este punto.") }
        return issues.distinct()
    }
    private fun firstPendingSection():Int = ChecklistCatalog.sections.indexOfFirst { s -> s.items.any { checkItem(it).isNotEmpty() } }
        .let{if(it<0)ChecklistCatalog.sections.size else it}
    private fun validDeparture():Boolean = Regex("^(?:[01][0-9]|2[0-3]):[0-5][0-9]$").matches(draft.departure)
    private fun goTo(p:Int) {
        validationMessage=null
        val pending=firstPendingSection()
        if(p in 2..7 && p>pending+2) {
            notifyValidation("Completa primero la sección ${pending+1}.")
        } else page=p
    }
    private fun nextPage() {
        validationMessage=null
        when(page) {
            0 -> if(authorizedInspector()==null) notifyValidation("Ingresa tu DNI para identificarte.")
                else if(!validDeparture()) notifyValidation("Selecciona la hora prevista de salida.") else goTo(2)
            1 -> goTo(firstPendingSection()+2)
            in 2..6 -> {
                val item=ChecklistCatalog.sections[page-2].items.firstOrNull { checkItem(it).isNotEmpty() }
                if(item!=null) notifyValidation("Punto ${displayNumber(item)}: ${checkItem(item).first()}")
                else if(reviewFromSummary) { reviewFromSummary=false; page=7 } else goTo(page+1)
            }
            7 -> {
                if(authorizedInspector()==null) { page=0;notifyValidation("Falta identificar a la persona con su DNI.");return }
                if(!validDeparture()) { page=0;notifyValidation("Falta la hora prevista de salida.");return }
                val pending=firstPendingSection()
                if(pending<ChecklistCatalog.sections.size) {
                    page=pending+2
                    notifyValidation("Hay controles pendientes en esta sección.")
                    return
                }
                if(draft.signature.none { line -> line.zipWithNext().any { (a,b) -> a!=b } }) {
                    notifyValidation("Falta la firma de quien inspecciona.")
                    return
                }
                showCloseConfirm=true
            }
        }
    }
    @Composable private fun Screen() {
        val id = identity
        if(id!=null && draft.completedAt!=null && !loadFailed && !finishedNotice) {
            CompletedScreen(id)
            return
        }
        val host=remember { SnackbarHostState() }
        LaunchedEffect(validationEvent,validationMessage) {
            validationMessage?.let {
                host.currentSnackbarData?.dismiss()
                host.showSnackbar(message=it,duration=SnackbarDuration.Short)
            }
        }
        Box(Modifier.fillMaxSize().background(GpColor.Background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            GpTopBar("Checklist Pre-Uso",subtitle = id?.plate, onBack = { navigateBack() })
            if (id == null || loadFailed) {
                Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error ?: "Se requiere una sesión válida y un vehículo asignado.",style = GpType.body)
                    GpButton("Volver a Inicio",{ finish() },fullWidth = true)
                }
                return@Column
            }
            val answered = ChecklistCatalog.items.count { checkItem(it).isEmpty() }
            Column(Modifier.fillMaxWidth().background(GpColor.Surface).padding(16.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                    Text("Puntos validados",Modifier.weight(1f),style = GpType.label)
                    Text("$answered / 24",style = GpType.heading)
                }
                GpProgress(answered / 24f)
                Text(if (error == null) "Guardado local" else "Guardado no confirmado",
                    style = GpType.caption,color = if(error == null) GpColor.MutedForeground else GpColor.Danger)
            }
            val scroll = key(page) { rememberScrollState() }
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                error?.let { Text(it,color = GpColor.Danger,style = GpType.bodySm) }
                when(page) {
                    0 -> Initial(id)
                    1 -> Sections()
                    in 2..6 -> SectionPage(ChecklistCatalog.sections[page-2])
                    else -> Summary()
                }
            }
            Column(Modifier.fillMaxWidth().background(GpColor.Surface).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(page>0) GpButton("Atrás",{navigateBack()},Modifier.weight(1f),variant=GpButtonVariant.Outline)
                    GpButton(if(reviewFromSummary)"Volver al resumen" else when(page){0->"Iniciar revisión";1->"Continuar";6->"Revisar";7->"Finalizar registro";else->"Siguiente"},
                        {nextPage()},modifier=Modifier.weight(1.6f),size=GpButtonSize.Lg)
                }
            }
        }
        SnackbarHost(hostState=host,modifier=Modifier.align(Alignment.BottomCenter).padding(start=14.dp,end=14.dp,bottom=88.dp)) { data ->
                Snackbar(shape=RoundedCornerShape(13.dp),containerColor=Color.White,contentColor=Color(0xFF171717)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Icon(painterResource(if(successNotice)R.drawable.lucide_circle_check else R.drawable.lucide_circle_alert),null,Modifier.size(22.dp),tint=if(successNotice) Color(0xFF16A34A) else Color(0xFF171717))
                        Text(data.visuals.message,Modifier.weight(1f),style=GpType.bodySm,color=Color(0xFF171717),fontWeight=FontWeight.Normal)
                        IconButton(onClick={data.dismiss()},modifier=Modifier.size(32.dp)) {
                            Icon(painterResource(R.drawable.lucide_x),"Cerrar aviso",Modifier.size(18.dp),tint=Color(0xFF71717A))
                        }
                    }
                }
            }
        }
        if(finishedNotice) AlertDialog(
            onDismissRequest={finishedNotice=false;finish()},
            containerColor=GpColor.Surface,
            icon={Icon(painterResource(R.drawable.lucide_circle_check),null,Modifier.size(44.dp),tint=GpColor.Foreground)},
            title={Text("Inspección registrada",style=GpType.title)},
            text={Text("Los 24 controles se guardaron en este celular y se enviarán al servidor apenas haya internet. La autorización de salida sigue pendiente.",style=GpType.bodySm)},
            confirmButton={TextButton(onClick={finishedNotice=false;finish()}){Text("Volver a Mi jornada",color=GpColor.Foreground)}})
        if(showAudit) AuditDialog()
        unfinished?.let { previous -> AlertDialog(onDismissRequest={finish()},containerColor=GpColor.Surface,
            title={Text("Tienes una inspección sin terminar",style=GpType.heading)},
            text={Text("La empezaste ayer y no la cerraste. Si la continúas, quedará registrada con la fecha de ayer.",style=GpType.bodySm)},
            dismissButton={TextButton(onClick={unfinished=null}){Text("Empezar la de hoy")}},
            confirmButton={TextButton(onClick={unfinished=null;load(previous)}){Text("Continuar la de ayer",color=GpColor.Foreground)}}) }
        if(showCloseConfirm) AlertDialog(onDismissRequest={showCloseConfirm=false},containerColor=GpColor.Surface,
            title={Text("¿Cerrar inspección?",style=GpType.heading)},
            text={Text("Se guardará la hora de cierre y la cuenta responsable. No podrás cambiar las respuestas después de confirmar.",style=GpType.bodySm)},
            dismissButton={TextButton(onClick={showCloseConfirm=false}){Text("Seguir revisando")}},
            confirmButton={TextButton(onClick={
                showCloseConfirm=false
                change(draft.copy(completedAt=System.currentTimeMillis()),finalizing=true)
                if(error==null && draft.completedAt!=null) { finishedNotice=true; ChecklistEnvio.enSegundoPlano(this,forzar=true)
                    com.grupopecuario.gpscamiones.operacion.EnvioEnSegundoPlano.programar(this) }
            }) {Text("Confirmar cierre",color=GpColor.Foreground)}})
    }
    @Composable private fun Initial(id: ChecklistIdentity) {
        Text("Antes de salir",style=GpType.title,fontWeight=FontWeight.Medium)
        GpCard {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(48.dp).background(GpColor.Muted,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center) {
                    Icon(painterResource(R.drawable.lucide_truck),null,Modifier.size(26.dp),tint=GpColor.Foreground)
                }
                Column(Modifier.weight(1f)) {
                    Text("Vehículo asignado",style=GpType.caption,color=GpColor.MutedForeground,fontWeight=FontWeight.Normal)
                    Text(id.plate,style=GpType.metric)
                    Text(id.name,style=GpType.bodySm,fontWeight=FontWeight.Normal)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Jornada · ${id.date}"+if(id.numero>1)" · checklist ${id.numero} del día" else "",style=GpType.caption,color=GpColor.MutedForeground)
            if(id.numero>1) {
                Text("Motivo: ${draft.motivo}. El anterior quedó guardado.",style=GpType.caption,color=GpColor.MutedForeground)
                if(draft.inspector==null) {
                    Spacer(Modifier.height(8.dp))
                    GpButton("Volver al anterior",{discardAnother()},variant=GpButtonVariant.Outline,fullWidth=true)
                }
            }
        }

        InspectorCard()

        Text("Hora prevista de salida",style=GpType.label,fontWeight=FontWeight.Medium)
        GpCard(onClick={selectDepartureTime()}) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(GpColor.Muted,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center) {
                    Icon(painterResource(R.drawable.lucide_clock),null,Modifier.size(24.dp),tint=GpColor.Foreground)
                }
                Column(Modifier.weight(1f)) {
                    Text(if(validDeparture())draft.departure else "Seleccionar hora",style=if(validDeparture())GpType.metric else GpType.body,fontWeight=FontWeight.Medium)
                    if(!validDeparture()) Text("Formato 24 horas",style=GpType.caption,color=GpColor.MutedForeground)
                }
                Icon(painterResource(R.drawable.lucide_chevron_right),null,Modifier.size(20.dp),tint=GpColor.MutedForeground)
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.lucide_clipboard_list),null,Modifier.size(19.dp),tint=GpColor.MutedForeground)
            Text("24 controles · Guardado automático",style=GpType.caption,color=GpColor.MutedForeground,fontWeight=FontWeight.Normal)
        }
        if(packageName.endsWith(".piloto"))
            Text("Piloto local",style=GpType.caption,color=GpColor.MutedForeground)
    }
    private fun authorizedInspector():Inspector? = draft.inspector?.takeIf { ChecklistPersonal.autorizado(it) }
    @Composable private fun InspectorCard() {
        var dni by rememberSaveable { mutableStateOf("") }
        var result by remember { mutableStateOf<ResultadoDni?>(null) }
        var attempt by remember { mutableStateOf(0) }
        val person=authorizedInspector()
        val complete=dni.length==ChecklistPersonal.LARGO_DNI
        val focus=LocalFocusManager.current
        LaunchedEffect(dni,attempt) {
            result=null
            if(!complete) return@LaunchedEffect
            // El teclado tapa el resultado, que aparece debajo del campo.
            focus.clearFocus()
            val found=withContext(Dispatchers.IO) { ChecklistPersonalClient(applicationContext).buscar(dni) }
            result=found
            if(found is ResultadoDni.Encontrado && draft.completedAt==null) {
                change(draft.copy(inspector=found.persona,signature=emptyList()));dni=""
            }
        }
        Text("¿Quién realiza la inspección?",style=GpType.label,fontWeight=FontWeight.Medium)
        GpCard {
            if(person==null) {
                Field("DNI",dni,{ value -> dni=ChecklistPersonal.limpiar(value) },number=true)
                val current=result
                Spacer(Modifier.height(6.dp))
                Text(when {
                    !complete -> "Tus datos se completan al escribir los 8 dígitos."
                    current is ResultadoDni.NoAutorizado -> "DNI no autorizado. Solo puede hacerlo el personal activo de ${ChecklistPersonal.AREA_AUTORIZADA}."
                    current is ResultadoDni.Error -> current.mensaje
                    else -> "Buscando tus datos…"
                },style=GpType.caption,color=if(complete && current!=null && current !is ResultadoDni.Encontrado)GpColor.Danger else GpColor.MutedForeground)
                if(complete && current is ResultadoDni.Error) {
                    Spacer(Modifier.height(8.dp))
                    GpButton("Reintentar",{attempt++},variant=GpButtonVariant.Outline,fullWidth=true)
                }
            } else {
                PersonData(person)
                driverNotice(person)?.let {
                    Spacer(Modifier.height(8.dp))
                    GpAlert("No eres el chofer programado",description="$it Si hubo un cambio, puedes continuar.",tone=GpTone.Warning,icon=R.drawable.lucide_triangle_alert)
                }
                Spacer(Modifier.height(8.dp))
                GpButton("Cambiar persona",{change(draft.copy(inspector=null,signature=emptyList()))},variant=GpButtonVariant.Outline,fullWidth=true)
            }
        }
        if(packageName.endsWith(".piloto") && person==null)
            Text("Piloto · Autorizados: 00000001 y 00000002. De otra área: 00000003",style=GpType.caption,color=GpColor.MutedForeground)
    }
    /** Solo compara con el despacho del día del checklist: uno guardado de otro día no sirve. */
    private fun driverNotice(person:Inspector):String? = OperacionRepository.getInstance(this).actual().despacho
        ?.takeIf { it.fecha==java.time.LocalDate.now(java.time.ZoneId.of("America/Lima")).toString() }
        ?.programacion?.avisoPara(person.nombreCompleto)
    @Composable private fun PersonData(person:Inspector) {
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("DNI" to person.dni,"Nombres" to person.nombres,"Apellidos" to person.apellidos,"Cargo" to person.cargo,"Área" to person.area).forEach { (label,value) ->
                Row {
                    Text(label,Modifier.width(92.dp),style=GpType.caption,color=GpColor.MutedForeground)
                    Text(value,Modifier.weight(1f),style=GpType.bodySm)
                }
            }
        }
    }
    @Composable private fun Sections() {
        Text("Secciones de inspección",style = GpType.title)
        ChecklistCatalog.sections.forEachIndexed { index,s ->
            val done = s.items.count { checkItem(it).isEmpty() }
            val allowed=index<=firstPendingSection()
            GpCard(onClick = { goTo(index+2) }) {
                Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).background(GpColor.Muted,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center) {
                        Text("%02d".format(index+1),style=GpType.heading)
                    }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(s.name,style=GpType.subheading)
                        Text(if(allowed)"$done de ${s.items.size} validados" else "Pendiente de sección anterior",style=GpType.caption,color=GpColor.MutedForeground)
                        GpProgress(done.toFloat()/s.items.size)
                    }
                    Text("›",style=GpType.title)
                }
            }
        }
        GpButton("Revisar resumen",{goTo(7)},variant=GpButtonVariant.Outline,fullWidth=true,enabled=firstPendingSection()==ChecklistCatalog.sections.size)
    }
    private data class QuickItem(val title: String,val question: String,val hint: String,val reasons: List<String>)
    private fun quick(item: Item): QuickItem {
        fun q(title:String,question:String,hint:String,vararg reasons:String)=QuickItem(title,question,hint,reasons.toList()+listOf("Otro motivo"))
        return when(item.number) {
            1 -> q("Tarjeta REDCOL","¿Tienes tu tarjeta REDCOL?","Disponible, legible y habilitada.","No está disponible","Tarjeta dañada o inhabilitada")
            2 -> q("Aceite del motor","¿Aceite en nivel correcto y sin fugas?","Revisa nivel según manual y posibles fugas.","Nivel bajo o alto","Fuga visible")
            3 -> q("Hidrolina","¿Hidrolina en nivel correcto y sin fugas?","Revisa nivel, fugas y alertas.","Nivel fuera de rango","Fuga o alerta")
            4 -> q("Combustible","¿Combustible suficiente para la ruta?","Considera la reserva asignada y alertas de nivel.","Combustible insuficiente","Alerta de nivel")
            5 -> q("Refrigerante","¿Refrigerante en nivel correcto y sin fugas?","Revisa con el motor frío; no abras en caliente.","Nivel fuera de rango","Fuga visible")
            6 -> q("Líquido de frenos","¿Líquido de frenos en nivel correcto?","Sin fugas ni alertas; no sustituye la prueba funcional.","Nivel fuera de rango","Fuga o alerta")
            7 -> q("Neumáticos","¿Las llantas están en buen estado?","Revisa presión, desgaste, cortes y deformaciones.","Neumático desgastado","Presión incorrecta","Corte o deformación")
            8 -> q("Arranque","¿El motor arranca sin problemas?","Arranque estable, sin ruidos anormales ni alertas.","No arranca","Ruido o alerta")
            9 -> q("Luces","¿Funcionan todas las luces del camión?","Incluye freno, giro, emergencia, marcha atrás y placa.","Luz no funciona","Lente dañado")
            10 -> q("Cinturón","¿Funciona correctamente el cinturón de seguridad?","Revisa banda, hebilla y retención.","Cinturón dañado","Hebilla o retención no funciona")
            11 -> q("Espejos","¿Los espejos están completos y en buen estado?","Limpios, firmes, ajustados y sin daños.","Espejo dañado o faltante","Espejo suelto")
            12 -> q("Claxon","¿Funciona el claxon?","La señal debe ser clara y continua.","No funciona","Señal irregular")
            13 -> q("Llave de ruedas","¿Llave de ruedas disponible y en buen estado?","Disponible, compatible y sin fisuras.","No está disponible","Herramienta dañada")
            14 -> q("Conos de seguridad","¿Tienes los conos asignados en buen estado?","Cantidad completa, visibles y estables.","Faltan conos","Conos dañados")
            15 -> q("Botiquín","¿El botiquín está completo y vigente?","Accesible, con insumos íntegros y vigentes.","Faltan insumos","Insumos vencidos")
            16 -> q("Candados","¿Cuántos candados tiene el vehículo?","Registra la cantidad real al salir.","Faltan candados","Candado o llave dañados")
            17 -> q("Gata hidráulica","¿Gata hidráulica disponible y en buen estado?","Capacidad adecuada, sin fugas ni daños.","No está disponible","Fuga o daño")
            18 -> q("Extintor","¿El extintor está operativo y vigente?","Sujeto, accesible, precinto intacto y presión en rango si aplica.","Extintor vencido","Presión o precinto incorrectos","No está disponible")
            19 -> q("Caja de herramientas","¿La caja de herramientas está completa y asegurada?","Herramientas según inventario y caja cerrada.","Faltan herramientas","Herramientas o caja dañadas")
            20 -> q("Limpieza","¿El camión está limpio y ordenado?","Sin residuos, derrames ni objetos sueltos.","Suciedad o derrame","Objetos sueltos")
            21 -> q("Carreta","¿La carreta asignada está en buen estado?","Revisa ruedas, estructura y sujeción.","Carreta faltante","Ruedas o estructura dañadas")
            22 -> q("Cabina","¿Funcionan las puertas, el timón y la palanca de cambios?","Chapas seguras, sin trabas ni holguras anormales.","Puerta o chapa dañada","Timón o cambios con falla")
            23 -> q("Furgón","¿El furgón está limpio, cerrado y sin daños?","Revisa puertas, bisagras, filtraciones y olores.","Puertas o cierres dañados","Filtración, suciedad u olor")
            24 -> q("Refrigeración","¿El equipo funciona sin alarmas y a la temperatura requerida?","Registra lectura y verifica el rango de Calidad.","Alarma del equipo","Temperatura fuera de rango",ChecklistRules.EQUIPO_NO_FUNCIONA)
            else -> q(item.name,item.name,item.criterion)
        }
    }
    // Retain existing server-configured evidence and require it for critical or immediate-risk findings.
    /** Dato del servidor si existe; si no, lo que declara quien inspecciona. */
    private fun hasRefrigeration():Boolean? = policy.refrigeration ?: draft.answers[24]?.equipment
    private fun effectivePolicy(): Policy = policy.copy(refrigeration=hasRefrigeration(),evidenceRequired =
        policy.evidenceRequired + ChecklistCatalog.items.filter { it.criticality==Criticality.ALTA || packageName.endsWith(".piloto") }.map { it.number } +
            draft.answers.filterValues { it.risk }.keys)

    private fun hasPhoto(paths:List<String>):Boolean = paths.any { ChecklistFotos.existe(it) }

    @Composable private fun EvidenceImage(path:String,maxSide:Int,modifier:Modifier,fit:ContentScale,description:String) {
        val bitmap by produceState<Bitmap?>(null,path,maxSide,photoVersion) {
            value=withContext(Dispatchers.IO) { ChecklistFotos.abrir(path,maxSide) }
        }
        val image=bitmap
        if(image!=null) Image(image.asImageBitmap(),description,modifier,contentScale=fit)
        else Box(modifier.background(GpColor.Muted),contentAlignment=Alignment.Center) {
            Icon(painterResource(R.drawable.lucide_camera),"Vista previa no disponible",Modifier.size(24.dp),tint=GpColor.MutedForeground)
        }
    }

    @Composable private fun PhotoStrip(paths:List<String>,onAdd:(()->Unit)?=null,onDelete:((String)->Unit)?=null) {
        var viewing by rememberSaveable { mutableStateOf<String?>(null) }
        if(paths.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                paths.distinct().forEachIndexed { index,path ->
                    key(path) {
                        EvidenceImage(path,320,Modifier.size(76.dp).clip(RoundedCornerShape(9.dp))
                            .border(1.dp,GpColor.Border,RoundedCornerShape(9.dp)).clickable{viewing=path},
                            ContentScale.Crop,"Fotografía ${index+1}, tocar para ampliar")
                    }
                }
                if(onAdd!=null && paths.size<MAX_PHOTOS) Column(
                    Modifier.size(76.dp).clip(RoundedCornerShape(9.dp)).border(1.dp,GpColor.BorderStrong,RoundedCornerShape(9.dp))
                        .clickable(onClickLabel="Agregar otra foto",onClick=onAdd),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterVertically)) {
                    Icon(painterResource(R.drawable.lucide_camera),null,Modifier.size(20.dp),tint=GpColor.Foreground)
                    Text("Agregar\nfoto",style=GpType.caption,color=GpColor.Foreground,textAlign=TextAlign.Center)
                }
            }
        }
        viewing?.let { path ->
            AlertDialog(onDismissRequest={viewing=null},containerColor=GpColor.Surface,
                title={Text("Evidencia fotográfica",style=GpType.heading)},
                text={EvidenceImage(path,1600,Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(10.dp)),ContentScale.Fit,"Fotografía de la inspección")},
                confirmButton={TextButton(onClick={viewing=null}){Text("Cerrar",color=GpColor.Foreground)}},
                dismissButton=onDelete?.let { delete -> { TextButton(onClick={viewing=null;delete(path)}){Text("Eliminar foto",color=GpColor.Danger)} } })
        }
    }
    private fun itemIcon(n:Int):Int = when(n) {
        1->R.drawable.lucide_clipboard_list
        2,3->R.drawable.gp_check_oil
        4->R.drawable.gp_check_fuel
        5,24->R.drawable.gp_check_temp
        6->R.drawable.gp_check_brake
        7->R.drawable.gp_check_tire
        8->R.drawable.lucide_settings_2
        9->R.drawable.gp_check_light
        10,15->R.drawable.lucide_shield_check
        11->R.drawable.lucide_eye
        12->R.drawable.lucide_bell
        13,17,19->R.drawable.gp_check_tools
        14->R.drawable.lucide_triangle_alert
        16->R.drawable.lucide_lock
        18->R.drawable.gp_check_extinguisher
        20,21,23->R.drawable.lucide_package
        else->R.drawable.lucide_truck
    }

    @Composable private fun Choice(label:String,selected:Boolean,positive:Boolean,onClick:()->Unit,modifier:Modifier=Modifier) {
        val accent=Color(0xFF9B2525)
        val fill=if(!selected) GpColor.Surface else if(positive) Color(0xFFEAF5EE) else Color(0xFFFDF0F0)
        val ink=if(selected && positive) Color(0xFF15803D) else if(selected)accent else GpColor.Foreground
        OutlinedButton(onClick=onClick,modifier=modifier.heightIn(min=48.dp),shape=RoundedCornerShape(10.dp),
            border=BorderStroke(1.dp,if(selected && !positive)accent else if(selected)Color(0xFF86B99A) else GpColor.Border),
            colors=ButtonDefaults.outlinedButtonColors(containerColor=fill,contentColor=ink),
            contentPadding=PaddingValues(horizontal=8.dp,vertical=8.dp)) {
            Icon(painterResource(if(positive)R.drawable.lucide_check else R.drawable.lucide_circle_alert),null,Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label,style=GpType.bodySm,fontWeight=FontWeight.Medium,textAlign=TextAlign.Center)
        }
    }

    @Composable private fun SectionPage(section: Section) {
        val done=section.items.count { checkItem(it).isEmpty() }
        val effective=effectivePolicy()
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sección ${page-1} de 5 · $done/${section.items.size}",style=GpType.caption,color=GpColor.MutedForeground)
                Text(section.name,style=GpType.title)
            }
            IconButton(onClick={if(reviewFromSummary)navigateBack() else page=1}) { Icon(painterResource(R.drawable.lucide_clipboard_list),"Ver secciones",Modifier.size(22.dp)) }
        }
        section.items.forEach { item ->
            key(item.number) {
                val r=draft.answers[item.number] ?: Response()
                val ui=quick(item)
                val required=item.number in effective.evidenceRequired
                var showCriterion by remember { mutableStateOf(false) }
                var showIncident by remember { mutableStateOf(false) }
                var showOptional by remember { mutableStateOf(false) }
                var menuOpen by remember { mutableStateOf(false) }
                fun update(next:Response)=change(draft.copy(answers=draft.answers+(item.number to next),signature=emptyList()))
                val problems=checkItem(item)
                val missing=problems.isNotEmpty()
                GpCard {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.size(36.dp).background(GpColor.Muted,RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center) {
                            Icon(painterResource(itemIcon(item.number)),null,Modifier.size(21.dp),tint=GpColor.Foreground)
                        }
                        Text("${displayNumber(item)}. ${if(item.number==24) "Sistema de refrigeración" else ui.question}",Modifier.weight(1f),style=GpType.body,fontWeight=FontWeight.Medium)
                        IconButton(onClick={showCriterion=!showCriterion},modifier=Modifier.size(44.dp)) {
                            Icon(painterResource(R.drawable.lucide_info),if(showCriterion)"Ocultar criterio" else "Ver criterio",Modifier.size(20.dp),tint=GpColor.MutedForeground)
                        }
                    }
                    // Safety-specific short cues remain visible; the full technical criterion is always accessible.
                    if((showCriterion && !(item.number==24 && hasRefrigeration()==false)) || item.number in setOf(5,7,9,18)) {
                        Text(if(showCriterion)item.criterion else ui.hint,style=GpType.caption,color=GpColor.MutedForeground,fontWeight=FontWeight.Normal)
                    }
                    if(item.number==16) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Field("Cantidad al salir",draft.padlocks,{value->
                                    val count=value.filter(Char::isDigit).take(9)
                                    val current=draft.answers[item.number] ?: Response()
                                    // Count is a measurement, not an affirmative safety response.
                                    // Preserve any previously recorded negative finding and its evidence.
                                    val answer=if(current.answer==Answer.NO || current.risk) Answer.NO else null
                                    change(draft.copy(padlocks=count,answers=draft.answers+(item.number to current.copy(answer=answer)),signature=emptyList()))
                                },number=true)
                            }
                            IconButton(onClick={photo(item.number)}) {
                                Icon(painterResource(R.drawable.lucide_camera),"Evidencia del conteo",Modifier.size(22.dp))
                            }
                        }
                        // La cantidad no dice si hay un problema: la falla se reporta aparte y el conteo se conserva.
                        if(r.answer==Answer.NO) GpButton("Quitar falla",{update(Response(photos=r.photos))},variant=GpButtonVariant.Ghost,fullWidth=true)
                        else GpButton("Reportar falla",{update(r.copy(answer=Answer.NO));showIncident=true},variant=GpButtonVariant.Outline,fullWidth=true)
                    }
                    if(item.number==24 && policy.refrigeration==null) {
                        Text("¿El camión tiene equipo de frío?",style=GpType.bodySm)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            GpButton("Sí tiene",{ if(r.equipment!=true) update(r.copy(equipment=true,answer=null)) },Modifier.weight(1f),
                                variant=if(r.equipment==true)GpButtonVariant.Primary else GpButtonVariant.Outline)
                            GpButton("No tiene",{ if(r.equipment!=false) update(Response(answer=Answer.NA,photos=r.photos,equipment=false)) },Modifier.weight(1f),
                                variant=if(r.equipment==false)GpButtonVariant.Primary else GpButtonVariant.Outline)
                        }
                    }
                    if(item.number==24 && hasRefrigeration()==true) {
                        Field("Temperatura (°C)",r.reading,{update(r.copy(reading=it.take(12)))})
                        Text(if(policy.minTemp!=null && policy.maxTemp!=null) "Rango: ${policy.minTemp} a ${policy.maxTemp} °C" else "Sin rango definido: la temperatura la evaluará el supervisor.",style=GpType.caption,color=GpColor.MutedForeground)
                        Text("¿Cómo está el equipo? Mira su tablero.",style=GpType.bodySm)
                    }
                    if(item.number!=16 && (item.number!=24 || hasRefrigeration()==true)) Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                        // Al pasar a Sí se quitan los datos de la falla; el historial los conserva.
                        Choice(if(item.number==24)"Bien, sin alarmas" else "Sí",r.answer==Answer.YES,true,{update(r.copy(answer=Answer.YES,noAlarm=item.number==24,reasons=emptyList(),observation="",risk=false));if(photoRequired(item) && !hasPhoto(r.photos))photo(item.number)},Modifier.weight(1f))
                        Choice(if(item.number==24)"Alarma o falla" else "No",r.answer==Answer.NO,false,{update(r.copy(answer=Answer.NO,noAlarm=false));showIncident=true},Modifier.weight(1f))
                        IconButton(onClick={photo(item.number)},modifier=Modifier.size(48.dp)) {
                            Icon(painterResource(R.drawable.lucide_camera),
                                if(r.photos.isEmpty())"Tomar fotografía del punto" else "${r.photos.size} fotos guardadas; añadir otra",
                                Modifier.size(22.dp),tint=GpColor.Foreground)
                        }

                    }
                    if(item.number==24 && policy.refrigeration==false) {
                        Text("Unidad sin equipo de frío registrado.",style=GpType.caption,color=GpColor.MutedForeground)
                        GpButton(if(r.answer==Answer.NA)"✓ No aplica · confirmado" else "Confirmar que no aplica",
                            {if(r.answer!=Answer.NA) update(r.copy(answer=Answer.NA))},variant=GpButtonVariant.Outline,fullWidth=true)
                    }
                    if(photoRequired(item) || r.photos.isNotEmpty()) {
                        Text(if(r.photos.isNotEmpty())"${r.photos.size} de $MAX_PHOTOS fotos" else "Foto requerida",
                            style=GpType.caption,color=GpColor.MutedForeground)
                    }
                    if(r.photos.isNotEmpty()) PhotoStrip(r.photos,onAdd={photo(item.number)}) { deletePhoto(item.number,it) }
                    if(r.answer==Answer.NO || r.risk) {
                        OutlinedButton(onClick={showIncident=true},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(9.dp),
                            border=BorderStroke(1.dp,GpColor.Border),colors=ButtonDefaults.outlinedButtonColors(contentColor=GpColor.Foreground)) {
                            Icon(painterResource(R.drawable.lucide_circle_alert),null,Modifier.size(18.dp),tint=Color(0xFF9B2525))
                            Spacer(Modifier.width(8.dp))
                            Text(if(missing)"Hallazgo pendiente" else "Ver hallazgo · ${r.photos.size} fotos",Modifier.weight(1f),style=GpType.bodySm)
                            Icon(painterResource(R.drawable.lucide_chevron_right),null,Modifier.size(18.dp))
                        }
                    } else if(r.answer!=null && missing) {
                        Text(problems.first(),style=GpType.caption,color=GpColor.MutedForeground)
                    }
                }
                if(showIncident) {
                    var detail by rememberSaveable(item.number) { mutableStateOf(r.observation) }
                    fun persistDetail():Boolean {
                        val latest=draft.answers[item.number] ?: Response()
                        if(latest.observation==detail) return true
                        update(latest.copy(observation=detail))
                        return error==null && (draft.answers[item.number]?.observation ?: "")==detail
                    }
                    LaunchedEffect(detail) {
                        delay(450L)
                        persistDetail()
                    }
                    val needPhoto=required || r.risk || photoRequired(item)
                    val pending=buildList {
                        if(r.reasons.isEmpty())add("motivo")
                        if(detail.isBlank() || r.reasons.any{it.equals(detail.trim(),ignoreCase=true)})add("detalle específico")
                        if(needPhoto && !hasPhoto(r.photos))add("foto")
                        if(r.risk && r.answer!=Answer.NO)add("respuesta No")
                    }
                    AlertDialog(onDismissRequest={if(persistDetail())showIncident=false},containerColor=GpColor.Surface,
                        title={Text("Hallazgo · ${ui.title}",style=GpType.heading)},
                        text={
                            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                Text("Motivos",style=GpType.label)
                                Box {
                                    val label=when(r.reasons.size){0->"Seleccionar motivos";1->r.reasons.first();else->"${r.reasons.size} motivos seleccionados"}
                                    GpButton("$label  ▾",{menuOpen=true},variant=GpButtonVariant.Outline,fullWidth=true)
                                    DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false}) {
                                        ui.reasons.forEach { reason ->
                                            val chosen=reason in r.reasons
                                            DropdownMenuItem(
                                                text={Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                                    Checkbox(checked=chosen,onCheckedChange=null)
                                                    Text(reason,style=GpType.bodySm)
                                                }},
                                                onClick={
                                                    val latest=draft.answers[item.number] ?: Response()
                                                    val revised=if(reason in latest.reasons)latest.reasons.filterNot{it==reason} else latest.reasons+reason
                                                    update(latest.copy(reasons=revised,observation=detail))
                                                })
                                        }
                                        DropdownMenuItem(text={Text("Listo",fontWeight=FontWeight.Medium)},onClick={menuOpen=false})
                                    }
                                }
                                if(r.reasons.size>1) Text(r.reasons.joinToString(" · "),style=GpType.caption,color=GpColor.MutedForeground)
                                OutlinedTextField(value=detail,onValueChange={detail=it.take(1000)},modifier=Modifier.fillMaxWidth(),
                                    label={Text("Detalle requerido")},placeholder={Text("Explica por qué o dónde ocurrió")},minLines=2,maxLines=4)
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(r.risk,{val latest=draft.answers[item.number] ?: Response();update(latest.copy(risk=it,answer=if(it)Answer.NO else latest.answer,observation=detail))})
                                    Text("Riesgo inmediato",style=GpType.bodySm)
                                }
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text("Fotografía",Modifier.weight(1f),style=GpType.label)
                                    Text(if(needPhoto)"Requerida" else "Opcional",style=GpType.caption,color=GpColor.MutedForeground)
                                }
                                PhotoStrip(r.photos) { path -> if(persistDetail())deletePhoto(item.number,path) }
                                OutlinedButton(onClick={if(persistDetail())photo(item.number)},enabled=r.photos.size<MAX_PHOTOS,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(10.dp),
                                    border=BorderStroke(1.dp,GpColor.Border),colors=ButtonDefaults.outlinedButtonColors(contentColor=GpColor.Foreground)) {
                                    Icon(painterResource(R.drawable.lucide_camera),null,Modifier.size(24.dp))
                                    Spacer(Modifier.width(9.dp))
                                    Text(when { r.photos.isEmpty()->"Tomar foto"; r.photos.size>=MAX_PHOTOS->"Máximo $MAX_PHOTOS fotos"; else->"Añadir foto (${r.photos.size} de $MAX_PHOTOS)" },style=GpType.bodySm)
                                }
                                if(pending.isNotEmpty()) Text("Falta: "+pending.joinToString(" · "),style=GpType.caption,color=GpColor.MutedForeground)
                            }
                        },
                        confirmButton={TextButton(onClick={
                            if(persistDetail()) {
                                val latest=draft.answers[item.number] ?: Response()
                                if(latest.reasons.isNotEmpty() && latest.observation.isNotBlank() && latest.reasons.none{it.equals(latest.observation.trim(),ignoreCase=true)} && (!needPhoto || hasPhoto(latest.photos)) && (!latest.risk || latest.answer==Answer.NO)) {
                                    change(draft)
                                    if(error==null) {
                                        showIncident=false
                                        notifySuccess("Hallazgo guardado correctamente")
                                    }
                                }
                            }
                        },enabled=pending.isEmpty()) {
                            Text("Guardar hallazgo",color=if(pending.isEmpty())GpColor.Foreground else GpColor.MutedForeground)
                        }},
                        dismissButton={TextButton(onClick={if(persistDetail())showIncident=false}){Text("Después",color=GpColor.MutedForeground)}})
                }
                if(showOptional) {
                    AlertDialog(onDismissRequest={showOptional=false},containerColor=GpColor.Surface,
                        title={Text("Evidencia · ${ui.title}",style=GpType.heading)},
                        text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Field("Observación opcional",r.observation,{update(r.copy(observation=it.take(1000)))})
                            PhotoStrip(r.photos)
                            GpButton(if(r.photos.isEmpty())"Tomar fotografía" else "${r.photos.size} fotos · Añadir",{photo(item.number)},variant=GpButtonVariant.Outline,fullWidth=true)
                        }},
                        confirmButton={TextButton(onClick={showOptional=false}){Text("Listo",color=GpColor.Foreground)}})
                }
            }
        }
    }
    @Composable private fun Summary() {
        Text("Revisión del checklist",style=GpType.title)
        val advisory=ChecklistRules.advisory(draft.answers)
        GpCard {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                listOf(Answer.YES to "Conformes",Answer.NO to "Hallazgos",Answer.NA to "N/A").forEach { (a,label) ->
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(draft.answers.count{(id,r)->r.answer==a && !(id==16 && a==Answer.YES)}.toString(),style=GpType.metric)
                        Text(label,style=GpType.caption,color=GpColor.MutedForeground)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Candados al salir: ${draft.padlocks.ifBlank { "Sin registrar" }}",style=GpType.bodySm,color=GpColor.MutedForeground)
            Spacer(Modifier.height(4.dp))
            Text(when(advisory){Advisory.BLOCKED->"Riesgo crítico detectado";Advisory.REVIEW_REQUIRED->"Requiere revisión";else->"Pendiente de evaluación"},
                style=GpType.heading,color=if(advisory==Advisory.BLOCKED) GpColor.Danger else GpColor.Warning)
            Text("Resultado local orientativo. No autoriza la salida.",style=GpType.bodySm,color=GpColor.MutedForeground)
        }
        ChecklistCatalog.sections.forEachIndexed { index,s ->
            val n=s.items.count{checkItem(it).isEmpty()}
            GpCard(onClick={reviewFromSummary=true;page=index+2}) { Row(verticalAlignment=Alignment.CenterVertically) {
                Text(s.name,Modifier.weight(1f),style=GpType.bodySm)
                Text("$n/${s.items.size} válidos",style=GpType.caption)
            } }
        }
        GpButton("Ver historial de cambios",{showAudit=true},variant=GpButtonVariant.Outline,fullWidth=true)
        Field("Observaciones generales",draft.notes,{change(draft.copy(notes=it.take(2000),signature=emptyList()))},multiline=true)
        GpCard {
            Text("Firma de quien inspecciona",style=GpType.heading)
            draft.inspector?.let { Text("${it.nombreCompleto} · DNI ${it.dni}",style=GpType.bodySm) }
            Text("Constancia interna de revisión, no firma digital certificada.",style=GpType.caption,color=GpColor.MutedForeground)
            var active by remember { mutableStateOf<List<Pair<Float,Float>>>(emptyList()) }
            Canvas(Modifier.fillMaxWidth().height(140.dp).border(1.dp,GpColor.Border,RoundedCornerShape(10.dp))
                .pointerInput(draft.id) {
                    fun point(p:Offset) = (p.x/size.width.coerceAtLeast(1)).coerceIn(0f,1f) to (p.y/size.height.coerceAtLeast(1)).coerceIn(0f,1f)
                    detectDragGestures(onDragStart={active=listOf(point(it))},
                        onDragEnd={if(active.size>1) change(draft.copy(signature=draft.signature+listOf(active)));active=emptyList()},
                        onDragCancel={active=emptyList()}) { changeEvent,_ ->
                        changeEvent.consume(); if(active.size<2000) active=active+point(changeEvent.position)
                    }
                }) {
                (draft.signature+listOf(active)).forEach { line -> line.zipWithNext().forEach { (a,b) ->
                    drawLine(GpColor.Foreground,Offset(a.first*size.width,a.second*size.height),
                        Offset(b.first*size.width,b.second*size.height),strokeWidth=2.dp.toPx(),cap=StrokeCap.Round)
                } }
            }
            GpButton("Borrar firma",{change(draft.copy(signature=emptyList()))},variant=GpButtonVariant.Ghost,fullWidth=true)
        }
        Text("Al finalizar se envía al servidor. No autoriza la salida.",style=GpType.bodySm,color=GpColor.Warning)
    }
    private fun auditTime(value:Long):String =
        java.time.Instant.ofEpochMilli(value).atZone(ZoneId.of("America/Lima"))
            .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))

    @Composable private fun AuditDialog() {
        AlertDialog(onDismissRequest={showAudit=false},containerColor=GpColor.Surface,
            title={Text("Historial de cambios",style=GpType.heading)},
            text={Column(Modifier.heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(draft.audit.isEmpty()) Text("No hay historial anterior disponible.",style=GpType.bodySm,color=GpColor.MutedForeground)
                else draft.audit.asReversed().forEachIndexed { index,event ->
                    key(index) {
                        var expanded by remember { mutableStateOf(false) }
                        GpCard(onClick={expanded=!expanded}) {
                            Text(event.action,style=GpType.label)
                            Text(event.field,style=GpType.bodySm)
                            Text("${event.actorName} · ${auditTime(event.at)}",style=GpType.caption,color=GpColor.MutedForeground)
                            Text(if(expanded)"Ocultar detalle" else "Ver detalle",style=GpType.caption,color=GpColor.MutedForeground)
                            if(expanded) {
                                Text("Cuenta: ${event.actorId}",style=GpType.caption)
                                Text("Dispositivo: ${event.deviceId}",style=GpType.caption)
                                Text("Antes",style=GpType.label)
                                Text(event.before.ifBlank{"Sin valor"},style=GpType.bodySm)
                                Text("Después",style=GpType.label)
                                Text(event.after.ifBlank{"Sin valor"},style=GpType.bodySm)
                            }
                        }
                    }
                }
                Text("Historial local del piloto. Hora del dispositivo; pendiente de auditoría de servidor.",style=GpType.caption,color=GpColor.MutedForeground)
            }},
            confirmButton={TextButton(onClick={showAudit=false}){Text("Cerrar",color=GpColor.Foreground)}})
    }
    // Closed inspection UI only. The recorded answers and audit remain unchanged.
    private fun closedFinding(item:Item):Boolean {
        val r=draft.answers[item.number]
        return r?.answer==Answer.NO || r?.risk==true
    }
    private fun closedCounted(item:Item):Boolean =
        item.number==16 && draft.padlocks.toIntOrNull()?.let { it>=0 }==true

    @Composable private fun ClosedMetric(value:String,label:String,color:Color,modifier:Modifier=Modifier) {
        Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(value,style=GpType.metric,color=color)
            Text(label,style=GpType.caption,color=GpColor.MutedForeground)
        }
    }

    @Composable private fun ClosedStatus(label:String,color:Color) {
        Box(Modifier.background(color.copy(alpha=0.09f),RoundedCornerShape(6.dp))
            .padding(horizontal=8.dp,vertical=5.dp)) {
            Text(label,style=GpType.caption,color=color,fontWeight=FontWeight.SemiBold)
        }
    }

    @Composable private fun ClosedControl(item:Item) {
        val r=draft.answers[item.number] ?: Response()
        val finding=closedFinding(item)
        val counted=closedCounted(item)
        val green=Color(0xFF22734E)
        val label=when {
            finding->"Hallazgo"
            counted->"Registrado"
            r.answer==Answer.YES->"Conforme"
            r.answer==Answer.NA->"No aplica"
            else->"Sin respuesta"
        }
        val tone=when {
            finding->GpColor.Danger
            counted->GpColor.Foreground
            r.answer==Answer.YES->green
            else->GpColor.MutedForeground
        }
        Column(Modifier.fillMaxWidth().padding(vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(34.dp).background(GpColor.Muted,RoundedCornerShape(9.dp)),
                    contentAlignment=Alignment.Center) {
                    Icon(painterResource(itemIcon(item.number)),null,Modifier.size(19.dp),tint=GpColor.Foreground)
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("${displayNumber(item)}. ${quick(item).title}",style=GpType.label)
                    ClosedStatus(label,tone)
                }
            }
            if(item.number==16) Text("Cantidad al salir: ${draft.padlocks.ifBlank { "No registrada" }}",
                style=GpType.bodySm)
            if(r.risk) {
                Row(Modifier.fillMaxWidth().background(GpColor.Danger.copy(alpha=0.07f),RoundedCornerShape(8.dp))
                    .padding(9.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    Text("!",style=GpType.label,color=GpColor.Danger)
                    Text("Riesgo inmediato registrado",style=GpType.bodySm,color=GpColor.Danger)
                }
            }
            if(r.reasons.isNotEmpty() || r.observation.isNotBlank()) {
                Column(Modifier.fillMaxWidth().background(GpColor.Muted,RoundedCornerShape(9.dp))
                    .padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    if(r.reasons.isNotEmpty()) {
                        Text("Motivos",style=GpType.caption,color=GpColor.MutedForeground)
                        r.reasons.forEach { reason -> Text("• $reason",style=GpType.bodySm) }
                    }
                    if(r.observation.isNotBlank()) {
                        Text("Detalle del conductor",style=GpType.caption,color=GpColor.MutedForeground)
                        Text(r.observation,style=GpType.bodySm)
                    }
                }
            }
            if(r.reading.isNotBlank()) Text("Temperatura registrada: ${r.reading} °C",style=GpType.bodySm)
            if(item.number==24 && r.equipment!=null) Text(if(r.equipment)"Declaró que tiene equipo de frío" else "Declaró que no tiene equipo de frío",style=GpType.bodySm)
            if(item.number==24 && r.noAlarm) Text("Sin alarmas reportadas",style=GpType.caption,color=GpColor.MutedForeground)
            if(r.photos.isNotEmpty()) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(R.drawable.lucide_camera),null,Modifier.size(17.dp),tint=GpColor.MutedForeground)
                    Text(if(r.photos.size==1)"1 fotografía" else "${r.photos.size} fotografías",
                        style=GpType.caption,color=GpColor.MutedForeground)
                }
                PhotoStrip(r.photos)
            }
        }
    }

    @Composable private fun CompletedScreen(id:ChecklistIdentity) {
        val completed=draft.completedAt ?: return
        val finalEvent=draft.audit.lastOrNull { it.action=="Cierre de inspección" }
        val items=ChecklistCatalog.items
        val findings=items.count { closedFinding(it) }
        val risks=items.count { draft.answers[it.number]?.risk==true }
        val recorded=items.count { draft.answers[it.number]?.answer!=null || closedCounted(it) }
        val green=Color(0xFF22734E)
        var findingsOnly by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(GpColor.Background).statusBarsPadding().navigationBarsPadding()) {
            GpTopBar("Inspección registrada",subtitle=id.plate,onBack={finish()})
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)) {
                GpCard {
                    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)) {
                            Box(Modifier.size(43.dp).background(GpColor.Muted,RoundedCornerShape(12.dp)),
                                contentAlignment=Alignment.Center) {
                                Icon(painterResource(R.drawable.lucide_lock),null,Modifier.size(23.dp),tint=GpColor.Foreground)
                            }
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                Text("Registro cerrado",style=GpType.heading)
                                Text(auditTime(completed),style=GpType.caption,color=GpColor.MutedForeground)
                            }
                            ClosedStatus("Solo lectura",GpColor.MutedForeground)
                        }
                        val delivery=remember(ChecklistEnvio.revision.intValue) { ChecklistEnvio.estado(this@ChecklistActivity,id) }
                        Text(delivery.texto(),style=GpType.bodySm,color=if(delivery.completo)GpColor.MutedForeground else GpColor.Warning)
                        if(!delivery.completo) GpButton("Enviar ahora",{ChecklistEnvio.enSegundoPlano(this@ChecklistActivity,forzar=true)},variant=GpButtonVariant.Outline,fullWidth=true)
                        Box(Modifier.fillMaxWidth().height(1.dp).background(GpColor.Border))
                        Text("Inspección realizada por",style=GpType.caption,color=GpColor.MutedForeground)
                        draft.inspector?.let { PersonData(it) } ?: Text("No consta (registro anterior)",style=GpType.bodySm)
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text("Cuenta de cierre",style=GpType.caption,color=GpColor.MutedForeground)
                            Text(finalEvent?.actorName ?: "No consta (registro anterior)",style=GpType.bodySm)
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text("Salida prevista",style=GpType.caption,color=GpColor.MutedForeground)
                                Text(draft.departure.ifBlank{"No registrada"},style=GpType.label)
                            }
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text("Firma",style=GpType.caption,color=GpColor.MutedForeground)
                                Text(if(draft.signature.isEmpty())"No registrada" else "✓ Registrada",
                                    style=GpType.label,color=if(draft.signature.isEmpty())GpColor.MutedForeground else green)
                            }
                        }
                        Text("El cierre no autoriza la salida.",style=GpType.caption,color=GpColor.MutedForeground)
                    }
                }
                GpCard {
                    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text("Resultado de la inspección",style=GpType.subheading)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            ClosedMetric("$recorded/${items.size}","Registrados",GpColor.Foreground,Modifier.weight(1.2f))
                            ClosedMetric(findings.toString(),"Hallazgos",if(findings>0)GpColor.Danger else GpColor.Foreground,Modifier.weight(1f))
                            ClosedMetric(risks.toString(),"Riesgo inmediato",if(risks>0)GpColor.Danger else GpColor.Foreground,Modifier.weight(1f))
                        }
                        if(findings>0) Text("Los hallazgos requieren evaluación de Distribución.",style=GpType.caption,
                            color=GpColor.MutedForeground)
                    }
                }
                GpCard(onClick={showAudit=true}) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text("Historial de cambios",style=GpType.label)
                            Text(if(draft.audit.isEmpty())"Sin historial de la versión anterior" else "${draft.audit.size} eventos registrados",
                                style=GpType.caption,color=GpColor.MutedForeground)
                        }
                        Icon(painterResource(R.drawable.lucide_chevron_right),"Ver historial",Modifier.size(20.dp))
                    }
                }
                Text("Detalle de controles",style=GpType.subheading)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    GpButton("Todos (${items.size})",{findingsOnly=false},Modifier.weight(1f),
                        variant=if(!findingsOnly)GpButtonVariant.Primary else GpButtonVariant.Outline)
                    GpButton("Hallazgos ($findings)",{findingsOnly=true},Modifier.weight(1f),
                        variant=if(findingsOnly)GpButtonVariant.Primary else GpButtonVariant.Outline)
                }
                if(findingsOnly && findings==0) GpCard {
                    Text("No hay hallazgos registrados.",style=GpType.bodySm,color=GpColor.MutedForeground)
                }
                ChecklistCatalog.sections.forEach { section ->
                    val visible=if(findingsOnly)section.items.filter{closedFinding(it)} else section.items
                    if(visible.isNotEmpty()) key(section.name,findingsOnly) {
                        var expanded by rememberSaveable { mutableStateOf(findingsOnly) }
                        val sectionFindings=section.items.count { closedFinding(it) }
                        val sectionRecorded=section.items.count { draft.answers[it.number]?.answer!=null || closedCounted(it) }
                        GpCard {
                            Column {
                                Row(Modifier.fillMaxWidth().clickable{expanded=!expanded}.padding(vertical=4.dp),
                                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                                        Text(section.name,style=GpType.label)
                                        Text("$sectionRecorded/${section.items.size} registrados" +
                                            if(sectionFindings==1) " · 1 hallazgo" else if(sectionFindings>1) " · $sectionFindings hallazgos" else "",
                                            style=GpType.caption,color=if(sectionFindings>0)GpColor.Danger else GpColor.MutedForeground)
                                    }
                                    Text(if(expanded)"−" else "+",style=GpType.heading,color=GpColor.MutedForeground)
                                }
                                if(expanded) visible.forEach { item ->
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(GpColor.Border))
                                    ClosedControl(item)
                                }
                            }
                        }
                    }
                }
                if(draft.notes.isNotBlank()) GpCard {
                    Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        Text("Observaciones del conductor",style=GpType.label)
                        Text(draft.notes,style=GpType.bodySm)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(GpColor.Surface).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(canStartAnother(id)) GpButton("Hacer otro checklist",{showAnother=true},variant=GpButtonVariant.Outline,fullWidth=true)
                GpButton("Volver a Mi jornada",{finish()},fullWidth=true)
            }
        }
        if(showAudit) AuditDialog()
        if(showAnother) AlertDialog(onDismissRequest={showAnother=false},containerColor=GpColor.Surface,
            title={Text("¿Por qué haces otro checklist?",style=GpType.heading)},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("El que ya cerraste no cambia ni se borra. Con «DNI equivocado» se copian las respuestas y fotos; solo falta identificarse y firmar.",style=GpType.bodySm)
                    MotivoNuevo.entries.forEach { reason ->
                        GpButton(reason.texto,{startAnother(reason)},variant=GpButtonVariant.Outline,fullWidth=true)
                    }
                }
            },
            confirmButton={TextButton(onClick={showAnother=false}){Text("Cancelar",color=GpColor.Foreground)}})
    }

    @Composable private fun Field(label:String,value:String,onChange:(String)->Unit,number:Boolean=false,multiline:Boolean=false) {
        OutlinedTextField(value,onChange,Modifier.fillMaxWidth(),label={Text(label)},singleLine=!multiline,
            minLines=if(multiline)3 else 1,keyboardOptions=KeyboardOptions(keyboardType=if(number)KeyboardType.Number else KeyboardType.Text))
    }
}
@Composable
internal fun accesoChecklist(assigned: Boolean): AccesoChecklist {
    val context=LocalContext.current
    val identity = if(assigned) ChecklistStore.identity(context) else null
    // La de hoy; si no existe, la que quedó sin cerrar ayer.
    fun current():Pair<ChecklistIdentity,Draft?>? = identity?.let { today ->
        val store=ChecklistStore(context)
        val shown=store.sinTerminarDeAyer(today) ?: store.ultimo(today)
        shown to runCatching{store.read(shown)}.getOrNull()
    }
    var shown by remember(identity?.key) { mutableStateOf(current()) }
    val draft=shown?.second
    val fromYesterday=shown!=null && shown?.first?.date!=identity?.date
    val delivery=remember(shown,ChecklistEnvio.revision.intValue) { shown?.takeIf{it.second?.completedAt!=null}?.let{ChecklistEnvio.estado(context,it.first)} }
    DisposableEffect(identity?.key,context) {
        val owner=context as? LifecycleOwner
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) { shown=current(); ChecklistEnvio.enSegundoPlano(context) }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    val n = draft?.let { d -> d.answers.count{(id,r)->id!=16 && r.answer!=null} + (if(d.padlocks.toIntOrNull()?.let{it>=0}==true)1 else 0) } ?: 0
    val cerrado=draft?.completedAt!=null
    val detalle=when {
        identity==null -> "Sin vehículo o sesión válida"
        n==0 -> shown?.first?.numero?.takeIf{it>1}?.let{"Checklist $it del día · el anterior está guardado"} ?: "Inspección pendiente"
        else -> delivery?.texto() ?: ("$n de 24 puntos respondidos"+if(fromYesterday)" · sin terminar de ayer" else "")
    }
    return AccesoChecklist(detalle,pendiente=!cerrado,abrir=if(identity==null)null else ({ChecklistActivity.abrir(context)}))
}

/** Lo que Inicio muestra del checklist de hoy. */
internal data class AccesoChecklist(val detalle:String,val pendiente:Boolean,val abrir:(()->Unit)?)
