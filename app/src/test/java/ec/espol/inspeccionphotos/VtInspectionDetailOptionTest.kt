package ec.espol.inspeccionphotos

import org.junit.Assert.*
import org.junit.Test

class VtInspectionDetailOptionTest {
    @Test fun inspectionDetailIsHiddenByDefaultAndToggleDoesNotLoseJoints() {
        val saved=VtReport(folderId="f",joints=listOf(VtJoint(number="J1")))
        assertFalse(saved.showInspectionDetail)
        val toggled=saved.copy(showInspectionDetail=true)
        assertTrue(toggled.showInspectionDetail)
        assertEquals(saved.joints,toggled.joints)
        assertFalse(toggled.copy(showInspectionDetail=false).showInspectionDetail)
    }
}
