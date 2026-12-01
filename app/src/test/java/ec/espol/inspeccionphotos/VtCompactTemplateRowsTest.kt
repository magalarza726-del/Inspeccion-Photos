package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtCompactTemplateRowsTest {
    @Test fun bottomDenominationCellsMatchTopRowWithoutMovingFooter() {
        // Misma altura que la plantilla original, 70 filas (Excel 69..138).
        val rows=MutableList(70){12.0}
        fun i(row:Int)=row-69
        rows[i(118)]=15.95
        rows[i(123)]=6.0
        rows[i(124)]=15.0
        rows[i(125)]=12.0
        val adjusted=VtCompactTemplate.equalizeDenominationRows(rows)
        val expectedHeader=rows[i(118)]
        val expectedValue=(119..122).sumOf { rows[i(it)] }
        assertEquals(expectedHeader,adjusted[i(123)],0.001)
        assertEquals(expectedValue,adjusted[i(124)]+adjusted[i(125)],0.001)
        assertEquals(rows.sum(),adjusted.sum(),0.001)
        // El comienzo de la leyenda permanece exactamente en el mismo sitio.
        assertEquals(rows.take(i(136)).sum(),adjusted.take(i(136)).sum(),0.001)
        assertTrue((90..114).all { adjusted[i(it)]>=4.0 })
    }

    @Test fun alreadyEqualRowsRemainUntouched() {
        val rows=MutableList(70){12.0}
        rows[124-69]=24.0
        rows[125-69]=24.0
        assertEquals(rows,VtCompactTemplate.equalizeDenominationRows(rows))
    }
}
