package ec.espol.inspeccionphotos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

/**
 * FORMATO OFICIAL VT
 *
 * Las primeras dos páginas son A4 vertical y preservan la geometría,
 * nomenclatura, casillas, columnas, bordes, encabezados, logos y diagramas
 * del Excel original (celdas A1:AJ138). Se rellenan únicamente sus campos.
 * Las fotografías se anexan desde la tercera página, sin redistribuir las dos
 * páginas oficiales. La cantidad de evidencias no se limita.
 */
object VtReportExporter {
    private const val PAGE_W = VtOfficialTemplateRenderer.PAGE_W
    private const val PAGE_H = VtOfficialTemplateRenderer.PAGE_H
    private const val MARGIN = 18f
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = .75f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 8.5f
    }
    private val heading = Paint(textPaint).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = 10f
    }
    private class PreviewComplete : RuntimeException()

    fun createPdf(
        context: Context,
        folder: Inspection,
        report: VtReport,
        companyName: String = "",
        logoPath: String = "",
        maxPreviewPages: Int? = null
    ): File {
        val photos = VtEvidenceCollector.collect(folder)
        val overflowJoints = report.joints.drop(14)
        val overflowRows = if (overflowJoints.isEmpty()) 0 else
            ceil(overflowJoints.size / 20.0).toInt()
        val photoPages = if (photos.isEmpty()) 0 else ceil(photos.size / 4.0).toInt()
        // El espacio original de una celda o pie de foto puede ser demasiado
        // pequeño; preservar siempre el texto COMPLETO en el anexo.
        val allObservations = buildList {
            if (report.generalNotes.isNotBlank()) {
                add("OBSERVACIÓN GENERAL: ${report.generalNotes}")
            }
            report.joints.forEach {
                if (it.observations.isNotBlank()) add("${it.number}: ${it.observations}")
            }
            photos.forEach {
                if (it.photo.observation.isNotBlank()) {
                    add("${it.photo.name} · ${it.folderPath}: ${it.photo.observation}")
                }
            }
        }
        val observationChunks = allObservations.flatMap { item ->
            wrap(item, 110)
        }
        val observationsPages = if (observationChunks.isEmpty()) 0
            else ceil(observationChunks.size / 49.0).toInt()
        val totalPages = 2 + photoPages + overflowRows + observationsPages

        val outDir=File(context.cacheDir, "exports").apply { mkdirs() }
        val filename="VT_${report.number.ifBlank { folder.name }.replace(Regex("[^A-Za-z0-9._-]"),"_").take(45)}_${System.currentTimeMillis()}.pdf"
        val output=File(outDir,filename)
        val document=PdfDocument()
        var index=0
        fun next(): PdfDocument.Page {
            if (maxPreviewPages != null && index >= maxPreviewPages.coerceAtLeast(1)) {
                throw PreviewComplete()
            }
            index++
            return document.startPage(PdfDocument.PageInfo.Builder(PAGE_W,PAGE_H,index).create())
        }
        fun finish(page: PdfDocument.Page) { document.finishPage(page) }
        fun pageHeader(canvas: Canvas, name: String) {
            // Encabezado original de Excel, con sus logos y los mismos campos.
            VtOfficialTemplateRenderer.draw(
                context,canvas,1,report,index,totalPages,headerOnly=true
            )
            val titleY=262f
            canvas.drawRect(MARGIN,titleY,PAGE_W-MARGIN,titleY+31f,linePaint)
            canvas.drawText(name, PAGE_W/2f,titleY+19f,heading)
        }

        try {
            try {
                repeat(2) { p ->
                    val page=next()
                    VtOfficialTemplateRenderer.draw(context,page.canvas,p,report,index,totalPages)
                    finish(page)
                }
                // Las fotografías empiezan inmediatamente después de la página 2,
                // tal como en el Excel oficial. No se agrega una portada diferente.
                photos.chunked(4).forEach { items ->
                    val page=next()
                    val c=page.canvas
                    pageHeader(c,"REPORTE FOTOGRÁFICO: INSPECCIÓN VISUAL DE SOLDADURA")
                    val gap=13f
                    val itemW=(PAGE_W-2*MARGIN-gap)/2
                    val itemH=234f
                    for ((n, evidence) in items.withIndex()) {
                        val x=MARGIN+(n%2)*(itemW+gap)
                        val y=304f+(n/2)*252f
                        val rect=RectF(x,y,x+itemW,y+itemH)
                        c.drawRect(rect,linePaint)
                        val title=buildString {
                            append(evidence.photo.name)
                            val joint=report.joints.firstOrNull {
                                it.id == (report.photoJointIds[evidence.key]
                                    ?: report.photoJointIds[evidence.path])
                            }
                            if (joint != null) append(" · ${joint.number} · ${joint.element}")
                        }
                        val titleFont=Paint(textPaint).apply {
                            textSize=7.5f
                            typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD)
                        }
                        drawFitted(c,title,x+6f,y+13f,itemW-12f,titleFont)
                        val img=RectF(x+6f,y+20f,x+itemW-6f,y+itemH-36f)
                        runCatching {
                            val bitmap=ImageOrientationUtils.decodeOrientedBitmap(
                                File(evidence.path),1200
                            )
                            if (bitmap != null) {
                                val ratio=min(img.width()/bitmap.width,img.height()/bitmap.height)
                                val w=bitmap.width*ratio
                                val h=bitmap.height*ratio
                                val target=RectF(
                                    img.centerX()-w/2f,img.centerY()-h/2f,
                                    img.centerX()+w/2f,img.centerY()+h/2f
                                )
                                c.drawBitmap(bitmap,null,target,Paint(Paint.FILTER_BITMAP_FLAG))
                                bitmap.recycle()
                            } else {
                                c.drawText("Fotografía no disponible",img.left+8f,img.centerY(),textPaint)
                            }
                        }.onFailure {
                            c.drawText("Fotografía no disponible",img.left+8f,img.centerY(),textPaint)
                        }
                        drawFitted(c,evidence.folderPath,x+6f,y+itemH-23f,itemW-12f,textPaint)
                        val observation=evidence.photo.observation.replace('\n',' ')
                        drawFitted(c,observation,x+6f,y+itemH-10f,itemW-12f,textPaint)
                    }
                    finish(page)
                }
                // Continuación de los mismos campos de la tabla oficial para
                // inspecciones que superan las 14 juntas de la primera página.
                overflowJoints.chunked(20).forEachIndexed { part, block ->
                    val page=next()
                    val c=page.canvas
                    pageHeader(c,"DATOS DE INTERPRETACIÓN DE ELEMENTOS INSPECCIONADOS")
                    val headers=listOf("JUNTA","ELEMENTOS","TIPO DE JUNTA","LONG TOTAL",
                        "LONG ENSAYO","ESTAMPA","EVALUACIÓN","DEFECTO",
                        "REPARAR","ACEPTAR","RE-INSPECCIÓN","OBSERVACIONES")
                    val widths=floatArrayOf(35f,50f,71f,36f,42f,43f,50f,36f,37f,37f,50f,72f)
                    val sum=widths.sum()
                    val ratio=(PAGE_W-2*MARGIN)/sum
                    var x=MARGIN
                    headers.forEachIndexed { n,label ->
                        val w=widths[n]*ratio
                        c.drawRect(x,304f,x+w,340f,linePaint)
                        drawFitted(c,label,x+2f,324f,w-4f,Paint(heading).apply {
                            textAlign=Paint.Align.LEFT
                            textSize=6.3f
                        })
                        x+=w
                    }
                    block.forEachIndexed { row,j ->
                        val y=340f+row*23f
                        val values=listOf(j.number,j.element,j.jointType,
                            j.totalLengthM,j.inspectedLengthM,j.welderStamp,j.evaluation,
                            j.defect,if(j.result=="REPARAR")"√" else "−",
                            if(j.result=="ACEPTAR")"OK" else "−",
                            j.reinspection,j.observations)
                        var xx=MARGIN
                        values.forEachIndexed { n,v ->
                            val w=widths[n]*ratio
                            c.drawRect(xx,y,xx+w,y+23f,linePaint)
                            drawFitted(c,v,xx+2f,y+14f,w-4f,Paint(textPaint).apply {
                                textSize=6.5f
                            })
                            xx+=w
                        }
                    }
                    finish(page)
                }
                // La observación completa se conserva cuando la leyenda
                // de la foto o una celda oficial es demasiado pequeña.
                observationChunks.chunked(49).forEach { block ->
                    val page=next()
                    val c=page.canvas
                    pageHeader(c,"OBSERVACIONES")
                    var yy=317f
                    block.forEach { line ->
                        c.drawText(line,MARGIN+4f,yy,textPaint)
                        yy+=10f
                    }
                    finish(page)
                }
            } catch (_: PreviewComplete) {
                // Detiene únicamente la vista previa sin recorrer todos los anexos.
            }
            FileOutputStream(output).use { document.writeTo(it) }
        } finally { document.close() }
        return output
    }

    private fun drawFitted(canvas: Canvas,text: String,x:Float,y:Float,maxWidth:Float,paint:Paint) {
        val actual=text.ifBlank { " " }.replace('\n',' ')
        val copy=Paint(paint)
        val size=copy.textSize
        if (copy.measureText(actual)>maxWidth) {
            copy.textSize=(size*maxWidth/copy.measureText(actual)).coerceAtLeast(size*.65f)
        }
        val finalText=if (copy.measureText(actual)<=maxWidth) actual else {
            var n=actual.length
            while (n>0 && copy.measureText(actual.take(n)+"…")>maxWidth) n--
            actual.take(n)+"…"
        }
        canvas.drawText(finalText,x,y,copy)
    }

    private fun wrap(value:String,maxCharacters:Int):List<String> {
        val result=mutableListOf<String>()
        for (line in value.replace("\r","").split("\n")) {
            var rest=line.trim()
            while (rest.length>maxCharacters) {
                val split=rest.take(maxCharacters).lastIndexOf(' ').takeIf{it>0}?:maxCharacters
                result.add(rest.take(split))
                rest=rest.drop(split).trimStart()
            }
            result.add(rest)
        }
        return result
    }
}
