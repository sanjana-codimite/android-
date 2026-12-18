package com.crispstatus.app.ui.lab

import com.crispstatus.app.domain.LabSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LabSettingsFormTest {
    @Test
    fun `default settings round-trip through the form`() {
        val settings = LabSettings()
        assertEquals(settings, LabSettingsForm.parse(LabSettingsForm.texts(settings), settings))
    }

    @Test
    fun `lists are trimmed and switches come from the base`() {
        val base = LabSettings(fps = 25, denoise = true)
        val texts = mapOf(
            LabField.BITRATES to " 900,1200 , 4000",
            LabField.CLIP_SECONDS to "20",
            LabField.LENGTH_KBPS to "2000",
            LabField.LENGTH_SECONDS to "",
        )
        assertEquals(
            base.copy(bitratesKbps = listOf(900, 1200, 4000), clipSeconds = 20, lengthTestKbps = 2000, lengthTestSeconds = emptyList()),
            LabSettingsForm.parse(texts, base),
        )
    }

    @Test
    fun `mistakes are explained`() {
        assertNotNull(LabSettingsForm.error(LabField.BITRATES, ""))
        assertNotNull(LabSettingsForm.error(LabField.BITRATES, "800, fast"))
        assertNotNull(LabSettingsForm.error(LabField.BITRATES, "50"))
        assertNotNull(LabSettingsForm.error(LabField.CLIP_SECONDS, "120"))
        assertNotNull(LabSettingsForm.error(LabField.LENGTH_SECONDS, "30, 60, 70, 80, 90"))
        assertNull(LabSettingsForm.error(LabField.LENGTH_SECONDS, ""))
        assertNull(LabSettingsForm.parse(LabSettingsForm.texts(LabSettings()) + (LabField.CLIP_SECONDS to "x"), LabSettings()))
    }
}
