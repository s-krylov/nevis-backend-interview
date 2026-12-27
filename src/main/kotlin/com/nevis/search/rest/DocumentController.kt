package com.nevis.search.rest

import com.nevis.search.generated.model.CreateDocumentRequest
import com.nevis.search.generated.model.Document
import com.nevis.search.model.CreateDocumentCommand
import com.nevis.search.model.DocumentRecord
import com.nevis.search.service.DocumentService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.util.UUID

@RestController
class DocumentController(
    private val documentService: DocumentService
) {
    
    @PostMapping(
        "/clients/{id}/documents",
        produces = ["application/json"],
        consumes = ["application/json"],
    )
    fun createDocument(
        @PathVariable("id") id: UUID,
        @Valid @RequestBody createDocumentRequest: CreateDocumentRequest,
    ): ResponseEntity<Document> {
        val created = documentService.create(
            CreateDocumentCommand(
                clientId = id,
                title = createDocumentRequest.title,
                content = createDocumentRequest.content,
            ),
        )
        return ResponseEntity
            .created(URI.create("/documents/${created.id}"))
            .body(created.toResponse())
    }
}

fun DocumentRecord.toResponse(): Document = Document(
    id = id,
    clientId = clientId,
    title = title,
    content = content,
    createdAt = createdAt,
)
