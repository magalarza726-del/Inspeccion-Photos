package ec.espol.inspeccionphotos.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ec.espol.inspeccionphotos.VtReport

/**
 * Editor exclusivo de las celdas del informe oficial de inspección visual.
 * Las referencias son exactamente las del Excel A1:AJ138. Aquí no aparecen
 * campos ajenos al formulario suministrado.
 */
@Composable
fun VtOfficialFieldsScreen(
    report: VtReport,
    palette: LegacyPalette,
    onUpdate: (VtReport) -> Unit
) {
    var section by remember(report.folderId) { mutableStateOf(0) }
    fun updateCell(ref: String, value: String) {
        onUpdate(report.copy(officialCells = report.officialCells + (ref to value)))
    }
    @Composable fun standardField(name: String, value: String, update: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = update,
            label = { Text(name) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall
        )
    }
    @Composable fun excelField(ref: String, title: String, fallback: String = "") {
        standardField(title, report.officialCells[ref] ?: fallback) { updateCell(ref, it) }
    }
    @Composable fun excelSwitch(ref: String, title: String) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, color = palette.text, fontSize = 12.sp,
                modifier = Modifier.weight(1f))
            Switch(
                checked = report.officialCells[ref] in listOf("√", "X", "✓"),
                onCheckedChange = { updateCell(ref, if (it) "√" else "") }
            )
        }
    }
    val titles = listOf(
        "Identificación",
        "Inspección",
        "Elemento",
        "Junta y detalle",
        "Observaciones y firmas"
    )
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = section,
            edgePadding = 6.dp,
            containerColor = palette.surface,
            contentColor = palette.blue
        ) {
            titles.forEachIndexed { index, name ->
                Tab(selected = section == index, onClick = { section = index }) {
                    Text(name, modifier = Modifier.padding(10.dp), fontSize = 11.sp)
                }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Celdas del informe oficial VT", color = palette.text,
                fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Solo se rellenan los campos existentes del Excel. El documento conserva las dos primeras páginas sin rediseño.",
                color = palette.muted, fontSize = 11.sp)
            when (section) {
                0 -> {
                    standardField("ELABORADO POR", report.preparedBy) {
                        onUpdate(report.copy(preparedBy = it))
                    }
                    standardField("INFORME No.", report.number) {
                        onUpdate(report.copy(number = it))
                    }
                    standardField("FECHA", report.reportDate) {
                        onUpdate(report.copy(reportDate = it))
                    }
                    standardField("REVISIÓN No.", report.revision) {
                        onUpdate(report.copy(revision = it))
                    }
                    standardField("CLIENTE", report.client) {
                        onUpdate(report.copy(client = it))
                    }
                    standardField("PROYECTO", report.project) {
                        onUpdate(report.copy(project = it))
                    }
                    standardField("LUGAR DE ENSAYO", report.testLocation) {
                        onUpdate(report.copy(testLocation = it))
                    }
                    standardField("CONTRATISTA", report.contractor) {
                        onUpdate(report.copy(contractor = it))
                    }
                    standardField("FISCALIZADOR", report.supervisor) {
                        onUpdate(report.copy(supervisor = it))
                    }
                    excelField("G16", "SOLDADOR 1")
                    excelField("W16", "C.I. SOLDADOR 1")
                    excelField("AG16", "ESTAMPA Nº SOLDADOR 1")
                    excelField("G17", "SOLDADOR 2")
                    excelField("W17", "C.I. SOLDADOR 2")
                    excelField("AG17", "ESTAMPA Nº SOLDADOR 2")
                    standardField("REFERENCIA", report.reference) {
                        onUpdate(report.copy(reference = it))
                    }
                }
                1 -> {
                    Text("PARÁMETROS DE INSPECCIÓN", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    standardField("NORMA DE REFERENCIA", report.norm) {
                        onUpdate(report.copy(norm = it))
                    }
                    standardField("CRITERIO DE ACEPTACIÓN", report.acceptanceCriteria) {
                        onUpdate(report.copy(acceptanceCriteria = it))
                    }
                    Text("TÉCNICA DE INSPECCIÓN VISUAL", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    excelSwitch("K25", "Inspección Visual Directa")
                    excelSwitch("K27", "Inspección Visual Remota")
                    Text("HERRAMIENTAS Y EQUIPOS DE MEDICIÓN", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    excelSwitch("R25", "Galga")
                    excelSwitch("R27", "Vernier")
                    excelSwitch("Z25", "Lupa de mano")
                    excelSwitch("Z27", "Flexómetro")
                    excelSwitch("AI25", "Otros: Linterna")
                    excelSwitch("AI27", "Luz Natural")
                    Text("ILUMINACIÓN", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    excelSwitch("E31", "Luz Visible")
                    excelSwitch("E33", "Luz Negra")
                    excelField("N31", "Intensidad de Luz Visible")
                    excelField("N33", "Intensidad de Luz Negra")
                    standardField("Temperatura", report.temperature) {
                        onUpdate(report.copy(temperature = it))
                    }
                    Text("EQUIPOS AUXILIARES", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    excelField("S33", "DESCRIPCIÓN (equipo 1)")
                    excelField("AA33", "MARCA (equipo 1)")
                    excelField("AF33", "MODELO (equipo 1)")
                    excelField("S35", "DESCRIPCIÓN (equipo 2)")
                    excelField("AA35", "MARCA (equipo 2)")
                    excelField("AF35", "MODELO (equipo 2)")
                }
                2 -> {
                    Text("DESCRIPCIÓN DEL ELEMENTO EXAMINADO", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    excelField("A39", "ELEMENTO INSPECCIONADO")
                    standardField("MATERIAL BASE", report.material) {
                        onUpdate(report.copy(material = it))
                    }
                    standardField("Nº LOTE (fila 1)", report.batch) {
                        onUpdate(report.copy(batch = it))
                    }
                    excelField("T39", "TIPO DE JUNTA (fila 1)")
                    standardField("PROCESO (fila 1)", report.process) {
                        onUpdate(report.copy(process = it))
                    }
                    standardField("WPS (fila 1)", report.wps) {
                        onUpdate(report.copy(wps = it))
                    }
                    excelField("N40", "Nº LOTE (fila 2)")
                    excelField("T40", "TIPO DE JUNTA (fila 2)")
                    excelField("Z40", "PROCESO (fila 2)")
                    excelField("AE40", "WPS (fila 2)")
                    Text("CONDICIÓN DE SUPERFICIE", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    excelSwitch("N43", "GRATEADO")
                    excelSwitch("T43", "ESMERILADO")
                    excelSwitch("Z43", "OTROS")
                    excelField("AB42", "UBICACIÓN DEL ENSAYO")
                }
                3 -> {
                    Text("ESQUEMA DE LA JUNTA", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    Text("Se conservan los esquemas y logos originales de la página 2.",
                        color = palette.muted, fontSize = 11.sp)
                    excelField("Z92", "DENOMINACIÓN")
                    excelField("Z96", "Material de aporte: SAW")
                    excelField("Z97", "Material de aporte: EM12K")
                    excelField("Z98", "Material de aporte: FCAW")
                    excelField("Z99", "Material de aporte: E71T-1C")
                    excelField("AE96", "Nº De Lote (SAW)")
                    excelField("AE98", "Nº De Lote (FCAW)")
                    excelField("Z102", "Estado Superficial")
                    excelField("AE102", "Extensión de ensayo: T")
                    excelField("AE103", "Extensión de ensayo: B")
                    Text("DETALLE DE INSPECCIÓN", color = palette.text,
                        fontWeight = FontWeight.SemiBold)
                    Text("Las cuatro filas de la página 2 se rellenan con las juntas registradas. Para conservar una anotación oficial específica, puedes editar su celda original.",
                        fontSize = 11.sp, color = palette.muted)
                    listOf(120, 123, 126, 129).forEachIndexed { index,row ->
                        Text("ITEM ${index + 1}", color = palette.text,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        excelField("F$row", "FECHA (ítem ${index + 1})")
                        excelField("K$row", "DESIGNACIÓN ELEMENTO (ítem ${index + 1})")
                        excelField("S$row", "ACEPTAR (√ / −)")
                        excelField("X$row", "RECHAZAR (√ / −)")
                        excelField("AC$row", "OBSERVACIONES (ítem ${index + 1})")
                    }
                }
                else -> {
                    Text("OBSERVACIONES:",color=palette.text,
                        fontWeight=FontWeight.SemiBold)
                    OutlinedTextField(
                        value=report.generalNotes,
                        onValueChange={onUpdate(report.copy(generalNotes=it))},
                        label={Text("OBSERVACIONES")},
                        minLines=3,
                        modifier=Modifier.fillMaxWidth()
                    )
                    Text("INSPECCIONADO POR:",color=palette.text,
                        fontWeight=FontWeight.SemiBold)
                    standardField("Nombre",report.inspectedBy) {
                        onUpdate(report.copy(inspectedBy=it))
                    }
                    standardField("Cargo / acreditación",report.inspectedRole) {
                        onUpdate(report.copy(inspectedRole=it))
                    }
                    standardField("Fecha",report.inspectedDate.ifBlank{report.reportDate}) {
                        onUpdate(report.copy(inspectedDate=it))
                    }
                    Text("REVISADO POR:",color=palette.text,
                        fontWeight=FontWeight.SemiBold)
                    standardField("Nombre",report.reviewedBy) {
                        onUpdate(report.copy(reviewedBy=it))
                    }
                    standardField("Cargo / empresa",report.reviewedRole) {
                        onUpdate(report.copy(reviewedRole=it))
                    }
                    standardField("Fecha",report.reviewedDate.ifBlank{report.reportDate}) {
                        onUpdate(report.copy(reviewedDate=it))
                    }
                    Text("APROBADO POR:",color=palette.text,
                        fontWeight=FontWeight.SemiBold)
                    standardField("Nombre",report.approvedBy) {
                        onUpdate(report.copy(approvedBy=it))
                    }
                    standardField("Cargo / empresa",report.approvedRole) {
                        onUpdate(report.copy(approvedRole=it))
                    }
                    standardField("Fecha",report.approvedDate.ifBlank{report.reportDate}) {
                        onUpdate(report.copy(approvedDate=it))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}
