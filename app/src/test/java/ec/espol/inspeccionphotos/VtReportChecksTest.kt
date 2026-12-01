package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtReportChecksTest {
    @Test
    fun validJointAndReportDoNotTriggerLengthErrors() {
        val report = VtReport(
            folderId = "folder-1", number = "VT-01", client = "Cliente",
            project = "Proyecto", joints = listOf(
                VtJoint(number = "J1", totalLengthM = "2,5",
                    inspectedLengthM = "1.5", result = "ACEPTAR")
            )
        )
        val evidence = listOf(
            VtEvidence(PhotoItem("foto1.jpg", "/no/image/for/unit/test"),
                "Proyecto / Elemento", "folder-1")
        )
        val warnings = VtReportChecks.warnings(report, evidence)
        assertFalse(warnings.any { it.contains("longitudes") })
        assertFalse(warnings.any { it.contains("Códigos de junta repetidos") })
    }

    @Test
    fun invalidLengthsAndRepeatedJointIdsAreDetected() {
        val report = VtReport(
            folderId = "folder", number = "VT-001", client = "A", project = "B",
            joints = listOf(
                VtJoint(number = "J2", totalLengthM = "2", inspectedLengthM = "3"),
                VtJoint(number = " j2 ", totalLengthM = "-1", inspectedLengthM = "0")
            )
        )
        val warnings = VtReportChecks.warnings(report, emptyList())
        assertTrue(warnings.any { it.contains("2 junta(s) con longitudes") })
        assertTrue(warnings.any { it.contains("Códigos de junta repetidos") })
        assertTrue(warnings.any { it.contains("2 junta(s) sin decisión") })
    }

    @Test
    fun evidenceCollectorWalksAllSubfolders() {
        val one = PhotoItem("uno.jpg", "/tmp/foto1.jpg")
        val two = PhotoItem("dos.jpg", "/tmp/foto2.jpg")
        val grandchild = Inspection("grandchild", "J1", "2026-11-30",
            photos = listOf(two))
        val root = Inspection("root", "Proyecto", "2026-11-30",
            photos = listOf(one),
            children = listOf(Inspection("element", "Viga", "2026-11-30",
                children = listOf(grandchild))))
        val collected = VtEvidenceCollector.collect(root)
        assertEquals(2, collected.size)
        assertEquals(one.id, collected[0].key)
        assertEquals(two.id, collected[1].key)
        assertEquals("Proyecto / Viga / J1", collected[1].folderPath)
    }

    @Test
    fun samePhotoKeepsStableIdWhenRenamedOrMoved() {
        val original = PhotoItem("a.jpg", "/tmp/a.jpg")
        val moved = original.copy(name = "b.jpg", path = "/tmp/b.jpg")
        assertEquals(original.id, moved.id)
        assertNotEquals(original.path, moved.path)
    }
}
