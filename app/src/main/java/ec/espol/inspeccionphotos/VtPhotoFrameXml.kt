package ec.espol.inspeccionphotos

/** Rectángulos de los marcos fotográficos en coordenadas de celdas de Excel.
 * Los marcos son figuras DrawingML transparentes que no alteran las fotos.
 */
internal data class VtFrameBox(
    val sheet:Int,val left:Int,val top:Int,val right:Int,val bottom:Int,
    val group:Boolean=false
)

/** Dibujos de rectángulos editables, visibles en Excel y en impresión. */
internal object VtPhotoFrameXml {
    fun shape(frame:VtFrameBox,shapeId:Int):String {
        require(frame.left>=0 && frame.top>=0 &&
            frame.right>frame.left && frame.bottom>frame.top)
        val w=(frame.right-frame.left)*450000L
        val h=(frame.bottom-frame.top)*190500L
        val thickness=if(frame.group) 19050 else 11430
        val title=if(frame.group)"Marco general fotográfico" else "Marco individual fotográfico"
        return buildString {
            append("<xdr:twoCellAnchor editAs=\"oneCell\">")
            append("<xdr:from><xdr:col>").append(frame.left)
            append("</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>")
            append(frame.top).append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>")
            append("<xdr:to><xdr:col>").append(frame.right)
            append("</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>")
            append(frame.bottom).append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>")
            append("<xdr:sp><xdr:nvSpPr><xdr:cNvPr id=\"")
            append(shapeId).append("\" name=\"").append(title)
            append("\"/><xdr:cNvSpPr/></xdr:nvSpPr>")
            append("<xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/>")
            append("<a:ext cx=\"").append(w).append("\" cy=\"").append(h)
            append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>")
            append("<a:noFill/><a:ln w=\"").append(thickness)
            append("\"><a:solidFill><a:srgbClr val=\"000000\"/></a:solidFill>")
            append("</a:ln></xdr:spPr></xdr:sp>")
            append("<xdr:clientData/></xdr:twoCellAnchor>")
        }
    }
}
