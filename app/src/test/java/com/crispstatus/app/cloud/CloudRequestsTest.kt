package com.crispstatus.app.cloud

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MultipartBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudRequestsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val config = CloudConfig(
        phoneNumberId = "123456789012345",
        token = "EAAtesttoken",
        businessNumber = "15550100123",
        ownerNumber = "94770000000",
    )

    private fun json(text: String) = Json.parseToJsonElement(text)

    private fun bodyText(body: okhttp3.RequestBody) = Buffer().also { body.writeTo(it) }.readUtf8()

    @Test
    fun `upload posts the file as multipart to the media edge`() {
        val file = folder.newFile("part1.mp4").apply { writeBytes(ByteArray(200_000) { 7 }) }
        var lastProgress = 0f
        val request = CloudRequests.upload(config, file, "video/mp4") { lastProgress = it }

        assertEquals("POST", request.method)
        assertEquals("https://graph.facebook.com/${CloudRequests.GRAPH_VERSION}/123456789012345/media", request.url.toString())
        assertEquals("Bearer EAAtesttoken", request.header("Authorization"))
        val body = request.body as MultipartBody
        assertEquals(MultipartBody.FORM, body.type)
        val parts = body.parts.map { it.headers?.get("Content-Disposition") to it.body }
        assertEquals(
            listOf(
                "form-data; name=\"messaging_product\"",
                "form-data; name=\"type\"",
                "form-data; name=\"file\"; filename=\"part1.mp4\"",
            ),
            parts.map { it.first },
        )
        assertEquals("whatsapp", bodyText(parts[0].second))
        assertEquals("video/mp4", bodyText(parts[1].second))
        assertEquals("video/mp4", parts[2].second.contentType().toString())
        assertEquals(file.length(), parts[2].second.contentLength())

        // Writing the request reports progress up to the whole file.
        bodyText(body)
        assertEquals(1f, lastProgress)
    }

    @Test
    fun `video message has the documented JSON`() {
        val request = CloudRequests.mediaMessage(config, "MEDIA_ID", "video/mp4")
        assertEquals("https://graph.facebook.com/${CloudRequests.GRAPH_VERSION}/123456789012345/messages", request.url.toString())
        assertEquals("Bearer EAAtesttoken", request.header("Authorization"))
        assertEquals(
            json("""{"messaging_product":"whatsapp","recipient_type":"individual","to":"94770000000","type":"video","video":{"id":"MEDIA_ID"}}"""),
            json(bodyText(request.body!!)),
        )
    }

    @Test
    fun `image and text messages`() {
        assertEquals(
            json("""{"messaging_product":"whatsapp","recipient_type":"individual","to":"94770000000","type":"image","image":{"id":"IMG"}}"""),
            json(bodyText(CloudRequests.mediaMessage(config, "IMG", "image/jpeg").body!!)),
        )
        assertEquals(
            json("""{"messaging_product":"whatsapp","recipient_type":"individual","to":"94770000000","type":"text","text":{"body":"Crisp Status connected"}}"""),
            json(bodyText(CloudRequests.textMessage(config, "Crisp Status connected").body!!)),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `other file types can't be sent`() {
        CloudRequests.messageType("audio/aac")
    }

    @Test
    fun `the token never appears in the URL or the config's text`() {
        val request = CloudRequests.textMessage(config, "hi")
        assertFalse(request.url.toString().contains(config.token))
        assertFalse(config.toString().contains(config.token))
    }

    @Test
    fun `only https graph facebook com is allowed`() {
        assertTrue(CloudHttp.isAllowed("https://graph.facebook.com/v27.0/1/media".toHttpUrl()))
        assertFalse(CloudHttp.isAllowed("http://graph.facebook.com/v27.0/1/media".toHttpUrl()))
        assertFalse(CloudHttp.isAllowed("https://example.com/".toHttpUrl()))
        assertFalse(CloudHttp.isAllowed("https://graph.facebook.com.example.com/".toHttpUrl()))
    }
}
