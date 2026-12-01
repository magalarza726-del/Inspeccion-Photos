package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

/** Regresión para los símbolos DrawingML y la configuración del informe. */
class VtFormattingOptionsTest {
    @Test fun weldingLegendExportsFiveOriginalVectorSegments() {
        val xml=VtWeldSymbols.drawingXml()
        assertEquals(5,Regex("<xdr:cxnSp>").findAll(xml).count())
        assertTrue(xml.contains("flipV=\"1\""))
        assertTrue(xml.contains("4D81BE"))
        assertTrue(xml.contains("<xdr:row>108</xdr:row>"))
    }

    @Test fun photoNamesCanBeHiddenWithoutChangingGrid() {
        val report=VtReport(folderId="prueba",photoColumns=3,photoRows=3,showPhotoNames=false)
        assertFalse(report.showPhotoNames)
        assertEquals(9,VtPhotoLayout.capacity(report))
        assertTrue(VtReport(folderId="otro").showPhotoNames)
    }
}
