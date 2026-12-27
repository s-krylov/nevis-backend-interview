package com.nevis.search.service

import com.nevis.search.component.embedding.EmbeddingProvider
import com.nevis.search.error.ClientNotFoundException
import com.nevis.search.error.EmbeddingException
import com.nevis.search.model.CreateDocumentCommand
import com.nevis.search.model.DocumentRecord
import com.nevis.search.model.NewDocumentRecord
import com.nevis.search.repository.ClientRepository
import com.nevis.search.repository.DocumentRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.OffsetDateTime
import java.util.UUID

class DocumentServiceImplTest {
    private val clientRepository = mockk<ClientRepository>()
    private val documentRepository = mockk<DocumentRepository>()
    private val embeddingProvider = mockk<EmbeddingProvider>()
    private val service = DocumentServiceImpl(
        clientRepository,
        documentRepository,
        embeddingProvider,
    )

    @Test
    fun `create indexes document and delegates a single insert`() {
        val clientId = UUID.randomUUID()
        val embedding = floatArrayOf(0.1f, 0.2f)
        val createdAt = OffsetDateTime.now()
        every { clientRepository.existsById(clientId) } returns true
        every { embeddingProvider.embed(any()) } returns embedding
        every { documentRepository.create(any()) } answers {
            firstArg<NewDocumentRecord>().toDocumentRecord(createdAt)
        }

        val created = service.create(
            CreateDocumentCommand(clientId, "  Utility bill ", "Proof of address"),
        )

        assertEquals(clientId, created.clientId)
        assertEquals("Utility bill", created.title)
        assertEquals("Proof of address", created.content)
        assertEquals(createdAt, created.createdAt)
        verify { embeddingProvider.embed("Utility bill\nProof of address") }
        verify {
            documentRepository.create(
                match { it.clientId == clientId && it.title == "Utility bill" && it.embedding === embedding },
            )
        }
    }

    @Test
    fun `missing client is rejected before inference`() {
        val clientId = UUID.randomUUID()
        every { clientRepository.existsById(clientId) } returns false

        assertThrows<ClientNotFoundException> {
            service.create(CreateDocumentCommand(clientId, "Title", "Content"))
        }

        verify(exactly = 0) { embeddingProvider.embed(any()) }
        verify(exactly = 0) { documentRepository.create(any()) }
    }

    @Test
    fun `embedding failure prevents document creation`() {
        val clientId = UUID.randomUUID()
        every { clientRepository.existsById(clientId) } returns true
        every { embeddingProvider.embed("Title\nContent") } throws EmbeddingException("inference failed")

        assertThrows<EmbeddingException> {
            service.create(CreateDocumentCommand(clientId, "Title", "Content"))
        }

        verify(exactly = 0) { documentRepository.create(any()) }
    }

    private fun NewDocumentRecord.toDocumentRecord(createdAt: OffsetDateTime) = DocumentRecord(
        id = id,
        clientId = clientId,
        title = title,
        content = content,
        createdAt = createdAt,
    )
}
