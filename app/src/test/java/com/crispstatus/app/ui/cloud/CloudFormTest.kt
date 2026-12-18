package com.crispstatus.app.ui.cloud

import com.crispstatus.app.cloud.CloudSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudFormTest {
    private val valid = mapOf(
        CloudField.PHONE_NUMBER_ID to " 106540352242922 ",
        CloudField.TOKEN to " EAAtoken\n",
        CloudField.BUSINESS_NUMBER to "+1 555 010 0123",
        CloudField.OWNER_NUMBER to "+94 77 123 4567",
    )

    @Test
    fun `valid fields are trimmed and normalized`() {
        assertEquals(
            CloudFormValues("106540352242922", "15550100123", "94771234567", "EAAtoken"),
            CloudForm.parse(valid, hasSavedToken = false),
        )
    }

    @Test
    fun `an empty token keeps the saved one but is required the first time`() {
        val noToken = valid + (CloudField.TOKEN to "")
        assertNull(CloudForm.parse(noToken, hasSavedToken = true)!!.token)
        assertNull(CloudForm.parse(noToken, hasSavedToken = false))
    }

    @Test
    fun `mistakes are explained`() {
        assertNotNull(CloudForm.error(CloudField.TOKEN, "EAA token", hasSavedToken = false))
        assertNotNull(CloudForm.error(CloudField.PHONE_NUMBER_ID, "abc", hasSavedToken = false))
        assertNotNull(CloudForm.error(CloudField.OWNER_NUMBER, "0771234567", hasSavedToken = false))
        assertNull(CloudForm.parse(valid + (CloudField.OWNER_NUMBER to "077"), hasSavedToken = true))
    }

    @Test
    fun `stored settings fill the form without the token`() {
        val texts = CloudForm.texts(CloudSettings("1065", "15550100123", "94771234567", hasToken = true))
        assertEquals("", texts[CloudField.TOKEN])
        assertEquals("+15550100123", texts[CloudField.BUSINESS_NUMBER])
        assertEquals("1065", texts[CloudField.PHONE_NUMBER_ID])
    }

    @Test
    fun `window text`() {
        val now = 1_000_000_000L
        assertTrue(CloudForm.windowText(CloudSettings(activatedAtMillis = now - 1000), now).startsWith("Window open until"))
        assertTrue(CloudForm.windowText(CloudSettings(), now).startsWith("Window probably closed"))
    }
}
