package ec.espol.inspeccionphotos

import org.json.JSONArray
import org.json.JSONObject

/**
 * Segunda página VT:
 * - con Detalle: plantilla original íntegra
 * - sin Detalle (predeterminado): esquema ampliado y centrado, Denominación
 *   en todo el ancho, Nomenclatura debajo y leyenda inferior cerrada.
 *
 * La geometría se calcula una sola vez y la comparten el PDF y el Excel.
 * Las claves originales de las celdas se preservan en el índice 7 como
 * referencia de datos, mientras la referencia A1 se actualiza de posición.
 */
internal object VtCompactTemplate {
    private var compact:JSONObject?=null
    private var expanded:JSONObject?=null

    /**
     * Denominación ahora ocupa las filas 115..125. Los encabezados
     * de las filas 118 y 123 tienen igual altura; sus campos 119..122
     * y 124..125, también. El esquema (filas 90..114) cede un pequeño
     * espacio para conservar el alto total A4 y la posición del pie.
     */
    internal fun equalizeDenominationRows(original:List<Double>):List<Double> {
        require(original.size>=70)
        val heights=original.toMutableList()
        fun at(row:Int)=row-69
        val headerTarget=heights[at(118)]
        val valueTarget=(119..122).sumOf { heights[at(it)] }
        val headerDelta=(headerTarget-heights[at(123)]).coerceAtLeast(0.0)
        val valueDelta=(valueTarget-heights[at(124)]-heights[at(125)]).coerceAtLeast(0.0)
        val needed=headerDelta+valueDelta
        if(needed==0.0)return heights
        val donors=(90..114).toList()
        val minimumBlankHeight=4.0
        val capacity=donors.sumOf { (heights[at(it)]-minimumBlankHeight).coerceAtLeast(0.0) }
        // Evitar extender el contenido sobre la leyenda inferior.
        if(capacity < needed-0.001)return heights
        heights[at(123)]+=headerDelta
        heights[at(124)]+=valueDelta/2.0
        heights[at(125)]+=valueDelta/2.0
        var remaining=needed
        donors.forEachIndexed { i,row ->
            val available=(original[at(row)]-minimumBlankHeight).coerceAtLeast(0.0)
            val discount=if(i==donors.lastIndex)remaining else needed*available/capacity
            heights[at(row)]-=discount
            remaining-=discount
        }
        return heights
    }

