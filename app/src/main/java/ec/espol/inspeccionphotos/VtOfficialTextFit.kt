package ec.espol.inspeccionphotos

/** Ajusta únicamente cadenas que exceden el área de impresión disponible.
 * Conserva los textos originales íntegros siempre que caben en su celda.
 */
internal object VtOfficialTextFit {
    fun visible(lines:List<String>,maxLines:Int,maxWidth:Float,
                measure:(String)->Float):List<String> {
        if(maxLines<=0 || lines.isEmpty())return emptyList()
        val shown=lines.take(maxLines).toMutableList()
        if(lines.size>maxLines) {
            shown[shown.lastIndex]=shown.last().trimEnd()+"…"
        }
        return shown.map { text ->
            if(measure(text)<=maxWidth)return@map text
            val dots="…"
            if(measure(dots)>maxWidth)return@map ""
            var lo=0
            var hi=text.length
            while(lo<hi) {
                val mid=(lo+hi+1)/2
                if(measure(text.take(mid)+dots)<=maxWidth)lo=mid
                else hi=mid-1
            }
            text.take(lo).trimEnd()+dots
        }
    }
}
