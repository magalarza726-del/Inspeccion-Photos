package ec.espol.inspeccionphotos.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ec.espol.inspeccionphotos.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Nuevo flujo simple de Inspección Visual de Soldadura:
 * Datos -> Juntas -> Evidencias (tomadas desde Cámara) -> Informe.
 */
@Composable
fun VtReportEditorScreen(
    folder: Inspection,
    palette: LegacyPalette,
    store: VtReportStore,
    companyName: String,
    logoPath: String,
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onExport: (VtReport, String) -> Unit
) {
    var report by remember(folder.id) {
        val loaded = store.load(folder.id) ?: store.fresh(folder,companyName)
        mutableStateOf(store.normalizeLinks(loaded, VtEvidenceCollector.collect(folder)))
    }
    var saveError by remember(folder.id) { mutableStateOf<String?>(null) }
    var tab by remember(folder.id) { mutableStateOf("Datos") }
    var exportMenuExpanded by remember { mutableStateOf(false) }
    var editingJointId by remember { mutableStateOf<String?>(null) }
    var assigningPhotoKey by remember { mutableStateOf<String?>(null) }
    var confirmRemoveId by remember { mutableStateOf<String?>(null) }
    val photos = remember(folder) { VtEvidenceCollector.collect(folder) }
    val jointById = remember(report.joints) { report.joints.associateBy { it.id } }
    val context = androidx.compose.ui.platform.LocalContext.current
    var logoSide by remember { mutableStateOf<String?>(null) }
    var importingSide by remember { mutableStateOf<String?>(null) }
    val importLogo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching { VtLogoLibrary.import(context, uri) }
                .onSuccess { id ->
                    report = if (importingSide == "left") report.copy(leftLogoId = id)
                        else report.copy(rightLogoId = id)
                    logoSide = null
                }.onFailure { saveError = it.message ?: "Error al importar logo" }
        }
        importingSide = null
    }

    LaunchedEffect(report) {
        delay(700)
        val result = withContext(Dispatchers.IO) {
            runCatching { store.save(report) }
        }
        saveError = result.exceptionOrNull()?.message
    }
    fun saveThen(action: () -> Unit) {
        runCatching { store.save(report) }
            .onSuccess { saveError = null; action() }
            .onFailure { saveError = it.message ?: "No se pudo guardar el informe VT" }
    }
    fun update(transform: (VtReport) -> VtReport) { report = transform(report) }
    val updateJoint: (VtJoint) -> Unit = { changed ->
        update { it.copy(joints=it.joints.map { old -> if(old.id==changed.id) changed else old }) }
    }
    Dialog(onDismissRequest = {
        saveThen(onDismiss)
    },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=palette.bg) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),
                    verticalAlignment=Alignment.CenterVertically
                ) {
                    TextButton(onClick={saveThen(onDismiss)}) { Text("‹ Volver") }
                    Column(Modifier.weight(1f).padding(start=6.dp)) {
                        Text("Inspección Visual VT · FORMATO OFICIAL",color=palette.text,fontWeight=FontWeight.Bold,fontSize=14.sp)
                        Text(folder.name,color=palette.muted,fontSize=11.sp,maxLines=1,
                            overflow=TextOverflow.Ellipsis)
                    }
                    Box {
                        FilledTonalButton(onClick={exportMenuExpanded=true}) {
                            Text("Exportar ▾",fontSize=12.sp)
                        }
                        DropdownMenu(expanded=exportMenuExpanded,
                            onDismissRequest={exportMenuExpanded=false}) {
                            DropdownMenuItem(text={Text("Compartir PDF")},
                                onClick={
                                    exportMenuExpanded=false
                                    saveThen { onExport(report,"pdf") }
                                })
                            DropdownMenuItem(text={Text("Compartir Excel (.xlsx)")},
                                onClick={
                                    exportMenuExpanded=false
                                    saveThen { onExport(report,"xlsx") }
                                })
                        }
                    }
                }
                saveError?.let { message ->
                    Text("No se guardaron los datos: $message", color=MaterialTheme.colorScheme.error,
                        fontSize=11.sp, modifier=Modifier.fillMaxWidth().padding(9.dp))
                }
                ScrollableTabRow(
                    selectedTabIndex=listOf("Datos","Juntas","Fotos","Informe").indexOf(tab).coerceAtLeast(0),
                    containerColor=palette.surface,edgePadding=8.dp,
                    contentColor=palette.blue
                ) {
                    listOf("Datos","Juntas","Fotos","Informe").forEach { name ->
                        Tab(selected=tab==name,onClick={tab=name},text={Text(name,fontSize=13.sp)})
                    }
                }
                when(tab) {
                    "Datos" -> Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=5.dp),
                            horizontalArrangement=Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick={
                                    runCatching { store.saveDefaults(report) }.onSuccess {
                                        android.widget.Toast.makeText(context,
                                            "Datos predeterminados VT guardados",
                                            android.widget.Toast.LENGTH_SHORT).show()
                                    }.onFailure { saveError=it.message }
                                },
                                modifier=Modifier.weight(1f)
                            ) { Text("Guardar predeterminados",fontSize=11.sp) }
                            OutlinedButton(
                                onClick={
                                    store.loadDefaults()?.let { d ->
                                        report=report.copy(
                                            preparedBy=d.preparedBy,client=d.client,
                                            contractor=d.contractor,supervisor=d.supervisor,
                                            welders=d.welders,material=d.material,
                                            batch=d.batch,process=d.process,wps=d.wps,
                                            norm=d.norm,acceptanceCriteria=d.acceptanceCriteria,
                                            technique=d.technique,equipment=d.equipment,
                                            illumination=d.illumination,temperature=d.temperature,
                                            inspectedBy=d.inspectedBy,reviewedBy=d.reviewedBy,
                                            approvedBy=d.approvedBy,
                                            inspectedRole=d.inspectedRole,
                                            reviewedRole=d.reviewedRole,
                                            approvedRole=d.approvedRole,
                                            officialCells=report.officialCells+d.officialCells,
                                            photoColumns=d.photoColumns,photoRows=d.photoRows,
                                            showPhotoNames=d.showPhotoNames,
                                            showPhotoPageFrame=d.showPhotoPageFrame,
                                            showInspectionDetail=d.showInspectionDetail,
                                            leftLogoId=d.leftLogoId,rightLogoId=d.rightLogoId
                                        )
                                        android.widget.Toast.makeText(context,
                                            "Predeterminados aplicados",
                                            android.widget.Toast.LENGTH_SHORT).show()
                                    } ?: android.widget.Toast.makeText(context,
                                        "Todavía no hay datos predeterminados",
                                        android.widget.Toast.LENGTH_SHORT).show()
                                },
                                modifier=Modifier.weight(1f)
                            ) { Text("Aplicar predeterminados",fontSize=11.sp) }
                        }
                        Box(Modifier.weight(1f)) {
                            VtOfficialFieldsScreen(
                                report=report,palette=palette,onUpdate={report=it}
                            )
                        }
                    }
                    "Juntas" -> {
                        Column(Modifier.fillMaxSize().padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Juntas inspeccionadas",color=palette.text,fontWeight=FontWeight.Bold)
                                    Text("${report.joints.size} registros · sin límite fijo",fontSize=11.sp,
                                        color=palette.muted)
                                }
                                Button(onClick={
                                    val highest=report.joints.mapNotNull {
                                        it.number.trim().uppercase().removePrefix("J").toIntOrNull()
                                    }.maxOrNull() ?: 0
                                    val next=VtJoint(
                                        number="J${highest+1}",element=folder.name
                                    )
                                    update{it.copy(joints=it.joints+next)}
                                    editingJointId=next.id
                                }) { Text("+ Junta",fontSize=12.sp) }
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick={
                                        report.joints.lastOrNull()?.let { source ->
                                            val highest=report.joints.mapNotNull {
                                                it.number.trim().uppercase().removePrefix("J").toIntOrNull()
                                            }.maxOrNull() ?: 0
                                            val next=source.copy(
                                                id=java.util.UUID.randomUUID().toString(),
                                                number="J${highest+1}",
                                                result="PENDIENTE",
                                                defect="N/A",
                                                reinspection="N/A",
                                                observations=""
                                            )
                                            update { it.copy(joints=it.joints+next) }
                                            editingJointId=next.id
                                        }
                                    },
                                    enabled=report.joints.isNotEmpty(),
                                    modifier=Modifier.fillMaxWidth()
                                ) {
                                    Text("Duplicar datos de la última junta",fontSize=12.sp)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            Text("Los resultados son decisiones del inspector; la app no aprueba juntas automáticamente.",
                                color=palette.muted,fontSize=11.sp)
                            Spacer(Modifier.height(12.dp))
                            if(report.joints.isEmpty()) Text(
                                "Agrega la primera junta para registrar su longitud, tipo, estampa, defectos y evaluación.",
                                color=palette.muted,fontSize=13.sp)
                            else LazyColumn(
                                modifier=Modifier.fillMaxSize(),
                                verticalArrangement=Arrangement.spacedBy(8.dp)
                            ){
                                items(report.joints,key={it.id}) { joint ->
                                    Surface(
                                        color=palette.surface,
                                        shape=RoundedCornerShape(13.dp),
                                        border=BorderStroke(1.dp,palette.border),
                                        modifier=Modifier.fillMaxWidth().clickable{editingJointId=joint.id}
                                    ){
                                        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                            Column(Modifier.weight(1f)){
                                                Text("${joint.number.ifBlank{"Junta"}} · ${joint.element.ifBlank{"Sin elemento"}}",
                                                    color=palette.text,fontWeight=FontWeight.SemiBold,maxLines=1)
                                                Text("${joint.jointType.ifBlank{"Tipo pendiente"}} · ${joint.inspectedLengthM.ifBlank{"—"}} m",
                                                    color=palette.muted,fontSize=11.sp)
                                            }
                                            val col=when(joint.result){
                                                "ACEPTAR"->palette.green
                                                "REPARAR","RECHAZAR"->MaterialTheme.colorScheme.error
                                                else->palette.muted
                                            }
                                            Text(joint.result,color=col,fontSize=10.sp,
                                                fontWeight=FontWeight.SemiBold)
                                            TextButton(onClick={confirmRemoveId=joint.id}){Text("✕")}
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Fotos" -> {
                        Column(Modifier.fillMaxSize().padding(12.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){
                                    Text("Evidencia fotográfica",color=palette.text,fontWeight=FontWeight.Bold)
                                    Text("${photos.size} foto(s) disponibles automáticamente",color=palette.muted,fontSize=11.sp)
                                }
                                Button(onClick={saveThen(onTakePhoto)}) { Text("+ Foto") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Incluye las fotografías de esta carpeta y todos sus subniveles. Puedes vincular cada foto a una junta; las demás se agrupan por carpeta.",
                                color=palette.muted,fontSize=11.sp)
                            Spacer(Modifier.height(12.dp))
                            if(photos.isEmpty())Text("No hay fotografías todavía. Pulsa «+ Foto» para capturarlas desde Cámara.",
                                color=palette.muted,fontSize=13.sp)
                            else LazyColumn(
                                modifier=Modifier.fillMaxSize(),
                                verticalArrangement=Arrangement.spacedBy(7.dp)
                            ) {
                                items(photos,key={it.path}) { evidence ->
                                    val selected=jointById[report.photoJointIds[evidence.key]]
                                    Surface(color=palette.surface,border=BorderStroke(1.dp,palette.border),
                                        shape=RoundedCornerShape(12.dp)){
                                        Row(Modifier.fillMaxWidth().padding(11.dp),
                                            verticalAlignment=Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(evidence.photo.name,color=palette.text,
                                                    fontWeight=FontWeight.SemiBold,fontSize=12.sp,
                                                    maxLines=1,overflow=TextOverflow.Ellipsis)
                                                Text(evidence.folderPath,color=palette.muted,
                                                    fontSize=10.sp,maxLines=1,
                                                    overflow=TextOverflow.Ellipsis)
                                                if(evidence.photo.observation.isNotBlank())
                                                    Text(evidence.photo.observation,color=palette.muted,
                                                        fontSize=10.sp,maxLines=2,
                                                        overflow=TextOverflow.Ellipsis)
                                            }
                                            TextButton(onClick={assigningPhotoKey=evidence.key}) {
                                                Text(selected?.number ?: "Vincular",fontSize=11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(14.dp)) {
                            Text("Informe VT oficial · A4 vertical",color=palette.text,fontWeight=FontWeight.Bold,fontSize=18.sp)
                            Spacer(Modifier.height(7.dp))
                            Text("${report.joints.size} juntas · ${photos.size} fotos · ${report.joints.count { it.result=="PENDIENTE" }} juntas pendientes",
                                color=palette.muted,fontSize=12.sp)
                            Spacer(Modifier.height(9.dp))
                            val warnings=remember(report,photos) {
                                VtReportChecks.warnings(report,photos)
                            }
                            if (warnings.isNotEmpty()) {
                                Surface(
                                    color=palette.surface,
                                    shape=RoundedCornerShape(12.dp),
                                    border=BorderStroke(1.dp,palette.border)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement=Arrangement.spacedBy(5.dp)) {
                                        Text("Revisiones pendientes: ${warnings.size}",
                                            color=palette.text,fontSize=13.sp,
                                            fontWeight=FontWeight.Bold)
                                        warnings.forEach { warning ->
                                            Text("• $warning",color=palette.muted,fontSize=11.sp)
                                        }
                                        Text("Puedes exportar un borrador, pero estas advertencias no equivalen a una aprobación técnica.",
                                            color=palette.muted,fontSize=10.sp)
                                    }
                                }
                                Spacer(Modifier.height(9.dp))
                            }
                            Text("Las primeras dos páginas conservan el Excel oficial. La cuadrícula se aplica solo al anexo.",
                                color=palette.muted,fontSize=11.sp)
                            Spacer(Modifier.height(10.dp))
                            Text("Formato de inspección",color=palette.text,fontWeight=FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked=report.showInspectionDetail,onCheckedChange={checked->
                                    update { it.copy(showInspectionDetail=checked) }
                                })
                                Column(Modifier.weight(1f)) {
                                    Text("Mostrar tabla «Detalle de Inspección»",
                                        color=palette.text,fontSize=12.sp)
                                    Text("Desactivada: esquema ampliado, denominación a todo el ancho y nomenclatura debajo.",
                                        color=palette.muted,fontSize=11.sp)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            Text("Diseño fotográfico",color=palette.text,fontWeight=FontWeight.Bold)
                            Text("Las fotografías mantienen su proporción, salvo recortes realizados con el editor.",
                                color=palette.muted,fontSize=11.sp)
                            Row(verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                                Text("Columnas",color=palette.text,fontSize=12.sp)
                                (2..4).forEach { n ->
                                    FilterChip(selected=report.photoColumns==n,onClick={
                                        update { it.copy(photoColumns=n) }
                                    },label={Text("$n")})
                                }
                            }
                            Row(verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                                Text("Filas",color=palette.text,fontSize=12.sp)
                                (2..4).forEach { n ->
                                    FilterChip(selected=report.photoRows==n,onClick={
                                        update { it.copy(photoRows=n) }
                                    },label={Text("$n")})
                                }
                            }
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked=report.showPhotoNames,onCheckedChange={show ->
                                    update { it.copy(showPhotoNames=show) }
                                })
                                Text("Mostrar nombres de las fotografías en PDF y Excel",
                                    color=palette.text,fontSize=12.sp)
                            }
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked=report.showPhotoPageFrame,onCheckedChange={enabled ->
                                    update { it.copy(showPhotoPageFrame=enabled) }
                                })
                                Column(Modifier.weight(1f)) {
                                    Text("Mostrar marco general de las fotografías",
                                        color=palette.text,fontSize=12.sp)
                                    Text("Los marcos individuales de cada foto siempre se mantienen.",
                                        color=palette.muted,fontSize=11.sp)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("Logos del encabezado",color=palette.text,fontWeight=FontWeight.Bold)
                            Text("Biblioteca reutilizable para todos los informes.",
                                color=palette.muted,fontSize=11.sp)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick={logoSide="left"},modifier=Modifier.weight(1f)) {
                                    Text("Izquierdo: " + (if(report.leftLogoId.isBlank()) "Original"
                                        else VtLogoLibrary.title(report.leftLogoId)),fontSize=10.sp,maxLines=1)
                                }
                                OutlinedButton(onClick={logoSide="right"},modifier=Modifier.weight(1f)) {
                                    Text("Derecho: " + (if(report.rightLogoId.isBlank()) "Original"
                                        else VtLogoLibrary.title(report.rightLogoId)),fontSize=10.sp,maxLines=1)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            Row(Modifier.fillMaxWidth(),
                                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                Button(
                                    modifier=Modifier.weight(1f),
                                    onClick={saveThen { onExport(report,"pdf") }}
                                ) { Text("Exportar PDF") }
                                OutlinedButton(
                                    modifier=Modifier.weight(1f),
                                    onClick={saveThen { onExport(report,"xlsx") }}
                                ) { Text("Exportar Excel") }
                            }
                            Spacer(Modifier.height(15.dp))
                            Text("Vista previa del PDF real (primeras 3 páginas, sin cargar todo el archivo)",
                                color=palette.text,fontWeight=FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            ExactPdfPreview(
                                palette=palette,
                                refreshKey=report to folder,
                                createFile={
                                    VtReportExporter.createPdf(
                                        context=context, folder=folder,
                                        report=report,companyName=companyName,logoPath=logoPath,
                                        maxPreviewPages=3
                                    )
                                },
                                maxPages=3
                            )
                        }
                    }
                }
            }
        }
    }
    logoSide?.let { side ->
        AlertDialog(
            onDismissRequest={logoSide=null},
            title={Text(if(side=="left") "Logo izquierdo" else "Logo derecho")},
            text={
                Column(Modifier.heightIn(max=350.dp).verticalScroll(rememberScrollState())) {
                    Text("Biblioteca de logos",fontSize=12.sp)
                    OutlinedButton(onClick={
                        importingSide=side
                        importLogo.launch("image/*")
                    },modifier=Modifier.fillMaxWidth()) { Text("Añadir logo a la biblioteca") }
                    TextButton(onClick={
                        update { if(side=="left") it.copy(leftLogoId="")
                            else it.copy(rightLogoId="") }
                        logoSide=null
                    }) { Text("Usar logo original") }
                    VtLogoLibrary.all(context).forEach { file ->
                        TextButton(onClick={
                            update { if(side=="left") it.copy(leftLogoId=file.name)
                                else it.copy(rightLogoId=file.name) }
                            logoSide=null
                        },modifier=Modifier.fillMaxWidth()) {
                            Text(VtLogoLibrary.title(file.name),maxLines=2)
                        }
                    }
                }
            },
            confirmButton={TextButton(onClick={logoSide=null}) { Text("Cerrar") }}
        )
    }
    report.joints.firstOrNull { it.id==editingJointId }?.let { joint ->
        VtJointEditDialog(
            value=joint,palette=palette,
            onDismiss={editingJointId=null},
            onSave={changed->updateJoint(changed);editingJointId=null}
        )
    }
    assigningPhotoKey?.let { key ->
        VtPhotoAssignmentDialog(
            path=photos.firstOrNull { it.key == key }?.path.orEmpty(),
            currentJointId=report.photoJointIds[key],
            joints=report.joints,
            palette=palette,
            onDismiss={assigningPhotoKey=null},
            onAssign={jointId->
                update { current ->
                    current.copy(photoJointIds=if(jointId==null)current.photoJointIds-key
                        else current.photoJointIds+(key to jointId))
                }
                assigningPhotoKey=null
            }
        )
    }
    confirmRemoveId?.let { id ->
        AlertDialog(
            onDismissRequest={confirmRemoveId=null},
            title={Text("Eliminar registro de junta")},
            text={Text("¿Eliminar este registro? Las fotografías originales seguirán guardadas en sus carpetas.")},
            confirmButton={TextButton(onClick={
                update{it.copy(joints=it.joints.filterNot{j->j.id==id},
                    photoJointIds=it.photoJointIds.filterValues{jid->jid!=id})}
                confirmRemoveId=null
            }){Text("Eliminar")}},
            dismissButton={TextButton(onClick={confirmRemoveId=null}){Text("Cancelar")}}
        )
    }
}

// Se usa LocalContext al nivel de la pantalla, sin capturar un Context global.
@Composable
private fun VtGeneralFields(
    report: VtReport,palette: LegacyPalette,onUpdate:(VtReport)->Unit
) {
    var advanced by remember(report.folderId) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Datos generales",color=palette.text,fontWeight=FontWeight.Bold,fontSize=18.sp)
        Text("Rellena una sola vez los datos comunes a todas las juntas y fotografías.",
            color=palette.muted,fontSize=11.sp)
        VtInput("Número de informe",report.number){onUpdate(report.copy(number=it))}
        VtInput("Revisión",report.revision){onUpdate(report.copy(revision=it))}
        VtInput("Fecha",report.reportDate){onUpdate(report.copy(reportDate=it))}
        VtInput("Elaborado por",report.preparedBy){onUpdate(report.copy(preparedBy=it))}
        VtInput("Cliente",report.client){onUpdate(report.copy(client=it))}
        VtInput("Proyecto",report.project){onUpdate(report.copy(project=it))}
        Spacer(Modifier.height(8.dp))
        Text("Norma y criterio de aceptación",color=palette.text,fontWeight=FontWeight.Bold,fontSize=15.sp)
        VtInput("Norma de referencia",report.norm){onUpdate(report.copy(norm=it))}
        VtInput("Criterio de aceptación aplicable",report.acceptanceCriteria){
            onUpdate(report.copy(acceptanceCriteria=it))
        }
        TextButton(
            onClick={advanced=!advanced},
            modifier=Modifier.fillMaxWidth()
        ) {
            Text(if(advanced) "Ocultar parámetros adicionales ▲" else "Mostrar parámetros técnicos adicionales ▼")
        }
        if (advanced) {
        VtInput("Lugar del ensayo",report.testLocation){onUpdate(report.copy(testLocation=it))}
        VtInput("Contratista",report.contractor){onUpdate(report.copy(contractor=it))}
        VtInput("Fiscalizador",report.supervisor){onUpdate(report.copy(supervisor=it))}
        VtInput("Referencia",report.reference){onUpdate(report.copy(reference=it))}
        VtInput("Soldadores y estampas",report.welders){onUpdate(report.copy(welders=it))}
        Spacer(Modifier.height(8.dp))
        Text("Parámetros técnicos",color=palette.text,fontWeight=FontWeight.Bold,fontSize=16.sp)
        VtInput("Técnica de inspección",report.technique){onUpdate(report.copy(technique=it))}
        VtInput("Equipos / herramientas",report.equipment){onUpdate(report.copy(equipment=it))}
        VtInput("Iluminación",report.illumination){onUpdate(report.copy(illumination=it))}
        VtInput("Temperatura",report.temperature){onUpdate(report.copy(temperature=it))}
        VtInput("Material base",report.material){onUpdate(report.copy(material=it))}
        VtInput("Lote",report.batch){onUpdate(report.copy(batch=it))}
        VtInput("Proceso de soldadura",report.process){onUpdate(report.copy(process=it))}
        VtInput("WPS",report.wps){onUpdate(report.copy(wps=it))}
        }
        Spacer(Modifier.height(8.dp))
        Text("Observaciones y firmas",color=palette.text,fontWeight=FontWeight.Bold,fontSize=16.sp)
        VtInput("Observación general",report.generalNotes,true){
            onUpdate(report.copy(generalNotes=it))
        }
        VtInput("Inspeccionado por",report.inspectedBy){onUpdate(report.copy(inspectedBy=it))}
        VtInput("Revisado por",report.reviewedBy){onUpdate(report.copy(reviewedBy=it))}
        VtInput("Aprobado por",report.approvedBy){onUpdate(report.copy(approvedBy=it))}
        Text("La app nunca marca una junta como aceptada automáticamente.",
            color=palette.muted,fontSize=11.sp)
    }
}

@Composable
private fun VtInput(
    label:String,value:String,multiline:Boolean=false,numeric:Boolean=false,onChange:(String)->Unit
) {
    OutlinedTextField(
        value=value,onValueChange=onChange,label={Text(label)},
        modifier=Modifier.fillMaxWidth(),
        singleLine=!multiline,minLines=if(multiline)3 else 1,
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
            keyboardType=if(numeric) androidx.compose.ui.text.input.KeyboardType.Decimal
                else androidx.compose.ui.text.input.KeyboardType.Text
        ),
        textStyle=MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun VtJointEditDialog(
    value: VtJoint,palette: LegacyPalette,onDismiss:()->Unit,onSave:(VtJoint)->Unit
) {
    var draft by remember(value.id) { mutableStateOf(value) }
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize(),color=palette.bg) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick=onDismiss){Text("‹ Atrás")}
                    Text("Editar junta ${draft.number}",modifier=Modifier.weight(1f),
                        color=palette.text,fontWeight=FontWeight.Bold)
                    Button(onClick={onSave(draft)}){Text("Guardar")}
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal=15.dp,vertical=8.dp),
                    verticalArrangement=Arrangement.spacedBy(9.dp)){
                    VtInput("Código de junta",draft.number){draft=draft.copy(number=it)}
                    VtInput("Elemento",draft.element){draft=draft.copy(element=it)}
                    VtInput("Tipo de junta (T, B, etc.)",draft.jointType){draft=draft.copy(jointType=it)}
                    VtInput("Longitud total (m)",draft.totalLengthM,numeric=true){draft=draft.copy(totalLengthM=it)}
                    VtInput("Longitud inspeccionada (m)",draft.inspectedLengthM,numeric=true){
                        draft=draft.copy(inspectedLengthM=it)
                    }
                    VtInput("Estampa del soldador",draft.welderStamp){draft=draft.copy(welderStamp=it)}
                    Text("Evaluación",color=palette.text,fontWeight=FontWeight.SemiBold)
                    VtOptions(listOf("TOTAL","PARCIAL"),draft.evaluation,palette){
                        draft=draft.copy(evaluation=it)
                    }
                    VtInput("Defecto observado (código / N/A)",draft.defect){
                        draft=draft.copy(defect=it)
                    }
                    Text("Resultado (decisión del inspector)",color=palette.text,
                        fontWeight=FontWeight.SemiBold)
                    VtOptions(listOf("PENDIENTE","ACEPTAR","REPARAR","RECHAZAR"),
                        draft.result,palette){draft=draft.copy(result=it)}
                    VtInput("Reinspección",draft.reinspection){
                        draft=draft.copy(reinspection=it)
                    }
                    VtInput("Observaciones de la junta",draft.observations,true){
                        draft=draft.copy(observations=it)
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }
    }
}

