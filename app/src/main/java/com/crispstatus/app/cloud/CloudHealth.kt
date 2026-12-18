package com.crispstatus.app.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Meta's messaging status for the phone number and the accounts behind it (CLAUDE.md 13.4.1). */
enum class SendStatus { AVAILABLE, LIMITED, BLOCKED, UNKNOWN }

data class HealthError(val code: Int?, val description: String?, val solution: String?)

/** One node: PHONE_NUMBER, WABA (WhatsApp account), BUSINESS (portfolio) or APP. */
data class HealthEntity(
    val type: String,
    val status: SendStatus,
    val errors: List<HealthError>,
    val info: List<String>,
)

data class CloudHealth(val status: SendStatus, val entities: List<HealthEntity>, val displayNumber: String?) {
    val blocked: Boolean get() = status == SendStatus.BLOCKED

    /** Meta's own words for every blocked or limited node, one paragraph each. Empty when all is fine. */
    fun problems(): String = entities.filter { it.status == SendStatus.BLOCKED || it.status == SendStatus.LIMITED }
        .joinToString("\n\n") { entity ->
            buildString {
                append("${entityName(entity.type)}: ${entity.status.name.lowercase()}")
                entity.errors.forEach { error ->
                    append("\n• ")
                    append(error.description ?: "No description")
                    error.code?.let { append(" (error $it)") }
                    error.solution?.let { append("\n  Fix: $it") }
                }
                entity.info.forEach { append("\n• $it") }
            }
        }

    /** Every node and its status, for "Copy details". */
    fun summary(): String = buildString {
        append("Health: ${status.name}")
        displayNumber?.let { append(", number $it") }
        entities.forEach { append("\n${it.type}: ${it.status.name}") }
        problems().takeIf { it.isNotEmpty() }?.let { append("\n\n$it") }
    }

    private fun entityName(type: String) = when (type) {
        "PHONE_NUMBER" -> "Phone number"
        "WABA" -> "WhatsApp Business account"
        "BUSINESS" -> "Business portfolio"
        "APP" -> "Meta app"
        "MESSAGE_TEMPLATE" -> "Message template"
        else -> type
    }

    companion object {
        /** Reads GET /{phone-number-id}?fields=health_status,display_phone_number. Pure: unit-tested. */
        fun parse(body: String): CloudHealth {
            val answer = CloudResponses.decode(body, HealthAnswer.serializer())
            val health = answer.healthStatus
            return CloudHealth(
                status = statusOf(health?.canSendMessage),
                entities = health?.entities.orEmpty().map { entity ->
                    HealthEntity(
                        type = entity.entityType ?: "UNKNOWN",
                        status = statusOf(entity.canSendMessage),
                        errors = entity.errors.map { HealthError(it.errorCode, it.errorDescription, it.possibleSolution) },
                        info = entity.additionalInfo,
                    )
                },
                displayNumber = answer.displayPhoneNumber,
            )
        }

        private fun statusOf(value: String?) = SendStatus.entries.firstOrNull { it.name == value } ?: SendStatus.UNKNOWN
    }
}

/** Meta's health check says the number can't send: nothing was sent. */
class CloudBlockedException(val health: CloudHealth) : Exception("Meta is blocking sending.\n\n${health.problems()}")

@Serializable
private data class HealthAnswer(
    @SerialName("health_status") val healthStatus: HealthStatus? = null,
    @SerialName("display_phone_number") val displayPhoneNumber: String? = null,
)

@Serializable
private data class HealthStatus(
    @SerialName("can_send_message") val canSendMessage: String? = null,
    val entities: List<Entity> = emptyList(),
)

@Serializable
private data class Entity(
    @SerialName("entity_type") val entityType: String? = null,
    @SerialName("can_send_message") val canSendMessage: String? = null,
    val errors: List<EntityError> = emptyList(),
    @SerialName("additional_info") val additionalInfo: List<String> = emptyList(),
)

@Serializable
private data class EntityError(
    @SerialName("error_code") val errorCode: Int? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    @SerialName("possible_solution") val possibleSolution: String? = null,
)
