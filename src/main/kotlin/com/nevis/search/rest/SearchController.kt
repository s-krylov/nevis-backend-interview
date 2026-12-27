package com.nevis.search.rest

import com.nevis.search.generated.model.SearchResult
import com.nevis.search.model.SearchHitType
import com.nevis.search.service.SearchService
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.ResponseEntity
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@Validated
@RestController
class SearchController(
    private val searchService: SearchService
) {
    
    @GetMapping("/search", produces = ["application/json"])
    fun search(
        @NotBlank @Size(max = 200) @RequestParam("q") q: String,
        @Min(1) @Max(50) @RequestParam("limit", defaultValue = "20") limit: Int,
    ): ResponseEntity<List<SearchResult>> {
        val outcome = searchService.search(q, limit)
        val response = outcome.hits.map { scored ->
            val hit = scored.hit
            SearchResult(
                type = when (hit.key.type) {
                    SearchHitType.CLIENT -> SearchResult.Type.client
                    SearchHitType.DOCUMENT -> SearchResult.Type.document
                },
                id = hit.key.id,
                score = scored.score,
                matchedBy = scored.matchedBy,
                clientId = hit.clientId,
                title = hit.title,
                snippet = hit.snippet,
                name = hit.name,
                email = hit.email,
                description = hit.description,
                socialLinks = hit.socialLinks,
            )
        }

        if (outcome.semanticDegraded) {
            return ResponseEntity.ok()
                .header("X-Search-Degraded", "semantic_unavailable")
                .body(response)
        }
        return ResponseEntity.ok(response)
    }
}
