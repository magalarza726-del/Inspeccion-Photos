package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtPhotoFrameTest {
    @Test fun generalFrameDefaultsOnAndIsIndependentFromPhotoCount() {
        val report=VtReport(folderId="a",photoColumns=3,photoRows=3)
        assertTrue(report.showPhotoPageFrame)
        val withoutFrame=report.copy(showPhotoPageFrame=false)
        assertFalse(withoutFrame.showPhotoPageFrame)
        assertEquals(VtPhotoLayout.capacity(report),VtPhotoLayout.capacity(withoutFrame))
    }

    @Test fun framedPhotoAndPageExportAsEditableTransparentShapes() {
        val individual=VtPhotoFrameXml.shape(VtFrameBox(2,0,30,5,42,false),500001)
        val overall=VtPhotoFrameXml.shape(VtFrameBox(2,0,20,15,65,true),500002)
        assertTrue(individual.contains("<xdr:sp>"))
        assertTrue(individual.contains("<a:noFill/>"))
        assertTrue(overall.contains("Marco general fotográfico"))
        assertTrue(individual.contains("Marco individual fotográfico"))
        assertTrue(overall.contains("w=\"19050\""))
        assertTrue(individual.contains("w=\"11430\""))
        assertTrue(overall.contains("<xdr:row>65</xdr:row>"))
    }
}
