package com.crispstatus.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudHealthTest {
    // The shape of Meta's documented examples (health status page), with errors on several nodes.
    private val blocked = """
        {"health_status":{"can_send_message":"BLOCKED","entities":[
          {"entity_type":"PHONE_NUMBER","id":"106540352242922","can_send_message":"BLOCKED",
           "errors":[{"error_code":141006,"error_description":"There is an error with the payment method.",
                      "possible_solution":"Add a new payment method to the account."}]},
          {"entity_type":"WABA","id":"102290129340398","can_send_message":"LIMITED",
           "additional_info":["Your display name has not been approved yet."]},
          {"entity_type":"BUSINESS","id":"506914307656634","can_send_message":"BLOCKED",
           "errors":[{"error_code":141010,"error_description":"The business has not passed business verification."}]},
          {"entity_type":"APP","id":"334169295099337","can_send_message":"AVAILABLE"}]},
         "display_phone_number":"+1 555-010-0123","id":"106540352242922"}
    """.trimIndent()

    @Test
    fun `reads a blocked health status with Meta's reasons`() {
        val health = CloudHealth.parse(blocked)
        assertEquals(SendStatus.BLOCKED, health.status)
        assertTrue(health.blocked)
        assertEquals("+1 555-010-0123", health.displayNumber)
        assertEquals(listOf("PHONE_NUMBER", "WABA", "BUSINESS", "APP"), health.entities.map { it.type })
        assertEquals(HealthError(141006, "There is an error with the payment method.", "Add a new payment method to the account."),
            health.entities[0].errors.single())
        assertEquals(listOf("Your display name has not been approved yet."), health.entities[1].info)
    }

    @Test
    fun `problems list every blocked or limited node in Meta's words`() {
        val problems = CloudHealth.parse(blocked).problems()
        assertTrue(problems.contains("Phone number: blocked\n• There is an error with the payment method. (error 141006)\n  Fix: Add a new payment method to the account."))
        assertTrue(problems.contains("WhatsApp Business account: limited\n• Your display name has not been approved yet."))
        assertTrue(problems.contains("Business portfolio: blocked\n• The business has not passed business verification. (error 141010)"))
        assertFalse(problems.contains("Meta app"))
    }

    @Test
    fun `available and missing statuses`() {
        val available = CloudHealth.parse(
            """{"health_status":{"can_send_message":"AVAILABLE","entities":[{"entity_type":"APP","can_send_message":"AVAILABLE"}]}}""",
        )
        assertEquals(SendStatus.AVAILABLE, available.status)
        assertEquals("", available.problems())
        assertEquals(SendStatus.UNKNOWN, CloudHealth.parse("""{"id":"1"}""").status)
    }

    @Test
    fun `a blocked send explains itself`() {
        val problem = CloudErrors.describe(CloudBlockedException(CloudHealth.parse(blocked)))
        assertTrue(problem.message.startsWith("Meta is blocking sending."))
        assertTrue(problem.message.contains("business verification"))
        assertEquals(CloudAction.NONE, problem.action)
    }

    @Test
    fun `health request asks for the documented fields`() {
        val config = CloudConfig("106540352242922", "EAAtoken", "15550100123", "94770000000")
        val request = CloudRequests.health(config)
        assertEquals("GET", request.method)
        assertEquals(
            "https://graph.facebook.com/${CloudRequests.GRAPH_VERSION}/106540352242922?fields=health_status,display_phone_number",
            request.url.toString(),
        )
        assertEquals("Bearer EAAtoken", request.header("Authorization"))
    }
}
