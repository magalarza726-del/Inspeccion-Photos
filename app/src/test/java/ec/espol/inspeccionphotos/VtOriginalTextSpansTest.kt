package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtOriginalTextSpansTest {
    @Test fun fullOriginalWeldingLegendIsVisibleWithoutUsingNextField() {
        assertEquals(6,VtOriginalTextSpans.effectiveColumns("J109",1))
        assertEquals(6,VtOriginalTextSpans.effectiveColumns("J111",1))
        assertEquals(10,VtOriginalTextSpans.effectiveColumns("AA109",1))
    }
    @Test fun measuringToolsStopBeforeCheckboxColumn() {
        assertEquals(6,VtOriginalTextSpans.effectiveColumns("T25",1))
        assertEquals(6,VtOriginalTextSpans.effectiveColumns("T27",1))
        assertEquals(1,VtOriginalTextSpans.effectiveColumns("AI25",1))
    }
    @Test fun realOriginalMergesKeepTheirWidths() {
        assertEquals(36,VtOriginalTextSpans.effectiveColumns("A20",36))
        assertEquals(21,VtOriginalTextSpans.effectiveColumns("P107",21))
        assertEquals(10,VtOriginalTextSpans.effectiveColumns("AA111",10))
    }
}
