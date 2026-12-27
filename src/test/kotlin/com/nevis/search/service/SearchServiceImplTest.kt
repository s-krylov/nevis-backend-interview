package com.nevis.search.service

import com.nevis.search.component.ClientRanker
import com.nevis.search.component.SnippetGenerator
import com.nevis.search.component.WeightedRrf
import com.nevis.search.component.embedding.EmbeddingProvider
import com.nevis.search.error.EmbeddingException
import com.nevis.search.model.ClientRecord
import com.nevis.search.model.ClientSearchCandidate
import com.nevis.search.model.ClientSemanticCandidate
import com.nevis.search.model.ScoredSearchHit
import com.nevis.search.model.SearchHitType
import com.nevis.search.repository.ClientRepository
import com.nevis.search.repository.DocumentRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

class SearchServiceImplTest {
    private val clientRepository = mockk<ClientRepository>()
    private val documentRepository = mockk<DocumentRepository>()
    private val embeddingProvider = mockk<EmbeddingProvider>()

    @Test
    fun `semantic failure degrades to lexical channels`() {
        every { clientRepository.findSearchCandidates("utility", 50) } returns emptyList()
        every { documentRepository.findLexical("utility", 50) } returns emptyList()
        every { embeddingProvider.embed("utility") } throws EmbeddingException("inference failed")
        val service = service(embeddingProvider)

        val result = service.search(" utility ", 20)

        assertTrue(result.semanticDegraded)
        assertEquals(emptyList<ScoredSearchHit>(), result.hits)
        verify { clientRepository.findSearchCandidates("utility", 50) }
        verify { documentRepository.findLexical("utility", 50) }
        verify(exactly = 0) { clientRepository.findDescriptionSemantic(any(), any(), any()) }
        verify(exactly = 0) { documentRepository.findSemantic(any(), any(), any()) }
    }

    @Test
    fun `semantic channels share query embedding and use their candidate limit`() {
        val embedding = floatArrayOf(0.1f, 0.2f)
        every { clientRepository.findSearchCandidates("utility", 50) } returns emptyList()
        every { documentRepository.findLexical("utility", 50) } returns emptyList()
        every { embeddingProvider.embed("utility") } returns embedding
        every { clientRepository.findDescriptionSemantic(embedding, 0.25, 50) } returns emptyList()
        every { documentRepository.findSemantic(embedding, 0.25, 50) } returns emptyList()

        service(embeddingProvider).search("utility", 20)

        verify(exactly = 1) { embeddingProvider.embed("utility") }
        verify { clientRepository.findDescriptionSemantic(embedding, 0.25, 50) }
        verify { documentRepository.findSemantic(embedding, 0.25, 50) }
    }

    @Test
    fun `client description semantic result is returned as a client hit`() {
        val embedding = floatArrayOf(0.1f, 0.2f)
        val client = client().copy(
            socialLinks = listOf(URI.create("https://www.linkedin.com/in/jane-doe")),
        )
        every { clientRepository.findSearchCandidates("advisor", 50) } returns emptyList()
        every { documentRepository.findLexical("advisor", 50) } returns emptyList()
        every { embeddingProvider.embed("advisor") } returns embedding
        every {
            clientRepository.findDescriptionSemantic(embedding, 0.25, 50)
        } returns listOf(ClientSemanticCandidate(client, 0.9))
        every { documentRepository.findSemantic(embedding, 0.25, 50) } returns emptyList()

        val result = service(embeddingProvider).search("advisor", 20)

        assertEquals(1, result.hits.size)
        val hit = result.hits.single()
        assertEquals(SearchHitType.CLIENT, hit.hit.key.type)
        assertEquals(client.id, hit.hit.key.id)
        assertEquals(client.description, hit.hit.description)
        assertEquals(client.socialLinks, hit.hit.socialLinks)
        assertEquals(listOf("description_semantic"), hit.matchedBy)
    }

    @Test
    fun `client social link result includes the client social links`() {
        val socialLinks = listOf(URI.create("https://www.linkedin.com/in/jane-doe"))
        val client = client().copy(socialLinks = socialLinks)
        every { clientRepository.findSearchCandidates("IN/JANE", 50) } returns listOf(
            ClientSearchCandidate(client, 0.0, 0.0, 0.0),
        )
        every { documentRepository.findLexical("IN/JANE", 50) } returns emptyList()
        every { embeddingProvider.embed("IN/JANE") } throws EmbeddingException("inference failed")

        val result = service(embeddingProvider).search("IN/JANE", 20)

        val hit = result.hits.single()
        assertEquals(client.description, hit.hit.description)
        assertEquals(socialLinks, hit.hit.socialLinks)
        assertTrue("social_link_substring" in hit.matchedBy)
    }

    @Test
    fun `blank client description is omitted from client hits`() {
        val embedding = floatArrayOf(0.1f, 0.2f)
        val client = client().copy(description = " \t ")
        every { clientRepository.findSearchCandidates("advisor", 50) } returns emptyList()
        every { documentRepository.findLexical("advisor", 50) } returns emptyList()
        every { embeddingProvider.embed("advisor") } returns embedding
        every {
            clientRepository.findDescriptionSemantic(embedding, 0.25, 50)
        } returns listOf(ClientSemanticCandidate(client, 0.9))
        every { documentRepository.findSemantic(embedding, 0.25, 50) } returns emptyList()

        val result = service(embeddingProvider).search("advisor", 20)

        assertNull(result.hits.single().hit.description)
    }

    private fun client() = ClientRecord(
        id = UUID.randomUUID(),
        firstName = "Jane",
        lastName = "Doe",
        email = "jane@example.com",
        description = "Experienced financial advisor",
        socialLinks = emptyList(),
        createdAt = OffsetDateTime.now(),
    )

    private fun service(provider: EmbeddingProvider) = SearchServiceImpl(
        clientRepository = clientRepository,
        documentRepository = documentRepository,
        embeddingProvider = provider,
        clientRanker = ClientRanker(),
        weightedRrf = WeightedRrf(),
        snippetGenerator = SnippetGenerator(),
        semanticThreshold = 0.25,
        channelCandidatesLimit = 50,
    )
}
