package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtCompactTemplateRowsTest {
    @Test fun bottomDenominationCellsMatchTopRowWithoutMovingFooter() {
        // Misma altura que la plantilla original, 70 filas (Excel 69..138).
        val rows=MutableList(70){12.0}
        fun i(row:Int)=row-69
        rows[i(117)]=6.0
        rows[i(118)]=15.95
        rows[i(119)]=15.0
        rows[i(134)]=6.0
        val adjusted=VtCompactTemplate.equalizeDenominationRows(rows)
        val expectedHeader=rows[i(112)]
        val expectedValue=(113..116).sumOf { rows[i(it)] }
        assertEquals(expectedHeader,adjusted[i(117)],0.001)
        assertEquals(expectedValue,adjusted[i(118)]+adjusted[i(119)],0.001)
        assertEquals(rows.sum(),adjusted.sum(),0.001)
        // El comienzo de la leyenda permanece exactamente en el mismo sitio.
        assertEquals(rows.take(i(136)).sum(),adjusted.take(i(136)).sum(),0.001)
        assertTrue((130..135).all { adjusted[i(it)]>=4.0 })
    }

    @Test fun alreadyEqualRowsRemainUntouched() {
        val rows=MutableList(70){12.0}
        rows[118-69]=24.0
        rows[119-69]=24.0
        assertEquals(rows,VtCompactTemplate.equalizeDenominationRows(rows))
    }
}
