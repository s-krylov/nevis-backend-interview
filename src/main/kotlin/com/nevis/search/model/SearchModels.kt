package com.nevis.search.model

import java.net.URI
import java.util.UUID

enum class SearchHitType {
    CLIENT,
    DOCUMENT,
}

data class SearchKey(val type: SearchHitType, val id: UUID)

data class SearchHit(
    val key: SearchKey,
    val clientId: UUID? = null,
    val title: String? = null,
    val snippet: String? = null,
    val name: String? = null,
    val email: String? = null,
    val description: String? = null,
    val socialLinks: List<URI>? = null,
    val matchedBy: List<String>,
)

data class RankedChannel(
    val name: String,
    val weight: Double,
    val hits: List<SearchHit>,
)

data class ScoredSearchHit(
    val hit: SearchHit,
    val score: Double,
    val bestRank: Int,
    val matchedBy: List<String>,
)

data class SearchOutcome(
    val hits: List<ScoredSearchHit>,
    val semanticDegraded: Boolean,
)
