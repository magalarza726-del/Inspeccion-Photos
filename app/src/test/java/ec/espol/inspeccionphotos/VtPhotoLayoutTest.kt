package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtPhotoLayoutTest {
    private fun evidence(n:Int)= (1..n).map { i ->
        VtEvidence(PhotoItem("foto_$i.jpg","/tmp/foto_$i.jpg"),"Proyecto","folder")
    }
    @Test fun sixPhotosThreeByThreeFitOnePhotoPage() {
        val report=VtReport(folderId="folder",photoColumns=3,photoRows=3)
        val pages=VtPhotoLayout.groups(evidence(6),report)
        assertEquals(9,VtPhotoLayout.capacity(report))
        assertEquals(listOf(6),pages.map { it.size })
        assertEquals(4,2+pages.size+1) // 2 oficiales + fotos + firmas
    }
    @Test fun allGridSizesPreserveAllPhotos() {
        for(columns in 2..4) for(rows in 2..4) {
            val r=VtReport(folderId="folder",photoColumns=columns,photoRows=rows)
            val data=evidence(51)
            val pages=VtPhotoLayout.groups(data,r)
            assertEquals(data.map { it.key },pages.flatten().map { it.key })
            assertTrue(pages.all { it.size in 1..(columns*rows) })
            assertEquals((51+columns*rows-1)/(columns*rows),pages.size)
        }
    }
    @Test fun emptyListHasNoPhotoPages() {
        assertTrue(VtPhotoLayout.groups(emptyList(),VtReport("folder")).isEmpty())
    }
}
