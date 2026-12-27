package com.nevis.search.service

import com.nevis.search.component.ClientRanker
import com.nevis.search.component.SnippetGenerator
import com.nevis.search.component.WeightedRrf
import com.nevis.search.component.embedding.EmbeddingProvider
import com.nevis.search.error.EmbeddingException
import com.nevis.search.model.ClientSemanticCandidate
import com.nevis.search.model.DocumentSearchCandidate
import com.nevis.search.model.RankedChannel
import com.nevis.search.model.SearchHit
import com.nevis.search.model.SearchHitType
import com.nevis.search.model.SearchKey
import com.nevis.search.model.SearchOutcome
import com.nevis.search.repository.ClientRepository
import com.nevis.search.repository.DocumentRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

interface SearchService {
    fun search(rawQuery: String, limit: Int): SearchOutcome
}

@Service
class SearchServiceImpl(
    private val clientRepository: ClientRepository,
    private val documentRepository: DocumentRepository,
    private val embeddingProvider: EmbeddingProvider,
    private val clientRanker: ClientRanker,
    private val weightedRrf: WeightedRrf,
    private val snippetGenerator: SnippetGenerator,
    @Value("\${search.semantic-threshold}") private val semanticThreshold: Double,
    @Value("\${search.candidates-limit}") private val channelCandidatesLimit: Int,
) : SearchService {

    override fun search(rawQuery: String, limit: Int): SearchOutcome {
        val query = rawQuery.trim()
        val clientHits = clientRanker.rank(
            query,
            clientRepository.findSearchCandidates(query, channelCandidatesLimit),
        ).map { ranked ->
            SearchHit(
                key = SearchKey(SearchHitType.CLIENT, ranked.candidate.client.id),
                name = ranked.candidate.client.fullName,
                email = ranked.candidate.client.email,
                description = ranked.candidate.client.description?.takeIf { it.isNotBlank() },
                socialLinks = ranked.candidate.client.socialLinks,
                matchedBy = ranked.matchedBy,
            )
        }

        val lexicalHits = documentRepository.findLexical(query, channelCandidatesLimit)
            .map { candidate -> candidate.toHit(query, "lexical") }

        var semanticDegraded = false
        val semanticChannels: List<RankedChannel> = try {
            val queryEmbedding = embeddingProvider.embed(query)
            val clientDescriptionHits = clientRepository.findDescriptionSemantic(
                queryEmbedding,
                semanticThreshold,
                channelCandidatesLimit,
            ).map { candidate -> candidate.toHit() }
            val documentHits = documentRepository.findSemantic(
                queryEmbedding,
                semanticThreshold,
                channelCandidatesLimit,
            ).map { candidate -> candidate.toHit(query, "semantic") }
            listOf(
                RankedChannel("client_description_semantic", 0.8, clientDescriptionHits),
                RankedChannel("document_semantic", 0.8, documentHits),
            )
        } catch (exception: EmbeddingException) {
            semanticDegraded = true
            logger.warn("Semantic search is unavailable; returning lexical results only", exception)
            emptyList()
        }

        val merged = weightedRrf.merge(
            listOf(
                RankedChannel("client_lexical", 1.0, clientHits),
                RankedChannel("document_lexical", 1.0, lexicalHits),
            ) + semanticChannels,
        ).take(limit)

        return SearchOutcome(merged, semanticDegraded)
    }

    private fun ClientSemanticCandidate.toHit() = SearchHit(
        key = SearchKey(SearchHitType.CLIENT, client.id),
        name = client.fullName,
        email = client.email,
        description = client.description?.takeIf { it.isNotBlank() },
        socialLinks = client.socialLinks,
        matchedBy = listOf("description_semantic"),
    )

    private fun DocumentSearchCandidate.toHit(query: String, matchedBy: String) = SearchHit(
        key = SearchKey(SearchHitType.DOCUMENT, document.id),
        clientId = document.clientId,
        title = document.title,
        snippet = snippetGenerator.generate(document.content, query),
        matchedBy = listOf(matchedBy),
    )

    companion object {
        private val logger = LoggerFactory.getLogger(SearchServiceImpl::class.java)
    }
}
