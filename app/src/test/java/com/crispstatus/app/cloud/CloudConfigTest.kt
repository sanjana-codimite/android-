package com.crispstatus.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class CloudConfigTest {
    @Test
    fun `phone numbers become digits in international format`() {
        assertEquals("94771234567", PhoneNumbers.normalize("+94 77 123 4567"))
        assertEquals("94771234567", PhoneNumbers.normalize("0094771234567"))
        assertEquals("15550100123", PhoneNumbers.normalize(" +1 (555) 010-0123 "))
        assertEquals("15550100123", PhoneNumbers.normalize("1.555.010.0123"))
    }

    @Test
    fun `numbers that aren't international are refused`() {
        assertNull(PhoneNumbers.normalize("0771234567")) // local format
        assertNull(PhoneNumbers.normalize("+1234")) // too short
        assertNull(PhoneNumbers.normalize("+1234567890123456")) // too long
        assertNull(PhoneNumbers.normalize("+94 77 abc 4567"))
        assertNull(PhoneNumbers.normalize(""))
    }

    @Test
    fun `masks numbers and checks phone number IDs`() {
        assertEquals("•••4567", PhoneNumbers.mask("94771234567"))
        assertTrue(PhoneNumbers.isPhoneNumberId("106540352242922"))
        assertFalse(PhoneNumbers.isPhoneNumberId("10654-0352"))
        assertFalse(PhoneNumbers.isPhoneNumberId("123"))
    }

    @Test
    fun `wa me links`() {
        assertEquals("https://wa.me/15550100123?text=Start", CloudLinks.activate("15550100123"))
        assertEquals("https://wa.me/15550100123", CloudLinks.chat("15550100123"))
    }

    @Test
    fun `Cloud delivery is ready only when complete and tested`() {
        val complete = CloudSettings("1065", "15550100123", "94771234567", hasToken = true)
        assertTrue(complete.isComplete)
        assertFalse(complete.ready)
        assertTrue(complete.copy(verified = true).ready)
        assertFalse(complete.copy(hasToken = false, verified = true).ready)
        assertFalse(CloudSettings().ready)
    }

    @Test
    fun `the window estimate lasts 24 hours from Activate`() {
        val activated = 1_000_000_000L
        val settings = CloudSettings(activatedAtMillis = activated)
        val end = activated + TimeUnit.HOURS.toMillis(24)
        assertEquals(end, settings.windowOpenUntil(activated + 1))
        assertNull(settings.windowOpenUntil(end))
        assertNull(CloudSettings().windowOpenUntil(activated))
    }
}
