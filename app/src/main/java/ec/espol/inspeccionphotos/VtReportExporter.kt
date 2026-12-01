package ec.espol.inspeccionphotos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.min

/** PDF VT técnico de extensión dinámica.
 * Basado en las secciones del formulario de inspección visual de soldadura suministrado:
 * datos generales, parámetros, elementos y juntas, evidencia y firmas.
 * No emite conformidad normativa automática: conserva el criterio del inspector.
 */
object VtReportExporter {
    /** Detiene la generación de vista previa al intentar iniciar la página siguiente. */
    private class PreviewFinished : RuntimeException()
    private const val PAGE_W = 842
    private const val PAGE_H = 595
    private const val LEFT = 27f
    private const val RIGHT = 815f
    private const val BOTTOM = 560f
    private val darkBlue = Color.rgb(21, 60, 92)
    private val softBlue = Color.rgb(231, 239, 247)
    private val midGray = Color.rgb(100, 113, 125)
    private val lineGray = Color.rgb(176, 187, 195)

    fun createPdf(
        context: Context,
        folder: Inspection,
        report: VtReport,
        companyName: String = "",
        logoPath: String = "",
        maxPreviewPages: Int? = null
    ): File {
        val evidence = VtEvidenceCollector.collect(folder)
        val dest = File(File(context.cacheDir, "exports").apply { mkdirs() },
            "VT_${safe(report.number.ifBlank { folder.name })}_${System.currentTimeMillis()}.pdf")
        val pdf = PdfDocument()
        val headerFont = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkBlue; textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelFont = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkBlue; textSize = 8.7f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyFont = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 42, 51); textSize = 8.7f }
        val tinyFont = Paint(bodyFont).apply { textSize = 7.2f }
        val tableFont = Paint(bodyFont).apply { textSize = 6.9f }
        val tableBold = Paint(tableFont).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lineGray; strokeWidth = .6f; style = Paint.Style.STROKE }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = softBlue; style = Paint.Style.FILL }
        var page: PdfDocument.Page? = null
        var pageNo = 0
        var y = 0f

        fun canvas(): android.graphics.Canvas = requireNotNull(page).canvas
        fun heading(text: String) {
            canvas().drawRect(LEFT, y, RIGHT, y + 19f, fill)
            canvas().drawRect(LEFT, y, RIGHT, y + 19f, border)
            canvas().drawText(text.uppercase(Locale.getDefault()).take(110), LEFT + 7f, y + 13f, labelFont)
            y += 26f
        }
        fun endPage() {
            val active = page ?: return
            val c = active.canvas
            c.drawLine(LEFT, PAGE_H - 30f, RIGHT, PAGE_H - 30f, border)
            c.drawText("INFORME VT · ${report.number.ifBlank { "SIN NÚMERO" }} · REVISIÓN ${report.revision}",
                LEFT + 2f, PAGE_H - 17f, tinyFont)
            val pageText = "Página $pageNo"
            c.drawText(pageText, RIGHT - tinyFont.measureText(pageText), PAGE_H - 17f, tinyFont)
            pdf.finishPage(active)
            page = null
        }
        fun beginPage(section: String) {
            // Renderiza exactamente las primeras páginas del documento final, sin
            // procesar el resto de cientos o miles de fotografías en la vista previa.
            if (maxPreviewPages != null && pageNo >= maxPreviewPages.coerceAtLeast(1)) {
                throw PreviewFinished()
            }
            endPage()
            pageNo++
            val current = pdf.startPage(
                PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create()
            )
            page = current
            val c = current.canvas
            c.drawColor(Color.WHITE)
            c.drawRect(LEFT, 20f, RIGHT, 62f, border)
            if (logoPath.isNotBlank()) {
                runCatching {
                    val logo = ImageOrientationUtils.decodeOrientedBitmap(File(logoPath), 380)
                    logo?.let {
                        val width = 82f
                        val height = 33f
                        val rw = min(width, height * it.width / it.height.toFloat())
                        val rh = min(height, width * it.height / it.width.toFloat())
                        val dx = LEFT + 5f + (width - rw) / 2
                        val dy = 24f + (height - rh) / 2
                        c.drawBitmap(it, null, android.graphics.RectF(dx, dy, dx + rw, dy + rh),
                            Paint(Paint.FILTER_BITMAP_FLAG))
                        it.recycle()
                    }
                }
            }
            val title = "INFORME DE INSPECCIÓN VISUAL DE SOLDADURA"
            c.drawText(title, LEFT + 115f, 37f, headerFont)
            c.drawText(
                if (companyName.isBlank()) "INSPECCION PHOTOS" else companyName.take(85),
                LEFT + 115f, 53f, tinyFont
            )
            val sectionText = section.take(60)
            c.drawText(sectionText, RIGHT - tinyFont.measureText(sectionText) - 7f, 73f, tinyFont)
            y = 87f
        }
        fun ensure(height: Float, section: String = "CONTINUACIÓN") {
            if (page == null || y + height > BOTTOM) beginPage(section)
        }
        fun fitText(text: String, width: Float, paint: Paint): String {
            if (paint.measureText(text) <= width) return text
            if (width <= 5f) return ""
            val suffix = "…"
            var end = text.length
            while (end > 0 && paint.measureText(text.take(end) + suffix) > width) end--
            return text.take(end) + suffix
        }
        fun wrap(text: String, width: Float, paint: Paint): List<String> {
            if (text.isEmpty()) return listOf("")
            val out = mutableListOf<String>()
            text.replace("\r", "").split("\n").forEach { paragraph ->
                if (paragraph.isBlank()) { out += ""; return@forEach }
                var current = ""
                paragraph.split(" ").forEach { word ->
                    if (word.isBlank()) return@forEach
                    val candidate = if (current.isBlank()) word else "$current $word"
                    if (paint.measureText(candidate) <= width) {
                        current = candidate
                    } else {
                        if (current.isNotBlank()) out += current
                        if (paint.measureText(word) <= width) current = word
                        else {
                            var part = ""
                            word.forEach { char ->
                                if (paint.measureText(part + char) > width && part.isNotEmpty()) {
                                    out += part; part = ""
                                }
                                part += char
                            }
                            current = part
                        }
                    }
                }
                if (current.isNotBlank()) out += current
            }
            return out.ifEmpty { listOf("") }
        }
        fun line(label: String, value: String, left: Float, top: Float, width: Float) {
            canvas().drawText(label, left + 3f, top + 12f, labelFont)
            val remaining = width - labelFont.measureText(label) - 12f
            if (remaining > 8f) canvas().drawText(
                fitText(value.ifBlank { "—" }, remaining, bodyFont),
                left + labelFont.measureText(label) + 8f, top + 12f, bodyFont
            )
        }
        fun metaRow(l1: String, v1: String, l2: String, v2: String) {
            ensure(25f, "IDENTIFICACIÓN")
            val mid = (LEFT + RIGHT) / 2
            canvas().drawRect(LEFT, y, RIGHT, y + 20f, border)
            canvas().drawLine(mid, y, mid, y + 20f, border)
            line(l1, v1, LEFT, y, mid - LEFT)
            line(l2, v2, mid, y, RIGHT - mid)
            y += 20f
        }
        fun note(label: String, text: String, newSection: String) {
            if (text.isBlank()) return
            ensure(23f, newSection)
            canvas().drawText(label, LEFT + 2f, y + 10f, labelFont)
            y += 14f
            wrap(text, RIGHT - LEFT - 12f, bodyFont).forEach { value ->
                ensure(15f, newSection)
                canvas().drawText(value, LEFT + 6f, y + 10f, bodyFont)
                y += 14f
            }
            y += 6f
        }
        val columns = floatArrayOf(40f, 58f, 88f, 48f, 48f, 61f, 67f, 68f, 63f, 67f, 180f)
        // The last column is flexible to fill the printable A4 landscape width.
        val totalColumns = columns.sum()
        val factor = (RIGHT - LEFT) / totalColumns
        val scaled = columns.map { it * factor }
        val tableHeads = listOf("JUNTA", "ELEMENTO", "TIPO", "L.TOTAL m", "L.VT m",
            "ESTAMPA", "EVALUACIÓN", "DEFECTO", "RESULTADO", "REINSPEC.", "OBSERVACIONES")
        fun tableHeader() {
            ensure(35f, "DATOS DE INTERPRETACIÓN (CONT.)")
            canvas().drawRect(LEFT, y, RIGHT, y + 30f, fill)
            var x = LEFT
            tableHeads.forEachIndexed { i, title ->
                val width = scaled[i]
                canvas().drawRect(x, y, x + width, y + 30f, border)
                val words = wrap(title, width - 6f, tableBold).take(3)
                words.forEachIndexed { j, part ->
                    canvas().drawText(part, x + 3f, y + 11f + j * 8f, tableBold)
                }
                x += width
            }
            y += 30f
        }
        fun tableRow(joint: VtJoint, index: Int) {
            val values = listOf(
                joint.number.ifBlank { "J${index + 1}" },
                joint.element,
                joint.jointType,
                joint.totalLengthM,
                joint.inspectedLengthM,
                joint.welderStamp,
                joint.evaluation,
                joint.defect,
                joint.result,
                joint.reinspection,
                joint.observations
            )
            val wrapped = values.mapIndexed { i, v ->
                wrap(v.ifBlank { "—" }, scaled[i] - 6f, tableFont)
            }
            // Observaciones completas se incluyen de nuevo en el anexo; la tabla muestra
            // un máximo de 4 líneas para no crear filas excesivamente altas.
            val rows = wrapped.maxOf { min(it.size, 4) }
            val height = (rows * 9f + 9f).coerceAtLeast(25f)
            if (page == null || y + height > BOTTOM) {
                beginPage("DATOS DE INTERPRETACIÓN (CONT.)")
                tableHeader()
            }
            var x = LEFT
            val c = canvas()
            wrapped.forEachIndexed { i, lines ->
                val w = scaled[i]
                c.drawRect(x, y, x + w, y + height, border)
                lines.take(4).forEachIndexed { j, str ->
                    c.drawText(fitText(str, w - 5f, tableFont), x + 3f, y + 11f + j * 9f, tableFont)
                }
                x += w
            }
            y += height
        }
        fun imageBox(e: VtEvidence, index: Int, x: Float, top: Float, width: Float, height: Float) {
            val c = canvas()
            c.drawRect(x, top, x + width, top + height, border)
            val file = File(e.path)
            val imgTop = top + 20f
            val imgHeight = height - 56f
            if (file.exists() && file.length() > 0L) {
                runCatching {
                    val bitmap = ImageOrientationUtils.decodeOrientedBitmap(file, 800)
                    if (bitmap != null) {
                        val bw = bitmap.width.toFloat()
                        val bh = bitmap.height.toFloat()
                        val ratio = min((width - 12f) / bw, (imgHeight - 6f) / bh)
                        val iw = bw * ratio
                        val ih = bh * ratio
                        val target = android.graphics.RectF(
                            x + (width - iw) / 2f, imgTop + (imgHeight - ih) / 2f,
                            x + (width + iw) / 2f, imgTop + (imgHeight + ih) / 2f
                        )
                        c.drawBitmap(bitmap, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
                        bitmap.recycle()
                    } else c.drawText("No se pudo abrir esta fotografía", x + 8f, imgTop + 30f, tinyFont)
                }.onFailure { c.drawText("Foto no disponible", x + 8f, imgTop + 30f, tinyFont) }
            } else {
                c.drawText("Archivo no disponible", x + 8f, imgTop + 30f, tinyFont)
            }
            val jointId = report.photoJointIds[e.key] ?: report.photoJointIds[e.path]
            val joint = report.joints.firstOrNull { it.id == jointId }
            val descriptor = if (joint != null) " · Junta ${joint.number.ifBlank { joint.element }}" else ""
            c.drawText(fitText("FOTO ${index + 1}$descriptor · ${e.photo.name}",width - 12f,tableBold),
                x + 6f,top + 12f,tableBold)
            val notes = listOf(e.folderPath, e.photo.observation).filter { it.isNotBlank() }.joinToString(" · ")
            val wrapped = wrap(notes,width - 12f,tinyFont)
            wrapped.take(2).forEachIndexed { n, part ->
                c.drawText(fitText(part,width - 10f,tinyFont), x+6f, top+height-24f+n*10f,tinyFont)
            }
        }

        try {
            try {
                beginPage("IDENTIFICACIÓN Y PARÁMETROS")
            heading("Datos generales del informe")
            metaRow("INFORME N°:", report.number, "REVISIÓN:", report.revision)
            metaRow("FECHA:", report.reportDate, "ELABORADO POR:", report.preparedBy)
            metaRow("CLIENTE:", report.client, "CONTRATISTA:", report.contractor)
            metaRow("PROYECTO:", report.project, "LUGAR:", report.testLocation)
            metaRow("FISCALIZADOR:", report.supervisor, "SOLDADORES:", report.welders)
            note("REFERENCIA:", report.reference, "IDENTIFICACIÓN")
            heading("Parámetros de inspección")
            metaRow("NORMA:", report.norm, "ACEPTACIÓN:", report.acceptanceCriteria)
            metaRow("TÉCNICA:", report.technique, "ILUMINACIÓN:", report.illumination)
            metaRow("EQUIPOS:", report.equipment, "TEMPERATURA:", report.temperature)
            metaRow("MATERIAL:", report.material, "LOTE:", report.batch)
            metaRow("PROCESO:", report.process, "WPS:", report.wps)
            ensure(34f,"DATOS DE INTERPRETACIÓN")
            heading("Datos de interpretación de elementos inspeccionados")
            tableHeader()
            if (report.joints.isEmpty()) {
                ensure(24f)
                canvas().drawText("No se han registrado juntas. Agrega juntas desde Inspeccion Photos.",
                    LEFT+8f,y+13f,bodyFont)
                y += 26f
            } else {
                report.joints.forEachIndexed { index,joint -> tableRow(joint,index) }
            }

            if (report.generalNotes.isNotBlank() || folder.generalObs.isNotBlank()) {
                beginPage("OBSERVACIONES GENERALES")
                heading("Observaciones generales")
                note("DESCRIPCIÓN DEL INSPECTOR:", report.generalNotes, "OBSERVACIONES GENERALES")
                if (folder.generalObs.isNotBlank()) {
                    note("OBSERVACIÓN DE CARPETA:", folder.generalObs, "OBSERVACIONES GENERALES")
                }
            }

            if (evidence.isNotEmpty()) {
                beginPage("ANEXO FOTOGRÁFICO · ${evidence.size} EVIDENCIAS")
                heading("Registro fotográfico de inspección")
                val gap = 12f
                val width = (RIGHT - LEFT - gap) / 2f
                val cardHeight = 205f
                evidence.forEachIndexed { index, e ->
                    if (index > 0 && index % 4 == 0) {
                        beginPage("ANEXO FOTOGRÁFICO (CONT.)")
                        heading("Registro fotográfico (continuación)")
                    }
                    val inPage = index % 4
                    val x = if (inPage % 2 == 0) LEFT else LEFT + width + gap
                    val row = inPage / 2
                    val top = 115f + row * (cardHeight + 12f)
                    imageBox(e,index,x,top,width,cardHeight)
                    y = top + cardHeight + 10f
                }
            }
            // Todas las observaciones extensas, sin truncarlas por el espacio de las fotos.
            val observedPhotos = evidence.filter { it.photo.observation.isNotBlank() }
            val observedJoints = report.joints.filter { it.observations.isNotBlank() }
            if (observedPhotos.isNotEmpty() || observedJoints.isNotEmpty()) {
                beginPage("ANEXO DE OBSERVACIONES")
                heading("Observaciones específicas")
                observedJoints.forEachIndexed { idx, j ->
                    note("JUNTA ${j.number.ifBlank { "${idx+1}" }} · ${j.element}",j.observations,"OBSERVACIONES DE JUNTAS")
                }
                observedPhotos.forEach { e ->
                    val joint = report.joints.firstOrNull { it.id == (report.photoJointIds[e.key] ?: report.photoJointIds[e.path]) }
                    val label = listOf(e.photo.name,e.folderPath,joint?.number.orEmpty())
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    note(label,e.photo.observation,"OBSERVACIONES DE FOTOGRAFÍAS")
                }
            }
            beginPage("CIERRE Y FIRMAS")
            heading("Conclusiones y validación")
            val evaluated = report.joints.count { it.result != "PENDIENTE" }
            metaRow("JUNTAS REGISTRADAS:",report.joints.size.toString(),
                "JUNTAS EVALUADAS:",evaluated.toString())
            metaRow("FOTOGRAFÍAS:",evidence.size.toString(),
                "PENDIENTES:",(report.joints.size-evaluated).toString())
            y += 25f
            note("OBSERVACIÓN FINAL:",report.generalNotes.ifBlank { "Sin observaciones finales registradas." },
                "CIERRE")
            y += 40f
            ensure(110f,"FIRMAS")
            val signatures = listOf("INSPECCIONADO POR" to report.inspectedBy,
                "REVISADO POR" to report.reviewedBy,"APROBADO POR" to report.approvedBy)
            val cellW = (RIGHT-LEFT)/3
            signatures.forEachIndexed { i,(title,name) ->
                val x=LEFT+i*cellW
                val sy=y
                canvas().drawLine(x+18f,sy+49f,x+cellW-18f,sy+49f,border)
                canvas().drawText(fitText(name.ifBlank { "Sin registrar" },cellW-24f,bodyFont),
                    x+17f,sy+65f,bodyFont)
                canvas().drawText(title,x+17f,sy+80f,labelFont)
            }
            y += 100f
            note("NOTA:", "Este documento registra las observaciones y decisiones del inspector. La aplicación no determina automáticamente el cumplimiento de normas técnicas ni sustituye una inspección acreditada.", "CIERRE")
            } catch (_: PreviewFinished) {
                // PdfDocument conserva las páginas reales ya generadas.
            }
            endPage()
            FileOutputStream(dest).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        return dest
    }
    private fun safe(input: String):String=input.replace(Regex("[^A-Za-z0-9._-]"),"_").take(60).ifBlank { "Informe" }
}
