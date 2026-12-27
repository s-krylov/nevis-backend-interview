package com.nevis.search.model

import java.time.OffsetDateTime
import java.util.UUID

data class DocumentRecord(
    val id: UUID,
    val clientId: UUID,
    val title: String,
    val content: String,
    val createdAt: OffsetDateTime,
)

data class NewDocumentRecord(
    val id: UUID,
    val clientId: UUID,
    val title: String,
    val content: String,
    val embedding: FloatArray,
)

data class CreateDocumentCommand(
    val clientId: UUID,
    val title: String,
    val content: String,
)

data class DocumentSearchCandidate(
    val document: DocumentRecord,
    val score: Double,
)
