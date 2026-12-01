package ec.espol.inspeccionphotos

/** Ajuste sin recortes ni deformaciones, compartido por las salidas PDF y XLSX. */
internal data class VtImageBounds(
    val left:Float,val top:Float,val right:Float,val bottom:Float
) {
    val width:Float get()=right-left
    val height:Float get()=bottom-top
}
internal object VtPhotoGeometry {
    fun contain(left:Float,top:Float,slotWidth:Float,slotHeight:Float,
                imageWidth:Int,imageHeight:Int):VtImageBounds {
        require(slotWidth>0f && slotHeight>0f && imageWidth>0 && imageHeight>0)
        val scale=minOf(slotWidth/imageWidth.toFloat(),slotHeight/imageHeight.toFloat())
        val w=imageWidth*scale
        val h=imageHeight*scale
        val x=left+(slotWidth-w)/2f
        val y=top+(slotHeight-h)/2f
        return VtImageBounds(x,y,x+w,y+h)
    }
}
