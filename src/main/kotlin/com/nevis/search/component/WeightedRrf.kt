package com.nevis.search.component

import com.nevis.search.model.RankedChannel
import com.nevis.search.model.ScoredSearchHit
import com.nevis.search.model.SearchHit
import com.nevis.search.model.SearchKey
import org.springframework.stereotype.Component

@Component
class WeightedRrf {
    private data class Accumulator(
        val hit: SearchHit,
        var score: Double,
        var bestRank: Int,
        val matchedBy: LinkedHashSet<String>,
    )

    fun merge(channels: List<RankedChannel>, k: Int = 60): List<ScoredSearchHit> {
        require(k > 0) { "RRF k must be positive" }
        val merged = linkedMapOf<SearchKey, Accumulator>()

        channels.forEach { channel ->
            channel.hits.forEachIndexed { index, hit ->
                val rank = index + 1
                val accumulator = merged.getOrPut(hit.key) {
                    Accumulator(hit, 0.0, rank, linkedSetOf())
                }
                accumulator.score += channel.weight / (k + rank)
                accumulator.bestRank = minOf(accumulator.bestRank, rank)
                accumulator.matchedBy += hit.matchedBy
            }
        }

        return merged.values.map { accumulator ->
            ScoredSearchHit(
                hit = accumulator.hit,
                score = accumulator.score,
                bestRank = accumulator.bestRank,
                matchedBy = accumulator.matchedBy.toList(),
            )
        }.sortedWith(
            compareByDescending<ScoredSearchHit> { it.score }
                .thenBy { it.bestRank }
                .thenBy { it.hit.key.type.name }
                .thenBy { it.hit.key.id.toString() },
        )
    }
}