    @Synchronized
    fun forReport(source:JSONObject,showDetail:Boolean):JSONObject {
        if(showDetail) {
            expanded?.let { return it }
        } else {
            compact?.let { return it }
        }
        val copy=JSONObject(source.toString())
        // Reparar los rangos de lectura originales del Excel. En estas celdas
        // el contenido desborda columnas vacías (Excel lo muestra completo),
        // pero el Canvas previo recortaba el texto al primer ancho de columna.
        // Se extiende solo hacia celdas originalmente vacías, sin inventar
        // campos ni desplazar las secciones oficiales.
        val sourcePages=copy.getJSONArray("pages")
        for(p in 0 until sourcePages.length()) {
            val fixed=sourcePages.getJSONObject(p).getJSONArray("cells")
            for(i in 0 until fixed.length()) {
                val cell=fixed.getJSONArray(i)
                val span=VtOriginalTextSpans.effectiveColumns(cell.getString(0),
                    cell.getInt(3))
                if(span!=cell.getInt(3))cell.put(3,span)
            }
        }
        val page=copy.getJSONArray("pages").getJSONObject(1)
        val sizes=page.getJSONArray("rows")
        // Las dos filas de Denominación deben ocupar idéntica altura
        // de encabezado y de contenido: fila superior Material/Lote y fila
        // inferior Estado Superficial/Extensión. Redistribuir solamente el
        // espacio vacío de Nomenclatura, sin alterar el total de la página.
        if(!showDetail) {
            val adjusted=equalizeDenominationRows(
                List(sizes.length()) { sizes.getDouble(it) }
            )
            adjusted.forEachIndexed { index,height -> sizes.put(index,height) }
        }
        val widths=copy.getJSONArray("cols")
        fun offsets(a:JSONArray):FloatArray {
            val out=FloatArray(a.length()+1)
            for(i in 0 until a.length())out[i+1]=out[i]+a.getDouble(i).toFloat()
            return out
        }
        val x=offsets(widths)
        val y=offsets(sizes)
        val full=x.last()
        val legendEnd=y.last()
        fun line(h:Boolean,axis:Float,from:Float,to:Float,weight:Int=2)=
            JSONArray().put(if(h)"h" else "v").put(axis.toDouble())
                .put(from.toDouble()).put(to.toDouble()).put(weight)
        fun pos(row:Int)=y[(row-69).coerceIn(0,y.lastIndex)]
        val borderBottom=line(true,legendEnd,0f,full,3)
        if(showDetail) {
            page.getJSONArray("lines").put(borderBottom)
            return copy.also { expanded=it }
        }

        val sourceCells=page.getJSONArray("cells")
        val byReference=mutableMapOf<String,JSONArray>()
        for(i in 0 until sourceCells.length()){
            val a=sourceCells.getJSONArray(i)
            byReference[a.getString(0)]=a
        }
        val resultCells=JSONArray()
        fun excelCol(c:Int):String {
            var v=c
            var s=""
            while(v>0){v--;s=('A'+v%26)+s;v/=26}
            return s
        }
        fun sourceCell(ref:String,col:Int,row:Int,w:Int,h:Int=1,
                       text:String?=null,bind:Boolean=true,styleRef:String=ref) {
            val style=byReference[styleRef]?.getInt(5) ?:0
            val original=byReference[ref]
            val label=text ?: original?.getString(6) ?: ""
            resultCells.put(JSONArray()
                .put("${excelCol(col)}$row")
                .put(col).put(row-68).put(w).put(h)
                .put(style).put(label).put(if(bind)ref else ""))
        }
        for(i in 0 until sourceCells.length()){
            val a=sourceCells.getJSONArray(i)
            // En el atlas, [2] es una fila RELATIVA a la página 69..138.
            val row=a.getInt(2)+68
            if(row<=87 || row>=136)resultCells.put(JSONArray(a.toString()))
        }

        // La nomenclatura del Excel original ocupa diez filas. Reducimos
        // el panel anterior (16 filas) a esa altura; el espacio liberado
        // pasa al esquema, que puede alojar las figuras más grandes.
        sourceCell("A88",1,88,36,1)
        // Denominación conserva la anchura completa y las dos columnas.
        sourceCell("Z90",1,115,36,1,"DENOMINACIÓN",false,"A106")
        sourceCell("Z92",1,116,36,2)
        sourceCell("Z94",1,118,18)
        sourceCell("AE94",19,118,18)
        sourceCell("Z96",1,119,18)
        sourceCell("AE96",19,119,18)
        sourceCell("Z97",1,120,18)
        sourceCell("Z98",1,121,18)
        sourceCell("AE98",19,121,18)
        sourceCell("Z99",1,122,18)
        sourceCell("Z100",1,123,18)
        sourceCell("AE100",19,123,18)
        sourceCell("Z102",1,124,18,2)
        sourceCell("AE102",19,124,18)
        sourceCell("AE103",19,125,18)

        // Nomenclatura vuelve a su altura original (cabecera y nueve
        // filas de letras/símbolos) sin eliminar ninguna definición.
        sourceCell("A106",1,126,36)
        for(i in 0 until sourceCells.length()){
            val a=sourceCells.getJSONArray(i)
            val oldRow=a.getInt(2)+68
            if(oldRow !in 107..115)continue
            val col=a.getInt(1)
            val target=oldRow+20
            val ref=a.getString(0)
            sourceCell(ref,col,target,a.getInt(3),a.getInt(4))
        }
        // Validación de coordenadas de la plantilla: la segunda página
        // tiene filas locales 1..70 aunque sus referencias sean 69..138.
        for(i in 0 until resultCells.length()) {
            require(resultCells.getJSONArray(i).getInt(2) in 1..sizes.length()) {
                "Fila VT fuera de la segunda página"
            }
        }
        page.put("cells",resultCells)

        // Usar solo los bordes originales del encabezado. El resto se
        // reconstruye con los límites de las nuevas secciones.
        val oldLines=page.getJSONArray("lines")
        val borders=JSONArray()
        val headerEnd=pos(88)
        for(i in 0 until oldLines.length()){
            val seg=oldLines.getJSONArray(i)
            val horizontal=seg.getString(0)=="h"
            val fixed=seg.getDouble(1).toFloat()
            val from=seg.getDouble(2).toFloat()
            val to=seg.getDouble(3).toFloat()
            if(horizontal) {
                if(fixed<=headerEnd+.04f)borders.put(JSONArray(seg.toString()))
            } else if(from<headerEnd-.04f){
                borders.put(line(false,fixed,from,minOf(to,headerEnd),seg.getInt(4)))
            }
        }
        fun h(row:Int,weight:Int=2){borders.put(line(true,pos(row),0f,full,weight))}
        fun v(column:Int,start:Int,end:Int,weight:Int=2){
            borders.put(line(false,x[column],pos(start),pos(end),weight))
        }
        // Bordes basados en los nuevos límites reales, no en las filas
        // anteriores; así no quedan líneas atravesando texto y casillas.
        h(88,3);h(89,3);h(115,3);h(116,3)
        h(118);h(119);h(123);h(124);h(126,3)
        v(0,88,139,3);v(36,88,139,3)
        v(18,118,126,2)
        // Nomenclatura en tres columnas, a la altura del Excel original.
        h(127,3);h(136,3)
        v(8,127,136);v(15,127,136)
        // La leyenda de defectos debe cerrar también por debajo.
        h(139,3)
        page.put("lines",borders)

        val originalFills=page.getJSONArray("fills")
        val fills=JSONArray()
        for(i in 0 until originalFills.length()){
            val a=originalFills.getJSONArray(i)
            if(a.getInt(1)<=19)fills.put(JSONArray(a.toString()))
        }
        page.put("fills",fills)

        // Acotar el incremento del 50 % únicamente cuando fuera necesario
        // para no deformar las figuras ni invadir Denominación.
        val sourceImages=page.getJSONArray("img")
        val images=JSONArray()
        // 4 % de separación permite mantener el aumento objetivo del 50 %.
        val gap=full*.04f
        val slotW=(full-gap)/2f
        val availableH=pos(115)-pos(89)
        for(i in 0 until sourceImages.length()) {
            val img=sourceImages.getJSONArray(i)
            val id=img.getInt(0)
            if(id!=2 && id!=3){
                images.put(JSONArray(img.toString()))
                continue
            }
            val originalW=img.getDouble(3).toFloat()
            val originalH=img.getDouble(4).toFloat()
            val factor=minOf(1.5f,slotW*.99f/originalW,
                availableH*.94f/originalH)
            val w=originalW*factor
            val height=originalH*factor
            val cx=if(id==2)slotW/2f else full-slotW/2f
            val cy=(pos(89)+pos(115))/2f
            images.put(JSONArray().put(id)
                .put((cx-w/2f).toDouble()).put((cy-height/2f).toDouble())
                .put(w.toDouble()).put(height.toDouble()))
        }
        page.put("img",images)
        return copy.also { compact=it }
    }
}
