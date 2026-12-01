package ec.espol.inspeccionphotos

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * Cinco trazos DrawingML originales del XLSX (fila de nomenclatura):
 * filete = tres segmentos, ranura en V = dos segmentos.
 * Se restauran como líneas vectoriales tanto en PDF como en Excel.
 */
internal object VtWeldSymbols {
    private data class Segment(
        val fromX:Int,val fromRow:Int,val fromY:Int,
        val toX:Int,val toRow:Int,val toY:Int,
        val offX:Int,val offY:Int,val width:Int,val height:Int,
        val flipV:Boolean=false
    )
    // Anclajes y geometría procedentes del dibujo oficial, sin fotografías.
    private val original=listOf(
        Segment(20123,110,26831,93908,111,6708,1667948,9075581,73785,132277),
        Segment(93908,110,20123,154278,111,6709,1741733,9068873,60370,138986,true),
        Segment(0,108,154278,140862,108,154278,1647825,9003003,140862,0),
        Segment(0,108,0,134155,109,6707,1647825,8848725,134155,159107),
        Segment(6707,108,0,6707,109,0,1654532,8848725,0,152400)
    )

    fun drawPdf(canvas:Canvas,xs:FloatArray,ys:FloatArray,
                scaleY:Float,rowOffset:Int=0) {
        if(xs.size<=8 || ys.size<=43+rowOffset) return
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.rgb(77,129,190)
            style=Paint.Style.STROKE
            strokeWidth=1.75f/scaleY.coerceAtLeast(.15f)
            strokeCap=Paint.Cap.SQUARE
        }
        original.forEach { line ->
            val x1=xs[8]+line.fromX/12700f
            val x2=xs[8]+line.toX/12700f
            val y1=ys[line.fromRow-68+rowOffset]+line.fromY/12700f
            val y2=ys[line.toRow-68+rowOffset]+line.toY/12700f
            if(line.flipV) canvas.drawLine(x1,y2,x2,y1,paint)
            else canvas.drawLine(x1,y1,x2,y2,paint)
        }
    }

    /** Shapes DrawingML reales: Excel puede editar los conectores. */
    fun drawingXml(rowOffset:Int=0):String = buildString {
        original.forEachIndexed { i,line ->
            append("<xdr:twoCellAnchor editAs=\"oneCell\">")
            append("<xdr:from><xdr:col>8</xdr:col><xdr:colOff>${line.fromX}</xdr:colOff>")
            append("<xdr:row>${line.fromRow+rowOffset}</xdr:row><xdr:rowOff>${line.fromY}</xdr:rowOff></xdr:from>")
            append("<xdr:to><xdr:col>8</xdr:col><xdr:colOff>${line.toX}</xdr:colOff>")
            append("<xdr:row>${line.toRow+rowOffset}</xdr:row><xdr:rowOff>${line.toY}</xdr:rowOff></xdr:to>")
            append("<xdr:cxnSp><xdr:nvCxnSpPr><xdr:cNvPr id=\"${200+i}\" name=\"Simbolo soldadura ${i+1}\"/>")
            append("<xdr:cNvCxnSpPr/></xdr:nvCxnSpPr><xdr:spPr><a:xfrm")
            if(line.flipV) append(" flipV=\"1\"")
            append("><a:off x=\"${line.offX}\" y=\"${line.offY}\"/>")
            append("<a:ext cx=\"${line.width}\" cy=\"${line.height}\"/></a:xfrm>")
            append("<a:prstGeom prst=\"line\"><a:avLst/></a:prstGeom>")
            append("<a:ln w=\"19050\"><a:solidFill><a:srgbClr val=\"4D81BE\"/></a:solidFill></a:ln>")
            append("</xdr:spPr></xdr:cxnSp><xdr:clientData/></xdr:twoCellAnchor>")
        }
    }
}
