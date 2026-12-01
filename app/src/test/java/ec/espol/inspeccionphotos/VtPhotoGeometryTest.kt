package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtPhotoGeometryTest {
    @Test fun horizontalPhotoKeepsExactAspectAndCentersWithinFrame() {
        val r=VtPhotoGeometry.contain(10f,20f,200f,200f,4000,2000)
        assertEquals(200f,r.width,0.001f)
        assertEquals(100f,r.height,0.001f)
        assertEquals(10f,r.left,0.001f)
        assertEquals(70f,r.top,0.001f)
        assertEquals(210f,r.right,0.001f)
        assertEquals(170f,r.bottom,0.001f)
    }

    @Test fun verticalPhotoBorderIsOnImageNotBlankSlot() {
        val r=VtPhotoGeometry.contain(10f,20f,200f,200f,1000,2000)
        assertEquals(100f,r.width,0.001f)
        assertEquals(200f,r.height,0.001f)
        assertEquals(60f,r.left,0.001f)
        assertEquals(160f,r.right,0.001f)
        assertEquals(20f,r.top,0.001f)
        assertEquals(220f,r.bottom,0.001f)
    }

    @Test fun thumbnailNeverExceedsAvailableCellOrDistortsRatio() {
        for((w,h) in listOf(400 to 300,300 to 400,1200 to 120,60 to 1100)) {
            val r=VtPhotoGeometry.contain(0f,0f,160f,90f,w,h)
            assertTrue(r.width<=160.001f && r.height<=90.001f)
            assertEquals(w.toFloat()/h.toFloat(),r.width/r.height,0.001f)
        }
    }
}