@Composable
private fun VtOptions(
    options:List<String>,selected:String,palette:LegacyPalette,onSelect:(String)->Unit
) {
    Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
        options.chunked(2).forEach { part ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                part.forEach { option ->
                    FilterChip(
                        selected=selected==option,
                        onClick={onSelect(option)},
                        label={Text(option,fontSize=11.sp)},
                        modifier=Modifier.weight(1f)
                    )
                }
                if(part.size==1)Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun VtPhotoAssignmentDialog(
    path:String,currentJointId:String?,joints:List<VtJoint>,palette:LegacyPalette,
    onDismiss:()->Unit,onAssign:(String?)->Unit
) {
    AlertDialog(
        onDismissRequest=onDismiss,
        title={Text("Asociar foto a una junta")},
        text={
            Column(Modifier.fillMaxWidth().heightIn(max=460.dp)
                .verticalScroll(rememberScrollState())) {
                Text("La imagen no se duplica; solo se guarda su relación con el registro.",
                    color=palette.muted,fontSize=11.sp)
                Spacer(Modifier.height(9.dp))
                Row(Modifier.fillMaxWidth().clickable{onAssign(null)},
                    verticalAlignment=Alignment.CenterVertically){
                    RadioButton(selected=currentJointId==null,onClick={onAssign(null)})
                    Text("Sin asociación (usar carpeta)",color=palette.text)
                }
                joints.forEach { joint ->
                    Row(Modifier.fillMaxWidth().clickable{onAssign(joint.id)},
                        verticalAlignment=Alignment.CenterVertically){
                        RadioButton(selected=currentJointId==joint.id,onClick={onAssign(joint.id)})
                        Text("${joint.number} · ${joint.element}",color=palette.text,
                            maxLines=2)
                    }
                }
            }
        },
        confirmButton={TextButton(onClick=onDismiss){Text("Cerrar")}}
    )
}
