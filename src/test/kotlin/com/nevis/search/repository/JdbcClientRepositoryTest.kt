package com.nevis.search.repository

import com.fasterxml.jackson.databind.ObjectMapper
import com.nevis.search.model.ClientRecord
import com.nevis.search.model.ClientSearchCandidate
import com.nevis.search.model.ClientSemanticCandidate
import com.nevis.search.model.NewClientRecord
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

class JdbcClientRepositoryTest {
    private val jdbcTemplate = mockk<JdbcTemplate>()
    private val repository = JdbcClientRepository(jdbcTemplate, ObjectMapper())
    private val newClient = NewClientRecord(
        id = UUID.randomUUID(),
        firstName = "Jane",
        lastName = "Doe",
        email = "jane@example.com",
        description = null,
        socialLinks = listOf(URI.create("https://example.com/jane")),
        descriptionEmbedding = null,
    )
    private val storedClient = ClientRecord(
        id = newClient.id,
        firstName = newClient.firstName,
        lastName = newClient.lastName,
        email = newClient.email,
        description = newClient.description,
        socialLinks = newClient.socialLinks,
        createdAt = OffsetDateTime.now(),
    )

    @Test
    fun `existsById queries client existence`() {
        every { jdbcTemplate.queryForObject(any(), eq(Boolean::class.java), newClient.id) } returns true

        assertTrue(repository.existsById(newClient.id))

        verify {
            jdbcTemplate.queryForObject(
                match { it.contains("SELECT EXISTS") },
                Boolean::class.java,
                newClient.id,
            )
        }
    }

    @Test
    fun `create stores client and ordered links without reading the client back`() {
        every { jdbcTemplate.update(any(), *anyVararg()) } returns 1
        every {
            jdbcTemplate.queryForObject(any(), eq(OffsetDateTime::class.java), *anyVararg())
        } returns storedClient.createdAt

        assertEquals(storedClient, repository.create(newClient))

        verify {
            jdbcTemplate.queryForObject(
                match { it.contains("INSERT INTO clients") && it.contains("RETURNING created_at") },
                OffsetDateTime::class.java,
                newClient.id,
                newClient.firstName,
                newClient.lastName,
                newClient.email,
                newClient.description,
                null,
            )
            jdbcTemplate.update(
                match { it.contains("INSERT INTO client_social_links") },
                newClient.id,
                0,
                "https://example.com/jane",
                "example.com/jane",
                "example.com",
                "jane",
            )
        }
        verify(exactly = 0) {
            jdbcTemplate.queryForObject(any(), any<RowMapper<ClientRecord>>(), *anyVararg())
        }
    }

    @Test
    fun `search candidates split indexed branches and preserve parameters`() {
        val expected = listOf(mockk<ClientSearchCandidate>())
        justRun { jdbcTemplate.execute("SET LOCAL random_page_cost = 1.0") }
        every {
            jdbcTemplate.query(any(), any<RowMapper<ClientSearchCandidate>>(), *anyVararg())
        } returns expected

        assertSame(expected, repository.findSearchCandidates("Acme", 7))

        verify { jdbcTemplate.execute("SET LOCAL random_page_cost = 1.0") }
        verify {
            jdbcTemplate.query(
                match {
                    it.contains("WITH candidate_ids AS") &&
                        it.contains("c0.first_name % ?") &&
                        it.contains("c0.last_name % ?") &&
                        it.contains("WHERE (c1.first_name || ' ' || c1.last_name) % ?") &&
                        it.contains("FROM client_social_links AS sl") &&
                        it.contains("sl.search_text ILIKE ? ESCAPE") &&
                        it.contains("sl.search_text % ?") &&
                        it.contains("similarity(sl.search_text, ?)") &&
                        it.contains("social_link_similarity") &&
                        !it.contains("lower(c0.email)")
                },
                any<RowMapper<ClientSearchCandidate>>(),
                "%Acme%",
                "%Acme%",
                "%Acme%",
                "Acme",
                "Acme",
                "Acme",
                7,
                "Acme",
                7,
                "%acme%",
                "acme",
                7,
                7,
                "Acme",
                "Acme",
                "Acme",
                "Acme",
                "acme",
            )
        }
    }

    @Test
    fun `description semantic search passes vector threshold and limit`() {
        val expected = listOf(mockk<ClientSemanticCandidate>())
        every {
            jdbcTemplate.query(any(), any<RowMapper<ClientSemanticCandidate>>(), *anyVararg())
        } returns expected

        assertSame(expected, repository.findDescriptionSemantic(floatArrayOf(0.1f, 0.2f), 0.25, 5))

        verify {
            jdbcTemplate.query(
                match {
                    it.contains("WITH nearest AS") &&
                        it.contains("description_embedding") &&
                        it.contains("IS NOT NULL") &&
                        it.contains("ORDER BY nearest.distance, nearest.id")
                },
                any<RowMapper<ClientSemanticCandidate>>(),
                "[0.1, 0.2]",
                "[0.1, 0.2]",
                0.25,
                "[0.1, 0.2]",
                5,
            )
        }
    }
}
