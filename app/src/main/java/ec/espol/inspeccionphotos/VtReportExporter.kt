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
import kotlin.math.ceil
import kotlin.math.min

/** Informe VT: formato Excel oficial fijo en las dos primeras páginas.
 * Anexo fotográfico configurable con última página de observaciones/firmas.
 * Fotos originales a resolución acotada para no agotar RAM del teléfono.
 */
object VtReportExporter {
    private const val W=595
    private const val H=842
    private const val L=28.346f
    private const val R=566.654f
    private val border=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.BLACK;style=Paint.Style.STROKE;strokeWidth=.65f
    }
    private val individualPhotoFrame=Paint(border).apply { strokeWidth=.7f }
    private val groupPhotoFrame=Paint(border).apply { strokeWidth=1.3f }
    private val grid=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.rgb(232,232,232);strokeWidth=.35f
    }
    private val regular=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.BLACK;textSize=8.2f
    }
    private val bold=Paint(regular).apply {
        typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD)
    }
    private val title=Paint(bold).apply {
        textSize=10.5f;textAlign=Paint.Align.CENTER
    }
    private class PreviewEnd:RuntimeException()
    private fun fit(c:Canvas,text:String,x:Float,y:Float,width:Float,style:Paint) {
        val p=Paint(style)
        val t=text.replace('\n',' ').ifBlank{" "}
        if(p.measureText(t)>width && width>0f) {
            p.textSize *= (width/p.measureText(t)).coerceIn(.55f,1f)
        }
        var end=t.length
        while(end>0&&p.measureText(t.take(end))>width)end--
        val visible=if(end==t.length)t else t.take((end-1).coerceAtLeast(0))+"…"
        c.drawText(visible,x,y,p)
    }
    private fun grid(c:Canvas,fromY:Float,toY:Float) {
        var x=L
        while(x<R) { c.drawLine(x,fromY,x,toY,grid);x+=14f }
        var y=fromY
        while(y<toY) { c.drawLine(L,y,R,y,grid);y+=14f }
    }
    private fun label(c:Canvas,text:String,x:Float,y:Float,max:Float) {
        fit(c,text,x,y,max,regular)
    }
    private fun image(c:Canvas,e:VtEvidence,report:VtReport,
        x:Float,y:Float,w:Float,h:Float,index:Int) {
        val photo=e.photo
        val joint=report.joints.firstOrNull {
            it.id==(report.photoJointIds[e.key]?:report.photoJointIds[e.path])
        }
        val line1=listOfNotNull(joint?.number?.takeIf{it.isNotBlank()},
            photo.name.takeIf{report.showPhotoNames}).joinToString(" · ")
        val observation=photo.observation.replace('\n',' ').trim()
        val top=y+if(line1.isBlank())3f else 17f
        val bottom=if(observation.isBlank())3f else 20f
        val height=(h-(top-y)-bottom).coerceAtLeast(12f)
        // Fotos completas: nunca recortar bordes ni deformar la relación de aspecto.
        val f=File(e.path)
        runCatching {
            val bmp=ImageOrientationUtils.decodeOrientedBitmap(f,900)
            if(bmp!=null) {
                try {
                    // El marco individual usa exactamente los píxeles visibles
                    // de la foto, NO el slot o el espacio de las leyendas.
                    val fitted=VtPhotoGeometry.contain(
                        x+2.5f,top,w-5f,height,bmp.width,bmp.height)
                    val imageRect=RectF(fitted.left,fitted.top,fitted.right,fitted.bottom)
                    c.drawBitmap(bmp,null,imageRect,Paint(Paint.FILTER_BITMAP_FLAG))
                    c.drawRect(imageRect,individualPhotoFrame)
                }finally{bmp.recycle()}
            }
        }
        if(line1.isNotBlank())label(c,line1,x+3f,y+11f,w-6f)
        if(observation.isNotBlank())label(c,observation,x+3f,y+h-7f,w-6f)
    }
    private fun header(context:Context,c:Canvas,r:VtReport,page:Int,total:Int,text:String) {
        VtOfficialTemplateRenderer.draw(context,c,1,r,page,total,headerOnly=true)
        val titleTop=252f
        val titleBottom=292f
        c.drawRect(L,titleTop,R,titleBottom,border)
        val lines=if(text.startsWith("REPORTE FOTOGRÁFICO:")) {
            listOf("REPORTE FOTOGRÁFICO: INSPECCIÓN","VISUAL DE SOLDADURA")
        } else listOf(text)
        val step=13f
        val initial=(titleTop+titleBottom)/2f-
            ((lines.size-1)*step)/2f-(title.ascent()+title.descent())/2f
        lines.forEachIndexed{index,line->
            fit(c,line,(L+R)/2f,initial+index*step,R-L-14f,title)
        }
    }
    private fun wrap(text:String,max:Int):List<String> {
        val lines=mutableListOf<String>()
        for(paragraph in text.replace("\r","").split('\n')){
            var current=paragraph.trim()
            if(current.isBlank()){lines.add("");continue}
            while(current.length>max){
                val split=current.take(max).lastIndexOf(' ').takeIf{it>0}?:max
                lines.add(current.take(split))
                current=current.drop(split).trimStart()
            }
            lines.add(current)
        }
        return lines
    }
    /** Ninguna página fotográfica utiliza una cuadrícula especial. */
    private fun photoLayout(c:Canvas,items:List<VtEvidence>,report:VtReport) {
        val columns=VtPhotoLayout.columns(report)
        val rows=VtPhotoLayout.rows(report)
        val top=302f
        val bottom=801f
        val left=L+11f
        val right=R-11f
        val gapX=9f
        val gapY=8f
        val width=((right-left)-gapX*(columns-1))/columns
        val height=((bottom-top)-gapY*(rows-1))/rows
        if(report.showPhotoPageFrame && items.isNotEmpty()) {
            c.drawRect(left-7f,top-7f,right+7f,bottom+7f,groupPhotoFrame)
        }
        items.forEachIndexed { i,e ->
            val col=i%columns
            val row=i/columns
            image(c,e,report,left+col*(width+gapX),
                top+row*(height+gapY),width,height,i)
        }
    }
    private fun notesAndSignatures(c:Canvas,r:VtReport,notes:List<String>) {
        // La página final empieza con observaciones, sin fotografías.
        c.drawRect(L,301f,R,637f,border)
        c.drawLine(L,323f,R,323f,border)
        c.drawText("OBSERVACIONES:",L+5f,316f,bold)
        notes.take(29).forEachIndexed { i,t ->
            fit(c,t,L+10f,339f+i*10f,R-L-20f,regular)
        }
        val top=645f
        val sectionWidth=(R-L)/3f
        val labels=listOf("INSPECCIONADO POR:","REVISADO POR:","APROBADO POR:")
        val people=listOf(r.inspectedBy,r.reviewedBy,r.approvedBy)
        val roles=listOf(r.inspectedRole,r.reviewedRole,r.approvedRole)
        val dates=listOf(r.inspectedDate.ifBlank{r.reportDate},
            r.reviewedDate.ifBlank{r.reportDate},r.approvedDate.ifBlank{r.reportDate})
        for(i in 0..2){
            val x=L+i*sectionWidth
            c.drawRect(x,top,x+sectionWidth,818f,border)
            c.drawLine(x,top+18f,x+sectionWidth,top+18f,border)
            c.drawText(labels[i],x+3f,top+13f,bold)
            // Casilla libre para firma original; los datos van en el pie.
            c.drawLine(x,top+114f,x+sectionWidth,top+114f,border)
            fit(c,people[i],x+3f,top+124f,sectionWidth-6f,bold)
            fit(c,roles[i],x+3f,top+136f,sectionWidth-6f,regular)
            label(c,"Fecha: ${dates[i]}",x+3f,top+148f,sectionWidth-6f)
        }
    }
    fun createPdf(context:Context,folder:Inspection,report:VtReport,
        companyName:String="",logoPath:String="",maxPreviewPages:Int?=null):File {
        val photos=VtEvidenceCollector.collect(folder)
        // Misma paginación que la exportación Excel; sin 2+3 fijo.
        val chunks=VtPhotoLayout.groups(photos,report)
        val evidenceNotes=buildList {
            if(report.generalNotes.isNotBlank())addAll(wrap(report.generalNotes,104))
            report.joints.filter{it.observations.isNotBlank()}.forEach {
                addAll(wrap("• ${it.number}: ${it.observations}",104))
            }
            photos.filter{it.photo.observation.isNotBlank()}.forEach{
                addAll(wrap("• ${it.photo.name}: ${it.photo.observation}",104))
            }
        }
        val closeNotes=evidenceNotes.takeLast(29)
        val extras=evidenceNotes.dropLast(29)
        val notePages=if(extras.isEmpty())0 else ceil(extras.size/47.0).toInt()
        val extraJoints=report.joints.drop(14)
        val jointPages=if(extraJoints.isEmpty())0 else ceil(extraJoints.size/19.0).toInt()
        val total=2+jointPages+chunks.size+notePages+1

        val dest=File(File(context.cacheDir,"exports").apply{mkdirs()},
            "VT_${report.number.ifBlank{folder.name}.replace(Regex("[^A-Za-z0-9._-]"),"_").take(44)}_${System.currentTimeMillis()}.pdf")
        val doc=PdfDocument()
        var n=0
        fun next():PdfDocument.Page {
            if(maxPreviewPages!=null&&n>=maxPreviewPages.coerceAtLeast(1))throw PreviewEnd()
            n++
            return doc.startPage(PdfDocument.PageInfo.Builder(W,H,n).create())
        }
        try{
            try{
                repeat(2){i->
                    val page=next()
                    VtOfficialTemplateRenderer.draw(context,page.canvas,i,report,n,total)
                    doc.finishPage(page)
                }
                extraJoints.chunked(19).forEach { sub ->
                    val page=next();val c=page.canvas
                    header(context,c,report,n,total,"DATOS DE INTERPRETACIÓN DE ELEMENTOS INSPECCIONADOS")
                    val colW=listOf(39f,69f,79f,43f,43f,47f,47f,42f,43f,48f,53f)
                    val sum=colW.sum()
                    val scale=(R-L)/sum
                    val names=listOf("JUNTA","ELEMENTOS","TIPO DE JUNTA","LONG.TOTAL","LONG.VT",
                        "ESTAMPA","EVALUACIÓN","DEFECTO","REPARAR","ACEPTAR","OBSERV.")
                    var x=L
                    names.forEachIndexed{idx,v ->
                        val w=colW[idx]*scale
                        c.drawRect(x,300f,x+w,334f,border)
                        fit(c,v,x+2f,323f,w-3f,bold)
                        x+=w
                    }
                    sub.forEachIndexed{row,j->
                        val yy=334f+row*23f;x=L
                        val values=listOf(j.number,j.element,j.jointType,j.totalLengthM,
                            j.inspectedLengthM,j.welderStamp,j.evaluation,j.defect,
                            if(j.result=="REPARAR")"√" else "−",
                            if(j.result=="ACEPTAR")"√" else "−",j.observations)
                        values.forEachIndexed{idx,v->
                            val w=colW[idx]*scale
                            c.drawRect(x,yy,x+w,yy+23f,border)
                            fit(c,v,x+2f,yy+13f,w-3f,regular);x+=w
                        }
                    }
                    doc.finishPage(page)
                }
                chunks.forEach{items->
                    val page=next();val c=page.canvas
                    header(context,c,report,n,total,"REPORTE FOTOGRÁFICO: INSPECCIÓN VISUAL DE SOLDADURA")
                    photoLayout(c,items,report)
                    doc.finishPage(page)
                }
                extras.chunked(47).forEach{lines->
                    val page=next();val c=page.canvas
                    header(context,c,report,n,total,"OBSERVACIONES")
                    c.drawRect(L,298f,R,815f,border)
                    lines.forEachIndexed{i,t->fit(c,t,L+9f,315f+i*10f,R-L-18f,regular)}
                    doc.finishPage(page)
                }
                val last=next();val c=last.canvas
                header(context,c,report,n,total,"OBSERVACIONES Y FIRMAS")
                notesAndSignatures(c,report,closeNotes)
                doc.finishPage(last)
            }catch(_:PreviewEnd) {
                // La vista previa solo contiene las páginas ya representadas.
            }
            FileOutputStream(dest).use{doc.writeTo(it)}
        } finally {doc.close()}
        return dest
    }
}
