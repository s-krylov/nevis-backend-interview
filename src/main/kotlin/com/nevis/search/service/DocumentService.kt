package com.nevis.search.service

import com.nevis.search.component.embedding.EmbeddingProvider
import com.nevis.search.error.ClientNotFoundException
import com.nevis.search.model.CreateDocumentCommand
import com.nevis.search.model.DocumentRecord
import com.nevis.search.model.NewDocumentRecord
import com.nevis.search.repository.ClientRepository
import com.nevis.search.repository.DocumentRepository
import org.springframework.stereotype.Service
import java.util.UUID

interface DocumentService {
    fun create(command: CreateDocumentCommand): DocumentRecord
}

@Service
class DocumentServiceImpl(
    private val clientRepository: ClientRepository,
    private val documentRepository: DocumentRepository,
    private val embeddingProvider: EmbeddingProvider,
) : DocumentService {

    override fun create(command: CreateDocumentCommand): DocumentRecord {
        if (!clientRepository.existsById(command.clientId)) {
            throw ClientNotFoundException(command.clientId)
        }

        val title = command.title.trim()
        val embedding = embeddingProvider.embed("$title\n${command.content}")
        val document = NewDocumentRecord(
            id = UUID.randomUUID(),
            clientId = command.clientId,
            title = title,
            content = command.content,
            embedding = embedding,
        )
        return documentRepository.create(document)
    }
}
