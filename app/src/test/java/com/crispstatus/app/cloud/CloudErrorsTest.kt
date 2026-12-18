package com.crispstatus.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class CloudErrorsTest {
    private fun meta(code: Int?, http: Int = 400, subcode: Int? = null, details: String? = null) =
        CloudApiException(http, code, subcode, "(#$code) message from Meta", details, "trace")

    @Test
    fun `closed window offers Open chat`() {
        val problem = CloudErrors.describe(meta(131047))
        assertEquals(CloudAction.OPEN_CHAT, problem.action)
        assertTrue(problem.message.contains("send any message, then try again"))
    }

    @Test
    fun `invalid or expired token sends you to Cloud settings`() {
        assertEquals(CloudAction.CLOUD_SETTINGS, CloudErrors.describe(meta(190, http = 401)).action)
        assertEquals(CloudAction.CLOUD_SETTINGS, CloudErrors.describe(meta(null, http = 401)).action)
        assertTrue(CloudErrors.describe(meta(190)).message.contains("access token"))
    }

    @Test
    fun `setup problems explain the step to fix`() {
        assertTrue(CloudErrors.describe(meta(131030)).message.contains("setup step 3"))
        assertTrue(CloudErrors.describe(meta(133010)).message.contains("docs/cloud-setup.md"))
        assertTrue(CloudErrors.describe(meta(10)).message.contains("whatsapp_business_messaging"))
        assertTrue(CloudErrors.describe(meta(100, subcode = 33)).message.contains("Phone number ID"))
    }

    @Test
    fun `locked account keeps normal sharing`() {
        val problem = CloudErrors.describe(meta(131031))
        assertEquals(CloudAction.NONE, problem.action)
        assertTrue(problem.message.contains("Normal sharing still works"))
    }

    @Test
    fun `other Meta errors are shown as Meta wrote them`() {
        val problem = CloudErrors.describe(meta(131053, details = "Unable to upload the media"))
        assertEquals("Meta says: (#131053) message from Meta (Unable to upload the media)", problem.message)
        assertEquals(CloudAction.NONE, problem.action)
    }

    @Test
    fun `network and app errors`() {
        assertTrue(CloudErrors.describe(SocketTimeoutException()).message.contains("didn't answer in time"))
        assertTrue(CloudErrors.describe(IOException("no route")).message.contains("Can't reach"))
        assertEquals(CloudAction.CLOUD_SETTINGS, CloudErrors.describe(CloudSetupException("Fill in")).action)
        assertEquals("Too big", CloudErrors.describe(CloudLimitException("Too big")).message)
    }
}
