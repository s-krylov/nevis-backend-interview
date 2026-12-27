package com.nevis.search.service

import com.nevis.search.component.embedding.EmbeddingProvider
import com.nevis.search.model.ClientRecord
import com.nevis.search.model.CreateClientCommand
import com.nevis.search.model.NewClientRecord
import com.nevis.search.repository.ClientRepository
import org.springframework.stereotype.Service
import java.util.UUID

interface ClientService {
    fun create(command: CreateClientCommand): ClientRecord
}

@Service
class ClientServiceImpl(
    private val clientRepository: ClientRepository,
    private val embeddingProvider: EmbeddingProvider,
) : ClientService {

    override fun create(command: CreateClientCommand): ClientRecord {
        val description = command.description?.trim()?.takeIf { it.isNotEmpty() }
        val descriptionEmbedding = description?.let(embeddingProvider::embed)
        val client = NewClientRecord(
            id = UUID.randomUUID(),
            firstName = command.firstName.trim(),
            lastName = command.lastName.trim(),
            email = command.email.trim(),
            description = description,
            socialLinks = command.socialLinks.distinct(),
            descriptionEmbedding = descriptionEmbedding,
        )
        return clientRepository.create(client)
    }
}
