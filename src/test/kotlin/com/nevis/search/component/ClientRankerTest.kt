package com.nevis.search.component

import com.nevis.search.component.ClientRanker
import com.nevis.search.model.ClientRecord
import com.nevis.search.model.ClientSearchCandidate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.net.URI
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.stream.Stream

class ClientRankerTest {
    private val ranker = ClientRanker()

    @Test
    fun `exact email outranks substring and fuzzy matches`() {
        val exact = candidate("john@neviswealth.com", emailSimilarity = 1.0)
        val substring = candidate("john.doe@neviswealth.com", emailSimilarity = 0.4)
        val fuzzy = candidate("john@neviswelth.com", emailSimilarity = 0.8)

        val result = ranker.rank("john@neviswealth.com", listOf(fuzzy, substring, exact))

        assertEquals(exact.client.id, result.first().candidate.client.id)
        assertEquals("email_exact", result.first().matchedBy.first())
    }

    @Test
    fun `case-insensitive substring is found in email`() {
        val candidate = candidate("john.doe@neviswealth.com", emailSimilarity = 0.2)

        val result = ranker.rank("NevisWealth", listOf(candidate))

        assertEquals(1, result.size)
        assertEquals("email_substring", result.single().matchedBy.first())
    }

    @Test
    fun `case-insensitive substring is found in social link`() {
        val base = candidate("jane@example.com", emailSimilarity = 0.0)
        val socialLinkCandidate = base.copy(
            client = base.client.copy(
                socialLinks = listOf(URI.create("https://LinkedIn.com/in/Jane-Doe")),
            ),
        )

        val result = ranker.rank("IN/JANE", listOf(socialLinkCandidate))

        assertEquals("social_link_substring", result.single().matchedBy.first())
    }

    @Test
    fun `social link trigram contributes to ranking`() {
        val base = candidate("jane@example.com", emailSimilarity = 0.0)
        val socialLinkCandidate = base.copy(
            client = base.client.copy(
                socialLinks = listOf(URI.create("https://www.linkedin.com/in/jane-doe")),
            ),
            socialLinkSimilarity = 0.94,
        )

        val result = ranker.rank("https://www.linkedn.com/in/jane-doe", listOf(socialLinkCandidate))

        assertEquals("social_link_trigram", result.single().matchedBy.first())
    }

    @ParameterizedTest
    @MethodSource("matchTypeCases")
    fun `top matched_by reflects the strongest match`(
        query: String,
        email: String,
        firstName: String,
        lastName: String,
        description: String?,
        emailSimilarity: Double,
        fullNameSimilarity: Double,
        expectedFirstMatch: String,
    ) {
        val candidate = candidate(email, firstName, lastName, description, emailSimilarity, fullNameSimilarity)

        val result = ranker.rank(query, listOf(candidate))

        assertEquals(expectedFirstMatch, result.single().matchedBy.first())
    }

    private fun candidate(email: String, emailSimilarity: Double): ClientSearchCandidate =
        candidate(email, "John", "Doe", null, emailSimilarity, 0.0)

    private fun candidate(
        email: String,
        firstName: String,
        lastName: String,
        description: String?,
        emailSimilarity: Double,
        fullNameSimilarity: Double,
    ): ClientSearchCandidate {
        val client = ClientRecord(
            id = UUID.randomUUID(),
            firstName = firstName,
            lastName = lastName,
            email = email,
            description = description,
            socialLinks = emptyList(),
            createdAt = OffsetDateTime.now(ZoneOffset.UTC),
        )
        return ClientSearchCandidate(client, emailSimilarity, fullNameSimilarity, 0.0)
    }

    companion object {
        @JvmStatic
        fun matchTypeCases(): Stream<Arguments> = Stream.of(
            Arguments.of("neviswealth", "john.doe@neviswealth.com", "John", "Doe", null, 0.0, 0.0, "email_substring"),
            Arguments.of("john doe", "john@doe.com", "John", "Doe", null, 0.0, 0.0, "full_name_exact"),
            Arguments.of("Alexandere", "alexander@example.com", "Alexander", "ZachariahLongbottom", null, 0.0, 0.75, "full_name_trigram"),
            Arguments.of("Smithh", "smith@example.com", "Bartholomew", "Smith", null, 0.0, 0.625, "full_name_trigram"),
            Arguments.of("John Doee", "john@example.com", "John", "Doe", null, 0.0, 0.72727275, "full_name_trigram"),
            Arguments.of("wealth", "john@doe.com", "John", "Doe", "Wealth management", 0.0, 0.0, "description_substring"),
            Arguments.of("john@neviswelth.com", "john@neviswealth.com", "John", "Doe", null, 0.8, 0.0, "email_trigram"),
            Arguments.of("john", "john@doe.com", "John", "Doe", null, 0.0, 0.0, "email_prefix"),
        )
    }
}