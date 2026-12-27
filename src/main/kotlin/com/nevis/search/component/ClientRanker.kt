package com.nevis.search.component

import com.nevis.search.model.ClientSearchCandidate
import com.nevis.search.model.socialLinkSearchParts
import org.springframework.stereotype.Component

@Component
class ClientRanker {
    data class RankedClient(
        val candidate: ClientSearchCandidate,
        val score: Double,
        val matchedBy: List<String>,
    )

    private data class FieldMatch(val name: String, val score: Double)

    fun rank(query: String, candidates: List<ClientSearchCandidate>): List<RankedClient> {
        val normalizedQuery = query.lowercase()
        val socialLinkQuery = socialLinkSearchParts(query)
        return candidates.map { candidate ->
            val client = candidate.client
            val email = client.email.lowercase()
            val fullName = client.fullName.lowercase()
            val description = client.description?.lowercase().orEmpty()
            val socialLinks = client.socialLinks.map { socialLinkSearchParts(it.toString()) }
            val matches = buildList {
                if (email == normalizedQuery) add(FieldMatch("email_exact", 1.0))
                if (email.startsWith(normalizedQuery)) add(FieldMatch("email_prefix", 0.97))
                if (email.contains(normalizedQuery)) add(FieldMatch("email_substring", 0.93))
                if (fullName == normalizedQuery) add(FieldMatch("full_name_exact", 0.95))
                if (fullName.startsWith(normalizedQuery)) add(FieldMatch("full_name_prefix", 0.90))
                if (fullName.contains(normalizedQuery)) add(FieldMatch("full_name_substring", 0.85))
                socialLinks.forEach { link ->
                    if (socialLinkQuery.host != null) {
                        if (link.host == socialLinkQuery.host) {
                            val linkPath = link.path.orEmpty()
                            val queryPath = socialLinkQuery.path.orEmpty()
                            if (linkPath == queryPath) add(FieldMatch("social_link_exact", 0.92))
                            if (linkPath.startsWith(queryPath)) add(FieldMatch("social_link_prefix", 0.88))
                            if (linkPath.contains(queryPath)) add(FieldMatch("social_link_substring", 0.82))
                        }
                    } else {
                        if (link.searchText == socialLinkQuery.searchText) {
                            add(FieldMatch("social_link_exact", 0.92))
                        }
                        if (link.searchText.startsWith(socialLinkQuery.searchText)) {
                            add(FieldMatch("social_link_prefix", 0.88))
                        }
                        if (link.searchText.contains(socialLinkQuery.searchText)) {
                            add(FieldMatch("social_link_substring", 0.82))
                        }
                    }
                }
                if (description.contains(normalizedQuery)) add(FieldMatch("description_substring", 0.60))
                add(FieldMatch("email_trigram", candidate.emailSimilarity))
                add(FieldMatch("full_name_trigram", 0.9 * candidate.fullNameSimilarity))
                add(FieldMatch("social_link_trigram", 0.8 * candidate.socialLinkSimilarity))
            }.filter { it.score > 0.0 }

            val score = matches.maxOf { it.score }
            val matchedBy = matches
                .sortedByDescending { it.score }
                .map { it.name }
                .distinct()

            RankedClient(candidate, score, matchedBy)
        }.sortedWith(
            compareByDescending<RankedClient> { it.score }
                .thenByDescending {
                    maxOf(
                        it.candidate.emailSimilarity,
                        it.candidate.fullNameSimilarity,
                        it.candidate.socialLinkSimilarity,
                    )
                }
                .thenBy { it.candidate.client.email.lowercase() }
                .thenBy { it.candidate.client.id.toString() },
        )
    }
}
