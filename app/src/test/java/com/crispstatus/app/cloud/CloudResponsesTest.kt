package com.crispstatus.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudResponsesTest {
    @Test
    fun `reads the media ID and the message ID`() {
        assertEquals("1234567890", CloudResponses.mediaId("""{"id":"1234567890"}"""))
        assertEquals(
            "wamid.HBgL",
            CloudResponses.messageId(
                """{"messaging_product":"whatsapp","contacts":[{"input":"94770000000","wa_id":"94770000000"}],
                   "messages":[{"id":"wamid.HBgL","message_status":"accepted"}]}""",
            ),
        )
    }

    @Test
    fun `reads a WhatsApp error`() {
        val error = CloudResponses.error(
            400,
            """{"error":{"message":"(#131047) Re-engagement message","type":"OAuthException","code":131047,
               "error_data":{"messaging_product":"whatsapp","details":"More than 24 hours have passed."},
               "fbtrace_id":"Az8or2yhqkZfEZ-_4Qn_Bam"}}""",
        )
        assertEquals(400, error.httpStatus)
        assertEquals(131047, error.code)
        assertNull(error.subcode)
        assertEquals("(#131047) Re-engagement message", error.metaMessage)
        assertEquals("More than 24 hours have passed.", error.details)
        assertEquals("Az8or2yhqkZfEZ-_4Qn_Bam", error.traceId)
    }

    @Test
    fun `reads a Graph error with a subcode and string error data`() {
        val error = CloudResponses.error(
            400,
            """{"error":{"message":"Unsupported post request.","code":100,"error_subcode":33,"error_data":"Object missing"}}""",
        )
        assertEquals(100, error.code)
        assertEquals(33, error.subcode)
        assertEquals("Object missing", error.details)
    }

    @Test
    fun `an answer that isn't JSON still becomes an error`() {
        val error = CloudResponses.error(502, "<html>Bad gateway</html>")
        assertNull(error.code)
        assertEquals("HTTP 502", error.metaMessage)
        assertEquals("<html>Bad gateway</html>", error.details)
    }

    @Test(expected = CloudApiException::class)
    fun `a success answer without an ID is an error`() {
        CloudResponses.messageId("""{"messaging_product":"whatsapp","messages":[]}""")
    }

    @Test(expected = CloudApiException::class)
    fun `an unreadable upload answer is an error`() {
        CloudResponses.mediaId("not json")
    }
}
