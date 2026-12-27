package com.nevis.search.model

import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

data class ClientRecord(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String,
    val description: String?,
    val socialLinks: List<URI>,
    val createdAt: OffsetDateTime,
) {
    val fullName: String
        get() = "$firstName $lastName"
}

data class NewClientRecord(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String,
    val description: String?,
    val socialLinks: List<URI>,
    val descriptionEmbedding: FloatArray?,
)

data class CreateClientCommand(
    val firstName: String,
    val lastName: String,
    val email: String,
    val description: String?,
    val socialLinks: List<URI>,
)

data class ClientSearchCandidate(
    val client: ClientRecord,
    val emailSimilarity: Double,
    val fullNameSimilarity: Double,
    val socialLinkSimilarity: Double,
)

data class ClientSemanticCandidate(
    val client: ClientRecord,
    val score: Double,
)
