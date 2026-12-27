package com.nevis.search.component

import com.nevis.search.component.WeightedRrf
import com.nevis.search.model.RankedChannel
import com.nevis.search.model.SearchHit
import com.nevis.search.model.SearchHitType
import com.nevis.search.model.SearchKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.UUID
import java.util.stream.Stream

class WeightedRrfTest {
    private val rrf = WeightedRrf()

    @Test
    fun `document found by two channels outranks single-channel document`() {
        val both = documentHit("00000000-0000-0000-0000-000000000001")
        val lexicalOnly = documentHit("00000000-0000-0000-0000-000000000002")

        val result = rrf.merge(
            listOf(
                RankedChannel("lexical", 1.0, listOf(lexicalOnly, both)),
                RankedChannel("semantic", 0.8, listOf(both.copy(matchedBy = listOf("semantic")))),
            ),
        )

        assertEquals(both.key, result.first().hit.key)
        assertEquals(listOf("lexical", "semantic"), result.first().matchedBy)
        assertTrue(result.first().score > result.last().score)
    }

    @Test
    fun `client and document with the same uuid remain separate results`() {
        val id = UUID.randomUUID()
        val client = SearchHit(
            key = SearchKey(SearchHitType.CLIENT, id),
            matchedBy = listOf("email_exact"),
        )
        val document = SearchHit(
            key = SearchKey(SearchHitType.DOCUMENT, id),
            matchedBy = listOf("lexical"),
        )

        val result = rrf.merge(
            listOf(
                RankedChannel("client", 1.0, listOf(client)),
                RankedChannel("lexical", 1.0, listOf(document)),
            ),
        )

        assertEquals(2, result.size)
        assertEquals(setOf(SearchHitType.CLIENT, SearchHitType.DOCUMENT), result.map { it.hit.key.type }.toSet())
    }

    @ParameterizedTest
    @MethodSource("singleChannelScoreCases")
    fun `single-channel hit scores as weight over k plus rank`(weight: Double, rank: Int, expectedScore: Double) {
        val target = hit("target")
        val fillers = (1 until rank).map { hit("filler-$it") }

        val result = rrf.merge(listOf(RankedChannel("channel", weight, fillers + target)))

        val scored = result.first { it.hit.key.id == target.key.id }
        assertEquals(expectedScore, scored.score, 1e-9)
    }

    private fun documentHit(id: String) = SearchHit(
        key = SearchKey(SearchHitType.DOCUMENT, UUID.fromString(id)),
        matchedBy = listOf("lexical"),
    ).let { hit ->
        if (id.endsWith("1")) {
            hit.copy(matchedBy = listOf("lexical"))
        } else {
            hit
        }
    }

    private fun hit(key: String) = SearchHit(
        key = SearchKey(SearchHitType.DOCUMENT, UUID.nameUUIDFromBytes(key.toByteArray())),
        matchedBy = listOf("lexical"),
    )

    companion object {
        @JvmStatic
        fun singleChannelScoreCases(): Stream<Arguments> = Stream.of(
            Arguments.of(1.0, 1, 1.0 / 61),
            Arguments.of(1.0, 2, 1.0 / 62),
            Arguments.of(0.8, 1, 0.8 / 61),
            Arguments.of(0.8, 3, 0.8 / 63),
        )
    }
}