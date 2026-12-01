package ec.espol.inspeccionphotos

/**
 * El Excel oficial permite que ciertas etiquetas sin merge se lean sobre
 * columnas contiguas vacías. Un PDF Canvas no reproduce ese comportamiento
 * automáticamente. Declarar sus rangos de lectura evita cortar las palabras.
 *
 * Los rangos terminan ANTES del campo siguiente: no superponen casillas.
 */
internal object VtOriginalTextSpans {
    private val expanded=mapOf(
        "T25" to 6,  // Lupa de mano: T:Y, antes de casilla Z
        "T27" to 6,  // Flexómetro: T:Y, antes de casilla Z
        "J109" to 6, // Soldadura de Filete: J:O, antes de P
        "J111" to 6, // Soldadura de ranura en V: J:O
        "AA109" to 10 // Junta soldada en unión de Patines Sup.: AA:AJ
    )
    fun effectiveColumns(originalReference:String,originalWidth:Int):Int =
        maxOf(originalWidth,expanded[originalReference]?:originalWidth)
}
