package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtOfficialTextFitTest {
    private val width:(String)->Float={it.length.toFloat()}
    @Test fun originalLabelsThatFitRemainUnchanged(){
        assertEquals(listOf("Flexómetro"),VtOfficialTextFit.visible(
            listOf("Flexómetro"),1,40f,width))
    }
    @Test fun neverOverflowCellOrLoseTruncationIndicator(){
        val text=VtOfficialTextFit.visible(
            listOf("Junta soldada en unión de Patines Sup."),1,14f,width).single()
        assertTrue(text.endsWith("…"))
        assertTrue(text.length<=14)
    }
    @Test fun restrictLineCountAndIdentifyTruncation(){
        val lines=VtOfficialTextFit.visible(listOf("primero","segundo","tercero"),2,20f,width)
        assertEquals(listOf("primero","segundo…"),lines)
    }
}
