package ec.espol.inspeccionphotos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exportador XLSX sin librerías de escritorio incompatibles con Android.
 * Reutiliza exactamente el inventario de celdas, estilos, combinaciones,
 * dimensiones e imágenes del formato oficial empleado en el PDF.
 *
 * Hoja 1: páginas 1 y 2 del Excel original.
 * Hoja 2: anexo fotográfico, observaciones y firmas.
 * Los archivos son Office Open XML válidos, con imágenes JPEG incrustadas.
 */
object VtExcelExporter {
    private const val NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKGREL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val DRAW = "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
    private const val A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private data class Picture(val sheet:Int,val col:Int,val row:Int,val endCol:Int,
        val endRow:Int,val source:File,val description:String)
    private fun esc(s:String):String = buildString {
        s.forEach { ch -> append(when(ch) {
            '&' -> "&amp;"; '<' -> "&lt;"; '>' -> "&gt;"; '"' -> "&quot;"
            '\'' -> "&apos;"; else -> ch.toString()
        }) }
    }
    private fun colName(n:Int):String {
        var number=n;var out=""
        while(number>0){number--;out=('A'+number%26)+out;number/=26}
        return out
    }
    private fun pxOffset(values:JSONArray):FloatArray {
        val out=FloatArray(values.length()+1)
        for(i in 0 until values.length())out[i+1]=out[i]+values.getDouble(i).toFloat()
        return out
    }
    private fun indexAt(values:FloatArray,v:Float):Int {
        for(i in 0 until values.lastIndex)if(v<values[i+1])return i
        return (values.lastIndex-1).coerceAtLeast(0)
    }
    private fun write(zip:ZipOutputStream,path:String,s:String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(s.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
    private fun writeImage(zip:ZipOutputStream,path:String,file:File) {
        zip.putNextEntry(ZipEntry(path))
        file.inputStream().buffered().use { it.copyTo(zip,64*1024) }
        zip.closeEntry()
    }
    private fun cell(ref:String,value:String,style:Int=0):String {
        return if(value.isEmpty()) "<c r=\"$ref\" s=\"$style\"/>"
        else "<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(value)}</t></is></c>"
    }
    private fun joinRow(row:Int,cells:List<String>,height:Float=15f):String =
        "<row r=\"$row\" ht=\"${"%.2f".format(java.util.Locale.US,height)}\" customHeight=\"1\">" +
        cells.joinToString("")+"</row>"

    fun createXlsx(context:Context,folder:Inspection,report:VtReport):File {
        val src=VtOfficialTemplateRenderer.template(context,report)
        val pages=src.getJSONArray("pages")
        val styles=src.getJSONArray("styles")
        val cols=src.getJSONArray("cols")
        val photoEvidence=VtEvidenceCollector.collect(folder)
        // Las fotografías pueden ser miles: escribir cada JPEG en caché temporal,
        // evitando conservar todas las imágenes comprimidas en la RAM del teléfono.
        val staging=File(context.cacheDir,"vt_xlsx_media_${System.nanoTime()}").apply{mkdirs()}
        val staged=mutableListOf<File>()
        fun stage(bytes:ByteArray):File {
            val temp=File(staging,"img_${staged.size+1}.jpg")
            temp.writeBytes(bytes)
            staged.add(temp)
            return temp
        }
        /** Embebe la imagen con márgenes blancos calculados para el marco Excel.
         * Así nunca se estira ni recorta la fotografía en el archivo XLSX.
         */
        fun stageContained(source:File,slotCols:Int,slotRows:Int,
                           framePhoto:Boolean=false):File? = runCatching {
            val bitmap=ImageOrientationUtils.decodeOrientedBitmap(source,1000)
                ?: return@runCatching null
            try {
                // Con columnas Excel de 6.4 caracteres y altura de fila de 11.5 pt.
                val ratio=(slotCols.coerceAtLeast(1)*46f)/
                    (slotRows.coerceAtLeast(1)*15.3f)
                val width=760
                val height=(width/ratio).toInt().coerceIn(90,1400)
                val sheet=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                try {
                    val canvas=android.graphics.Canvas(sheet)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    // Preparación "contain": la imagen NO ocupa las zonas blancas
                    // del slot cuando la relación de aspecto es diferente.
                    val fitted=VtPhotoGeometry.contain(0f,0f,width.toFloat(),
                        height.toFloat(),bitmap.width,bitmap.height)
                    val actual=android.graphics.RectF(
                        fitted.left,fitted.top,fitted.right,fitted.bottom)
                    canvas.drawBitmap(bitmap,null,actual,
                        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    if(framePhoto) {
                        // El trazo es parte de la imagen exportada, pegado al
                        // contorno real de la foto, y no al marco de celdas.
                        val stroke=3f
                        val half=stroke/2f
                        val photoBorder=android.graphics.Paint(
                            android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color=android.graphics.Color.BLACK
                            style=android.graphics.Paint.Style.STROKE
                            strokeWidth=stroke
                        }
                        canvas.drawRect(actual.left+half,actual.top+half,
                            actual.right-half,actual.bottom-half,photoBorder)
                    }
                    val out=ByteArrayOutputStream()
                    check(sheet.compress(Bitmap.CompressFormat.JPEG,88,out))
                    stage(out.toByteArray())
                } finally { sheet.recycle() }
            } finally { bitmap.recycle() }
        }.getOrNull()
        val pictures=mutableListOf<Picture>()
        val frames=mutableListOf<VtFrameBox>()
        var leftLogoMedia:File?=null
        var rightLogoMedia:File?=null
        val rowMap=sortedMapOf<Int,MutableMap<Int,String>>()
        val heights=mutableMapOf<Int,Float>()
        val merges=mutableListOf<String>()
        val groups=VtPhotoLayout.groups(photoEvidence,report)
        val total=2+groups.size+1

        for(p in 0 until pages.length()) {
            val page=pages.getJSONObject(p)
            val first=page.getInt("start")
            val rowHeights=page.getJSONArray("rows")
            for(i in 0 until rowHeights.length())heights[first+i]=rowHeights.getDouble(i).toFloat()
            val sourceX=pxOffset(cols)
            val sourceY=pxOffset(rowHeights)
            data class Segment(val h:Boolean,val axis:Float,val lo:Float,val hi:Float)
            val lines=page.getJSONArray("lines")
            val segments=(0 until lines.length()).map { k ->
                val a=lines.getJSONArray(k)
                Segment(a.getString(0)=="h",a.getDouble(1).toFloat(),
                    a.getDouble(2).toFloat(),a.getDouble(3).toFloat())
            }
            fun hasEdge(horizontal:Boolean,axis:Float,lo:Float,hi:Float):Boolean {
                if(hi-lo<=.01f)return false
                val covered=segments.filter { it.h==horizontal &&
                    kotlin.math.abs(it.axis-axis)<.25f &&
                    it.hi>lo+.05f && it.lo<hi-.05f }.fold(0f) { total,v ->
                    total+(minOf(v.hi,hi)-maxOf(v.lo,lo)).coerceAtLeast(0f)
                }
                return covered>=(hi-lo)*.5f
            }
            val cells=page.getJSONArray("cells")
            for(i in 0 until cells.length()) {
                val row=cells.getJSONArray(i)
                val ref=row.getString(0)
                val startCol=row.getInt(1)
                val spanCol=row.getInt(3)
                val spanRow=row.getInt(4)
                val number=ref.dropWhile { it.isLetter() }.toInt()
                val dataRef=if(row.length()>7)row.getString(7) else ref
                val output=VtOfficialTemplateRenderer.value(dataRef,report,p+1,total)
                    ?:row.getString(6)
                val r0=(number-first).coerceIn(0,sourceY.lastIndex-1)
                val r1=(r0+spanRow).coerceAtMost(sourceY.lastIndex)
                val c0=(startCol-1).coerceIn(0,sourceX.lastIndex-1)
                val c1=(c0+spanCol).coerceAtMost(sourceX.lastIndex)
                val top=hasEdge(true,sourceY[r0],sourceX[c0],sourceX[c1])
                val bottom=hasEdge(true,sourceY[r1],sourceX[c0],sourceX[c1])
                val left=hasEdge(false,sourceX[c0],sourceY[r0],sourceY[r1])
                val right=hasEdge(false,sourceX[c1],sourceY[r0],sourceY[r1])
                val fontIndex=row.getInt(5)
                // Cada perímetro proviene de los trazos del archivo original.
                // Las celdas fusionadas no deben inventar bordes interiores.
                for(rr in number until number+spanRow) {
                    for(cc in startCol until startCol+spanCol) {
                        var mask=0
                        if(cc==startCol&&left)mask=mask or 1
                        if(cc==startCol+spanCol-1&&right)mask=mask or 2
                        if(rr==number&&top)mask=mask or 4
                        if(rr==number+spanRow-1&&bottom)mask=mask or 8
                        if(mask==0&&(rr!=number||cc!=startCol))continue
                        val data=if(rr==number&&cc==startCol)output else ""
                        val format=styles.length()+2+fontIndex*16+mask
                        rowMap.getOrPut(rr){mutableMapOf()}[cc]=
                            cell(colName(cc)+"$rr",data,format)
                    }
                }
                if(spanCol>1 || spanRow>1) {
                    val last=colName(startCol+spanCol-1)+"${number+spanRow-1}"
                    merges.add("$ref:$last")
                }
            }
            val xx=pxOffset(cols)
            val yy=pxOffset(rowHeights)
            val images=page.getJSONArray("img")
            val atlas=context.assets.open("vt_official/atlas.jpg").use { BitmapFactory.decodeStream(it) }
            if(atlas!=null) {
                try {
                    for(i in 0 until images.length()) {
                        val img=images.getJSONArray(i)
                        val source=when(img.getInt(0)){
                            1->Rect(0,0,200,95)
                            2->Rect(0,100,295,340)
                            3->Rect(300,100,595,340)
                            4->Rect(205,0,405,95)
                            else->continue
                        }
                        val selectedId=when(img.getInt(0)){
                            1->report.rightLogoId
                            4->report.leftLogoId
                            else->""
                        }
                        val selected=VtLogoLibrary.resolve(context,selectedId)?.let {
                            BitmapFactory.decodeFile(it.absolutePath)
                        }
                        val bmp=selected ?: Bitmap.createBitmap(atlas,
                            source.left,source.top,source.width(),source.height())
                        val buffer=ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG,88,buffer)
                        bmp.recycle()
                        val media=stage(buffer.toByteArray())
                        if(img.getInt(0)==1)rightLogoMedia=media
                        if(img.getInt(0)==4)leftLogoMedia=media
                        val x=img.getDouble(1).toFloat()
                        val y=img.getDouble(2).toFloat()
                        val x2=x+img.getDouble(3).toFloat()
                        val y2=y+img.getDouble(4).toFloat()
                        pictures.add(Picture(1,indexAt(xx,x),first-1+indexAt(yy,y),
                            indexAt(xx,x2)+1,first-1+indexAt(yy,y2)+1,media,
                            "Imagen original del informe VT"))
                    }
                }finally{atlas.recycle()}
            }
        }

        val sheet1=StringBuilder()
        sheet1.append("<worksheet xmlns=\"$NS\" xmlns:r=\"$REL\">")
        sheet1.append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><sheetViews><sheetView showGridLines=\"0\" workbookViewId=\"0\"/></sheetViews>")
        sheet1.append("<sheetFormatPr defaultRowHeight=\"15\"/><cols>")
        for(i in 0 until cols.length()){
            val width=(cols.getDouble(i)/6.8).coerceIn(2.4,15.0)
            sheet1.append("<col min=\"${i+1}\" max=\"${i+1}\" width=\"${"%.3f".format(java.util.Locale.US,width)}\" customWidth=\"1\"/>")
        }
        sheet1.append("</cols><sheetData>")
        for(row in 1..138)sheet1.append(joinRow(row,
            rowMap[row]?.toSortedMap()?.values?.toList().orEmpty(),heights[row]?:12f))
        sheet1.append("</sheetData>")
        if(merges.isNotEmpty()){
            sheet1.append("<mergeCells count=\"${merges.size}\">")
            merges.forEach { sheet1.append("<mergeCell ref=\"$it\"/>") }
            sheet1.append("</mergeCells>")
        }
        sheet1.append("<printOptions horizontalCentered=\"1\"/><pageMargins left=\"0.2\" right=\"0.2\" top=\"0.35\" bottom=\"0.35\" header=\"0\" footer=\"0\"/>")
        sheet1.append("<pageSetup orientation=\"portrait\" paperSize=\"9\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        sheet1.append("<rowBreaks count=\"1\" manualBreakCount=\"1\"><brk id=\"68\" max=\"16383\" man=\"1\"/></rowBreaks>")
        sheet1.append("<drawing r:id=\"rId1\"/></worksheet>")

        val annexTitleStyle=styles.length()+2+styles.length()*16
        val photoRows=sortedMapOf<Int,MutableList<String>>()
        val photoMerges=mutableListOf<String>()
        fun set(row:Int,col:Int,value:String,style:Int=0){
            photoRows.getOrPut(row){mutableListOf()}.add(cell(colName(col)+row,value,style))
        }
        fun merge(c1:Int,r1:Int,c2:Int,r2:Int){
            photoMerges.add("${colName(c1)}$r1:${colName(c2)}$r2")
        }
        // Mismo orden y número de fotos por página que el PDF.
        fun appendHeader(start:Int,pageIndex:Int,heading:String) {
            // Encabezado repetido de la hoja oficial, con sus dos logotipos.
            leftLogoMedia?.let { media ->
                pictures.add(Picture(2,0,start-1,3,start+5,
                    stageContained(media,3,6)?:media,"Logo izquierdo"))
            }
            rightLogoMedia?.let { media ->
                pictures.add(Picture(2,12,start-1,15,start+5,
                    stageContained(media,3,6)?:media,"Logo derecho"))
            }
            set(start,4,"INFORME DE INSPECCIÓN VISUAL DE SOLDADURA",4)
            merge(4,start,12,start+5)
            fun headerLine(
                off:Int,left:String,leftValue:String,
                right:String="",rightValue:String=""
            ) {
                val rr=start+off
                set(rr,1,left,4);merge(1,rr,3,rr)
                set(rr,4,leftValue);merge(4,rr,9,rr)
                if(right.isNotBlank()) {
                    set(rr,10,right,4);merge(10,rr,12,rr)
                    set(rr,13,rightValue);merge(13,rr,15,rr)
                }
            }
            headerLine(7,"ELABORADO POR:",report.preparedBy,"INFORME No.:",report.number)
            headerLine(8,"FECHA:",report.reportDate,"REVISIÓN No.:",report.revision)
            headerLine(9,"CLIENTE:",report.client,"PÁGINA No.:","${pageIndex+3} de $total")
            headerLine(10,"PROYECTO:",report.project)
            headerLine(11,"LUGAR DE ENSAYO:",report.testLocation)
            headerLine(12,"CONTRATISTA:",report.contractor,"FISCALIZADOR:",report.supervisor)
            headerLine(13,"SOLDADOR 1:",report.officialCells["G16"].orEmpty(),
                "C.I. / ESTAMPA:", listOf(report.officialCells["W16"].orEmpty(),
                    report.officialCells["AG16"].orEmpty()).joinToString(" / "))
            headerLine(14,"SOLDADOR 2:",report.officialCells["G17"].orEmpty(),
                "C.I. / ESTAMPA:", listOf(report.officialCells["W17"].orEmpty(),
                    report.officialCells["AG17"].orEmpty()).joinToString(" / "))
            headerLine(15,"REFERENCIA:",report.reference)
            val displayTitle=if(heading.startsWith("REPORTE FOTOGRÁFICO:"))
                "REPORTE FOTOGRÁFICO: INSPECCIÓN\nVISUAL DE SOLDADURA"
                else heading
            set(start+17,1,displayTitle,annexTitleStyle)
            merge(1,start+17,15,start+18)
        }
        groups.forEachIndexed { pageIndex, photosOnPage ->
            val start=pageIndex*68+1
            appendHeader(start,pageIndex,"REPORTE FOTOGRÁFICO: INSPECCIÓN VISUAL DE SOLDADURA")
            val columns=VtPhotoLayout.columns(report)
            val rows=VtPhotoLayout.rows(report)
            val slotRows=42/rows
            if(report.showPhotoPageFrame && photosOnPage.isNotEmpty()) {
                // Un marco exterior alrededor de toda la cuadrícula de la página.
                frames.add(VtFrameBox(2,0,start+19,15,start+64,true))
            }
            photosOnPage.forEachIndexed { i,photo ->
                val col=i%columns
                val row=i/columns
                val left=1+(col*15)/columns
                val right=((col+1)*15)/columns
                val top=start+21+row*slotRows
                val imageTop=if(report.showPhotoNames)top+1 else top
                val imageEnd=top+slotRows-3
                val captionRow=top+slotRows-2
                if(report.showPhotoNames) {
                    set(top,left,photo.photo.name,2)
                    merge(left,top,right,top)
                }
                val joint=report.joints.firstOrNull { joint ->
                    joint.id==(report.photoJointIds[photo.key]?:report.photoJointIds[photo.path])
                }
                val caption=listOfNotNull(joint?.number,
                    photo.photo.observation.takeIf{it.isNotBlank()}).joinToString(" · ")
                set(captionRow,left,caption)
                merge(left,captionRow,right,captionRow)
                val stagedImage=stageContained(File(photo.path),right-left+1,
                    imageEnd-imageTop+1,framePhoto=true)
                if(stagedImage!=null) {
                    pictures.add(Picture(2,left-1,imageTop-1,right,imageEnd,
                        stagedImage,if(report.showPhotoNames)
                            "Evidencia ${photo.photo.name}" else "Evidencia fotográfica"))
                }
            }
        }
        val lastStart=groups.size*68+1
        appendHeader(lastStart,groups.size,"OBSERVACIONES Y FIRMAS")
        val endPageRow=lastStart+21
        set(endPageRow,1,"OBSERVACIONES:",4)
        merge(1,endPageRow,15,endPageRow)
        val notes=buildList{
            if(report.generalNotes.isNotBlank())add(report.generalNotes)
            report.joints.filter { it.observations.isNotBlank() }.forEach {
                add("${it.number}: ${it.observations}")
            }
            photoEvidence.filter { it.photo.observation.isNotBlank() }.forEach {
                add("${it.photo.name}: ${it.photo.observation}")
            }
        }
        var obsRow=endPageRow+1
        for(note in notes){
            note.chunked(105).forEach {
                set(obsRow,1,it);merge(1,obsRow,15,obsRow);obsRow++
            }
        }
        val signRow=maxOf(obsRow+1,lastStart+53)
        listOf("INSPECCIONADO POR:","REVISADO POR:","APROBADO POR:").forEachIndexed { k,v->
            val x=k*5+1;set(signRow,x,v,4);merge(x,signRow,x+4,signRow+1)
            val signer=when(k){0->report.inspectedBy;1->report.reviewedBy;else->report.approvedBy}
            val role=when(k){0->report.inspectedRole;1->report.reviewedRole;else->report.approvedRole}
            val date=when(k){0->report.inspectedDate;1->report.reviewedDate;else->report.approvedDate}
            set(signRow+6,x,signer,2);merge(x,signRow+6,x+4,signRow+6)
            set(signRow+7,x,role,0);merge(x,signRow+7,x+4,signRow+7)
            set(signRow+8,x,"Fecha: ${date.ifBlank{report.reportDate}}",0);merge(x,signRow+8,x+4,signRow+8)
        }
        val sheet2=StringBuilder()
        sheet2.append("<worksheet xmlns=\"$NS\" xmlns:r=\"$REL\"><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><sheetViews><sheetView showGridLines=\"0\" workbookViewId=\"0\"/></sheetViews>")
        sheet2.append("<sheetFormatPr defaultRowHeight=\"15\"/><cols><col min=\"1\" max=\"15\" width=\"6.4\" customWidth=\"1\"/></cols><sheetData>")
        for(row in 1..maxOf((groups.size+1)*68,signRow+9)) {
            sheet2.append(joinRow(row,photoRows[row].orEmpty(),11.5f))
        }
        sheet2.append("</sheetData><mergeCells count=\"${photoMerges.size}\">")
        photoMerges.forEach{sheet2.append("<mergeCell ref=\"$it\"/>")}
        sheet2.append("</mergeCells><printOptions horizontalCentered=\"1\"/>")
        sheet2.append("<pageMargins left=\"0.25\" right=\"0.25\" top=\"0.4\" bottom=\"0.4\" header=\"0\" footer=\"0\"/>")
        sheet2.append("<pageSetup orientation=\"portrait\" paperSize=\"9\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        if(groups.isNotEmpty()) {
            sheet2.append("<rowBreaks count=\"${groups.size}\" manualBreakCount=\"${groups.size}\">")
            for(i in 1..groups.size) {
                sheet2.append("<brk id=\"${i*68}\" max=\"16383\" man=\"1\"/>")
            }
            sheet2.append("</rowBreaks>")
        }
        sheet2.append("<drawing r:id=\"rId1\"/></worksheet>")

        val styleXml=buildString {
            append("<styleSheet xmlns=\"$NS\"><fonts count=\"${styles.length()+2}\">")
            append("<font><sz val=\"10\"/><name val=\"Arial\"/></font>")
            for(i in 0 until styles.length()){
                val st=styles.getJSONArray(i)
                append("<font><sz val=\"${st.getDouble(0)/10}\"/>")
                if(st.getInt(1)==1)append("<b/>")
                append("<name val=\"Calibri\"/><color rgb=\"FF${st.getString(5)}\"/></font>")
            }
            append("<font><b/><sz val=\"10\"/><name val=\"Calibri\"/></font>")
            append("</fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>")
            append("<borders count=\"18\"><border><left/><right/><top/><bottom/><diagonal/></border>")
            append("<border><left style=\"thin\"><color rgb=\"FF000000\"/></left><right style=\"thin\"><color rgb=\"FF000000\"/></right><top style=\"thin\"><color rgb=\"FF000000\"/></top><bottom style=\"thin\"><color rgb=\"FF000000\"/></bottom><diagonal/></border>")
            for(mask in 0..15) {
                append("<border>")
                for((side,bit) in listOf("left" to 1,"right" to 2,
                    "top" to 4,"bottom" to 8)) {
                    if((mask and bit)!=0) {
                        append("<$side style=\"thin\"><color rgb=\"FF000000\"/></$side>")
                    } else append("<$side/>")
                }
                append("<diagonal/></border>")
            }
            append("</borders>")
            append("<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>")
            append("<cellXfs count=\"${styles.length()+3+styles.length()*16}\"><xf fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\"/>")
            for(i in 0 until styles.length()){
                val st=styles.getJSONArray(i)
                val align=when(st.getString(2)){"c"->"center";"r"->"right";else->"left"}
                append("<xf fontId=\"${i+1}\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\">")
                append("<alignment horizontal=\"$align\" vertical=\"center\" wrapText=\"${st.getInt(4)}\"/></xf>")
            }
            append("<xf fontId=\"1\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\"/>")
            for(i in 0 until styles.length()) {
                val st=styles.getJSONArray(i)
                val align=when(st.getString(2)){"c"->"center";"r"->"right";else->"left"}
                val vertical=when(st.optString(3).lowercase()) {
                    "t","top"->"top";"b","bottom"->"bottom";else->"center"
                }
                for(mask in 0..15) {
                    append("<xf fontId=\"${i+1}\" fillId=\"0\" borderId=\"${mask+2}\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\">")
                    append("<alignment horizontal=\"$align\" vertical=\"$vertical\" wrapText=\"${st.getInt(4)}\"/></xf>")
                }
            }
            // Título del anexo: negrita Calibri 10, centrado y en dos líneas.
            append("<xf fontId=\"${styles.length()+1}\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\">")
            append("<alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>")
            append("</cellXfs></styleSheet>")
        }

        val dir=File(context.cacheDir,"exports").apply{mkdirs()}
        val target=File(dir,"VT_${report.number.ifBlank{folder.name}.replace(Regex("[^A-Za-z0-9._-]"),"_").take(44)}_${System.currentTimeMillis()}.xlsx")
        try {
        ZipOutputStream(FileOutputStream(target).buffered()).use { zip ->
            write(zip,"[Content_Types].xml",buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                append("<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>")
                append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
                for(i in 1..2) {
                    append("<Override PartName=\"/xl/worksheets/sheet$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
                    append("<Override PartName=\"/xl/drawings/drawing$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>")
                }
                append("</Types>")
            })
            write(zip,"_rels/.rels","<Relationships xmlns=\"$PKGREL\"><Relationship Id=\"rId1\" Type=\"$REL/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            write(zip,"xl/workbook.xml","<workbook xmlns=\"$NS\" xmlns:r=\"$REL\"><sheets><sheet name=\"FORMATO OFICIAL VT\" sheetId=\"1\" r:id=\"rId1\"/><sheet name=\"ANEXO FOTOGRÁFICO\" sheetId=\"2\" r:id=\"rId2\"/></sheets><calcPr calcId=\"0\"/></workbook>")
            write(zip,"xl/_rels/workbook.xml.rels","<Relationships xmlns=\"$PKGREL\"><Relationship Id=\"rId1\" Type=\"$REL/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"$REL/worksheet\" Target=\"worksheets/sheet2.xml\"/><Relationship Id=\"rId3\" Type=\"$REL/styles\" Target=\"styles.xml\"/></Relationships>")
            write(zip,"xl/styles.xml",styleXml)
            write(zip,"xl/worksheets/sheet1.xml",sheet1.toString())
            write(zip,"xl/worksheets/sheet2.xml",sheet2.toString())
            for(sheet in 1..2){
                write(zip,"xl/worksheets/_rels/sheet$sheet.xml.rels",
                    "<Relationships xmlns=\"$PKGREL\"><Relationship Id=\"rId1\" Type=\"$REL/drawing\" Target=\"../drawings/drawing$sheet.xml\"/></Relationships>")
                val pics=pictures.filter { it.sheet==sheet }
                val drawing=StringBuilder("<xdr:wsDr xmlns:xdr=\"$DRAW\" xmlns:a=\"$A\" xmlns:r=\"$REL\">")
                pics.forEachIndexed { i,pic->
                    drawing.append("<xdr:twoCellAnchor editAs=\"oneCell\"><xdr:from>")
                    drawing.append("<xdr:col>${pic.col}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${pic.row}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>")
                    drawing.append("<xdr:to><xdr:col>${pic.endCol}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${pic.endRow}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>")
                    drawing.append("<xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"${i+1}\" name=\"Fotografía ${i+1}\" descr=\"${esc(pic.description)}\"/><xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr></xdr:nvPicPr>")
                    drawing.append("<xdr:blipFill><a:blip r:embed=\"rId${i+1}\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>")
                    val widthEmu=(pic.endCol-pic.col).coerceAtLeast(1)*450000L
                    val heightEmu=(pic.endRow-pic.row).coerceAtLeast(1)*190500L
                    drawing.append("<xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$widthEmu\" cy=\"$heightEmu\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:twoCellAnchor>")
                }
                if(sheet==1) drawing.append(VtWeldSymbols.drawingXml(
                    if(report.showInspectionDetail)0 else 14))
                frames.filter { it.sheet==sheet }.forEachIndexed { i,frame ->
                    drawing.append(VtPhotoFrameXml.shape(frame,500000+i))
                }
                drawing.append("</xdr:wsDr>")
                write(zip,"xl/drawings/drawing$sheet.xml",drawing.toString())
                val rels=buildString {
                    append("<Relationships xmlns=\"$PKGREL\">")
                    pics.forEachIndexed { i,_ ->
                        append("<Relationship Id=\"rId${i+1}\" Type=\"$REL/image\" Target=\"../media/s${sheet}_p${i+1}.jpg\"/>")
                    }
                    append("</Relationships>")
                }
                write(zip,"xl/drawings/_rels/drawing$sheet.xml.rels",rels)
                pics.forEachIndexed { i,pic -> writeImage(zip,"xl/media/s${sheet}_p${i+1}.jpg",pic.source) }
            }
        }
        } finally {
            staging.deleteRecursively()
        }
        return target
    }
}
