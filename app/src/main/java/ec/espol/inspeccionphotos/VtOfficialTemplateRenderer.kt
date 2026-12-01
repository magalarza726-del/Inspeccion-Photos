package ec.espol.inspeccionphotos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.ceil
import kotlin.math.min

/**
 * Las dos primeras páginas se dibujan A4 VERTICAL desde la geometría original
 * del archivo de inspección visual (hoja NUEVO, A1:AJ138).
 *
 * Geometría: ancho de las 36 columnas y altura exacta de las filas;
 * textos/cabeceras, celdas combinadas, bordes y casillas del XLSX.
 * No dibujar encabezados o bloques ajenos al informe oficial.
 */
internal object VtOfficialTemplateRenderer {
    const val PAGE_W = 595
    const val PAGE_H = 842
    private const val MARGIN_X = 28.346f
    private const val MARGIN_Y = 25.512f
    private var cached: JSONObject? = null
    private val black = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = .65f
        strokeCap = Paint.Cap.SQUARE
    }

    private fun layout(context: Context): JSONObject {
        cached?.let { return it }
        val encoded = context.assets.open("vt_official/layout.b64").bufferedReader().use { it.readText().trim() }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val json = GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
        return JSONObject(json).also { cached = it }
    }

    fun pageCount(context: Context): Int = layout(context).getJSONArray("pages").length()

    /** Compartir la misma plantilla y el mismo mapeo con el exportador Excel. */
    internal fun template(context: Context, report: VtReport? = null): JSONObject =
        if(report==null) layout(context)
        else VtCompactTemplate.forReport(layout(context),report.showInspectionDetail)

    internal fun value(ref: String, report: VtReport, page: Int, totalPages: Int): String? =
        field(ref, report, page, totalPages)


    private fun offsets(values: JSONArray): FloatArray {
        val array = FloatArray(values.length() + 1)
        for (i in 0 until values.length()) array[i + 1] = array[i] + values.getDouble(i).toFloat()
        return array
    }

    private fun originalKey(key: String): String {
        val match = Regex("^([A-Z]+)([0-9]+)$").matchEntire(key) ?: return key
        val row = match.groupValues[2].toInt()
        return if (row in 69..138) "${match.groupValues[1]}${row - 68}" else key
    }

    /**
     * Cada casilla tiene la MISMA referencia de la plantilla maestra. Cuando
     * un campo no ha sido rellenado permanece vacío, no se copia el cliente
     * ni los datos de una inspección distinta.
     */
    private fun field(ref: String, report: VtReport, pageNo: Int, totalPages: Int): String? {
        report.officialCells[ref]?.let { return it }
        val original = originalKey(ref)
        report.officialCells[original]?.let { return it }

        val row = Regex("[0-9]+$").find(ref)?.value?.toIntOrNull() ?: 0
        val column = ref.takeWhile { it.isLetter() }
        val rowNorm = if (row in 69..138) row - 68 else row

        if (row in 50..63) {
            val j = report.joints.getOrNull(rowNorm - 50)
            if (j == null) return ""
            return when (column) {
                "A" -> j.number
                "C" -> j.element
                "F" -> j.jointType
                "I" -> j.totalLengthM
                "K" -> j.inspectedLengthM
                "M" -> j.welderStamp
                "P" -> if (j.evaluation.equals("PARCIAL", true)) "√" else "−"
                "R" -> if (j.evaluation.equals("TOTAL", true)) "√" else "−"
                "T" -> j.defect
                "W" -> if (j.result == "REPARAR") "√" else "−"
                "Z" -> if (j.result == "ACEPTAR") "OK" else "−"
                "AC" -> j.reinspection
                "AF" -> j.observations
                else -> null
            }
        }
        if (row in listOf(120, 123, 126, 129)) {
            val number = (row - 120) / 3
            val j1 = report.joints.getOrNull(number * 2)
            val j2 = report.joints.getOrNull(number * 2 + 1)
            val group = listOfNotNull(j1, j2)
            if (group.isEmpty()) return ""
            val accepted = group.all { it.result == "ACEPTAR" }
            return when (column) {
                "A" -> (number + 1).toString()
                "F" -> report.reportDate
                "K" -> "${j1?.element.orEmpty()}, ${group.joinToString(" Y ") { it.number }}".trim(',', ' ')
                "S" -> if (accepted) "√" else "−"
                "X" -> if (accepted) "−" else if (group.any { it.result != "PENDIENTE" }) "√" else "−"
                "AC" -> group.map { it.observations }.filter { it.isNotBlank() }.joinToString("; ")
                else -> null
            }
        }
        return when (original) {
            "G10" -> report.preparedBy
            "AB10" -> report.number
            "G11" -> report.reportDate
            "AB11" -> report.revision
            "G12" -> report.client
            "AB12" -> "$pageNo de $totalPages"
            "G13" -> report.project
            "G14" -> report.testLocation
            "G15" -> report.contractor
            "AB15" -> report.supervisor
            "G16" -> report.welders.lineSequence().firstOrNull().orEmpty()
            "G17" -> report.welders.lineSequence().drop(1).firstOrNull().orEmpty()
            "G18" -> report.reference
            "I21" -> report.norm
            "X21" -> report.acceptanceCriteria
            "N35" -> report.temperature
            "A39" -> report.joints.firstOrNull()?.element.orEmpty()
            "H39" -> report.material
            "N39" -> report.batch
            "T39" -> report.joints.firstOrNull()?.jointType.orEmpty()
            "Z39" -> report.process
            "AE39" -> report.wps
            "A42" -> "JUNTAS SOLDADAS"
            "AB42" -> report.joints.firstOrNull()?.element.orEmpty()
            "Z92" -> report.officialCells["Z92"].orEmpty()
            else -> null
        }
    }

    /**
     * Dibuja el marco y el texto a escala del Excel: negro, blanco,
     * sin nuevas bandas azules ni tablas reformateadas.
     */
    fun draw(
        context: Context,
        canvas: Canvas,
        templatePage: Int,
        report: VtReport,
        reportPage: Int,
        totalPages: Int,
        headerOnly: Boolean = false
    ) {
        val spec = template(context,report)
        val pages = spec.getJSONArray("pages")
        val page = pages.getJSONObject(templatePage.coerceIn(0, pages.length() - 1))
        val xs = offsets(spec.getJSONArray("cols"))
        val ys = offsets(page.getJSONArray("rows"))
        val scaleX = (PAGE_W - 2 * MARGIN_X) / xs.last().coerceAtLeast(1f)
        val scaleY = (PAGE_H - 2 * MARGIN_Y) / ys.last().coerceAtLeast(1f)
        val headerBottom: Float = if (templatePage == 0) 0f else ys[19]
        val maxY = if (headerOnly) headerBottom else ys.last()
        val atlas = context.assets.open("vt_official/atlas.jpg").use {
            BitmapFactory.decodeStream(it)
        } ?: error("Falta el atlas de imágenes originales del informe VT")
        val restore = canvas.save()
        canvas.drawColor(Color.WHITE)
        canvas.translate(MARGIN_X, MARGIN_Y)
        canvas.scale(scaleX, scaleY)

        val fills = page.getJSONArray("fills")
        for (i in 0 until fills.length()) {
            val a = fills.getJSONArray(i)
            val c = a.getInt(0) - 1
            val r = a.getInt(1) - 1
            val last = (r + a.getInt(3)).coerceAtMost(ys.lastIndex)
            if (ys[r] >= maxY) continue
            val paint = Paint().apply { color = Color.parseColor("#" + a.getString(4)) }
            canvas.drawRect(xs[c], ys[r], xs[(c + a.getInt(2)).coerceAtMost(xs.lastIndex)], ys[last], paint)
        }

        val cells = page.getJSONArray("cells")
        // El XLSX contiene algunas líneas de cuadrícula intermedias dentro de
        // rangos fusionados. Dibujar esas líneas encima de la celda final
        // produce las celdas «descombinadas» observadas en el PDF anterior.
        // La geometría combinada del Excel es la autoridad: ocultar únicamente
        // los tramos INTERNOS, conservando los contornos oficiales.
        val merged = ArrayList<RectF>()
        for (i in 0 until cells.length()) {
            val c = cells.getJSONArray(i)
            if (c.getInt(3) <= 1 && c.getInt(4) <= 1) continue
            val col = c.getInt(1)-1
            val row = c.getInt(2)-1
            if (row !in 0 until ys.lastIndex || col !in 0 until xs.lastIndex) continue
            merged += RectF(xs[col], ys[row],
                xs[(col+c.getInt(3)).coerceAtMost(xs.lastIndex)],
                ys[(row+c.getInt(4)).coerceAtMost(ys.lastIndex)])
        }
        fun visiblePieces(horizontal: Boolean, axis: Float, from: Float, to: Float): List<Pair<Float,Float>> {
            var pieces = listOf(from to to)
            for (rect in merged) {
                val inside = if (horizontal) axis > rect.top + .08f && axis < rect.bottom - .08f
                             else axis > rect.left + .08f && axis < rect.right - .08f
                if (!inside) continue
                val cutStart = if (horizontal) rect.left else rect.top
                val cutEnd = if (horizontal) rect.right else rect.bottom
                pieces = pieces.flatMap { (l,r) ->
                    if (cutEnd <= l+.08f || cutStart >= r-.08f) listOf(l to r)
                    else buildList {
                        if (cutStart > l+.08f) add(l to minOf(r,cutStart))
                        if (cutEnd < r-.08f) add(maxOf(l,cutEnd) to r)
                    }
                }
                if (pieces.isEmpty()) break
            }
            return pieces
        }
        val borders = page.getJSONArray("lines")
        for (i in 0 until borders.length()) {
            val segment = borders.getJSONArray(i)
            val horizontal = segment.getString(0) == "h"
            val fixed = segment.getDouble(1).toFloat()
            val from = segment.getDouble(2).toFloat()
            val to = segment.getDouble(3).toFloat()
            if (horizontal && fixed > maxY + .05f) continue
            if (!horizontal && from >= maxY) continue
            stroke.strokeWidth = if (segment.getInt(4) >= 3) 1.7f else .75f
            for ((start,end) in visiblePieces(horizontal,fixed,from,
                    if (horizontal) to else minOf(to,maxY))) {
                if (end - start < .08f) continue
                if (horizontal) canvas.drawLine(start,fixed,end,fixed,stroke)
                else canvas.drawLine(fixed,start,fixed,end,stroke)
            }
        }


        // Reparar perímetros de celdas fusionadas que Excel divide en
        // pequeños segmentos: solo se reconstruye un lado si el archivo
        // original contiene trazos que cubren al menos la mitad de ese lado.
        data class LineSpec(val horizontal:Boolean,val axis:Float,
            val start:Float,val end:Float,val weight:Int)
        val sourceLines=(0 until borders.length()).map { n ->
            val segment=borders.getJSONArray(n)
            LineSpec(segment.getString(0)=="h",segment.getDouble(1).toFloat(),
                segment.getDouble(2).toFloat(),segment.getDouble(3).toFloat(),
                segment.getInt(4))
        }
        fun reinforce(horizontal:Boolean,axis:Float,start:Float,end:Float) {
            if (end-start < 1f || (horizontal && axis>=maxY)) return
            val matching=sourceLines.filter { line ->
                line.horizontal==horizontal && kotlin.math.abs(line.axis-axis)<.22f &&
                    line.end>start+.15f && line.start<end-.15f
            }
            val covered=matching.fold(0f) { total,line ->
                total+(minOf(line.end,end)-maxOf(line.start,start)).coerceAtLeast(0f)
            }
            if (covered >= (end-start)*.55f) {
                stroke.strokeWidth=if(matching.any{it.weight>=3})1.7f else .75f
                if(horizontal)canvas.drawLine(start,axis,end,axis,stroke)
                else canvas.drawLine(axis,start,axis,end,stroke)
            }
        }
        for(rect in merged) {
            reinforce(true,rect.top,rect.left,rect.right)
            reinforce(true,rect.bottom,rect.left,rect.right)
            reinforce(false,rect.left,rect.top,rect.bottom.coerceAtMost(maxY))
            reinforce(false,rect.right,rect.top,rect.bottom.coerceAtMost(maxY))
        }

        val styles = spec.getJSONArray("styles")
        for (i in 0 until cells.length()) {
            val a = cells.getJSONArray(i)
            val ref = a.getString(0)
            val dataRef = if(a.length()>7) a.getString(7) else ref
            val col = a.getInt(1) - 1
            val row = a.getInt(2) - 1
            if (row < 0 || row >= ys.lastIndex || ys[row] >= maxY) continue
            val wcol = (col + a.getInt(3)).coerceAtMost(xs.lastIndex)
            val hrow = (row + a.getInt(4)).coerceAtMost(ys.lastIndex)
            val text = field(dataRef, report, reportPage, totalPages) ?: a.getString(6)
            if (text.isBlank()) continue
            val style = styles.getJSONArray(a.getInt(5))
            val font = Paint(black).apply {
                isAntiAlias = true
                textSize = style.getInt(0) / 10f
                // El Excel posee dos escalas de impresión ligeramente
                // distintas: corregir solo la fuente para no deformar letras.
                textScaleX = (scaleY / scaleX).coerceIn(.75f, 1.33f)
                typeface = Typeface.create("sans-serif",
                    if (style.getInt(1) == 1) Typeface.BOLD else Typeface.NORMAL)
                val hex = style.getString(5)
                color = runCatching { Color.parseColor("#" + hex) }.getOrDefault(Color.BLACK)
            }
            val x1 = xs[col]; val x2 = xs[wcol]
            val y1 = ys[row]; val y2 = ys[hrow]
            val maxWidth = (x2 - x1 - 5f).coerceAtLeast(2f)
            if (font.measureText(text) > maxWidth && !text.contains('\n')) {
                // Los rótulos del Excel mantienen sus 8–11 pt originales.
                // Solo reducir los valores variables que no caben en la celda.
                font.textSize *= (maxWidth / font.measureText(text)).coerceIn(.67f, 1f)
            }
            val align = style.getString(2)
            font.textAlign = when (align) {
                "c" -> Paint.Align.CENTER
                "r" -> Paint.Align.RIGHT
                else -> Paint.Align.LEFT
            }
            val xpos = when(align) {
                "c" -> (x1 + x2) / 2f
                "r" -> x2 - 2.2f
                else -> x1 + 2.2f
            }
            val lineHeight = font.textSize * 1.18f
            val lines = if (style.getInt(4) == 1 || text.contains('\n')) wrap(text, maxWidth, font)
                        else listOf(text)
            val maxLines = ((y2 - y1) / lineHeight).toInt().coerceAtLeast(1)
            // Evitar que Canvas recorte palabras sin avisar. Si el contenido
            // supera el tamaño real de una celda se representa con puntos
            // suspensivos, sin invadir celdas o bordes adyacentes.
            val show = VtOfficialTextFit.visible(lines,maxLines,maxWidth) {
                line -> font.measureText(line)
            }
            val center = (y1 + y2) * .5f
            val base = when (style.optString(3).lowercase()) {
                "t", "top" -> y1+2.3f-font.ascent()
                "b", "bottom" -> y2-2.3f-font.descent()-(show.size-1)*lineHeight
                else -> center - ((show.size - 1) * lineHeight / 2f) -
                    (font.ascent() + font.descent()) / 2f
            }
            val saveText = canvas.save()
            canvas.clipRect(x1 + .3f, y1 + .3f, x2 - .3f, y2 - .3f)
            show.forEachIndexed { n, line ->
                canvas.drawText(line, xpos, base + n * lineHeight, font)
            }
            canvas.restoreToCount(saveText)
        }

        if(templatePage==1 && !headerOnly) {
            VtWeldSymbols.drawPdf(canvas,xs,ys,scaleY,
                if(report.showInspectionDetail)0 else 20)
        }

        val images = page.getJSONArray("img")
        for (i in 0 until images.length()) {
            val a = images.getJSONArray(i)
            val id = a.getInt(0)
            val x = a.getDouble(1).toFloat()
            val y = a.getDouble(2).toFloat()
            if (y >= maxY) continue
            val source = when(id) {
                1 -> android.graphics.Rect(0,0,200,95)  // ACCIONA
                2 -> android.graphics.Rect(0,100,295,340) // Esquema de aporte
                3 -> android.graphics.Rect(300,100,595,340) // Esquema de junta
                4 -> android.graphics.Rect(205,0,405,95) // ACEROGGAL
                else -> continue
            }
            val bounds = RectF(x, y,
                x + a.getDouble(3).toFloat(),
                min(y + a.getDouble(4).toFloat(), maxY))
            // CONTAIN en unidades finales A4, compensando el diferente
            // escalado X/Y de los datos originales.
            fun contained(srcWidth:Int,srcHeight:Int):RectF {
                val ratio=min(bounds.width()*scaleX/srcWidth,
                    bounds.height()*scaleY/srcHeight)
                val w=srcWidth*ratio/scaleX
                val h=srcHeight*ratio/scaleY
                return RectF(bounds.centerX()-w/2f,bounds.centerY()-h/2f,
                    bounds.centerX()+w/2f,bounds.centerY()+h/2f)
            }
            // Los logos del formulario son reemplazables, pero las imágenes
            // técnicas del esquema permanecen intactas. CONTAIN evita distorsión.
            val customId = when (id) {
                1 -> report.rightLogoId
                4 -> report.leftLogoId
                else -> ""
            }
            val selected = VtLogoLibrary.resolve(context, customId)
            val custom = selected?.let { BitmapFactory.decodeFile(it.absolutePath) }
            if (custom != null) {
                try {
                    canvas.drawBitmap(custom, null, contained(custom.width,custom.height),
                        Paint(Paint.FILTER_BITMAP_FLAG))
                } finally { custom.recycle() }
            } else {
                canvas.drawBitmap(atlas, source, contained(source.width(),source.height()),
                    Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
        atlas.recycle()
        canvas.restoreToCount(restore)
    }

    private fun wrap(text: String, width: Float, paint: Paint): List<String> {
        val result = mutableListOf<String>()
        text.split('\n').forEach { paragraph ->
            var active = ""
            paragraph.split(' ').forEach { piece ->
                val next = if(active.isBlank()) piece else "$active $piece"
                if (paint.measureText(next) <= width) active = next
                else {
                    if(active.isNotBlank()) result.add(active)
                    active = piece
                }
            }
            if (active.isNotBlank()) result.add(active)
        }
        return result.ifEmpty { listOf("") }
    }
}
