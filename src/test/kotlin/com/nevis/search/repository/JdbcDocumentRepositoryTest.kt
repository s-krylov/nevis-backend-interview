package com.nevis.search.repository

import com.nevis.search.model.DocumentRecord
import com.nevis.search.model.DocumentSearchCandidate
import com.nevis.search.model.NewDocumentRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.time.OffsetDateTime
import java.util.UUID

class JdbcDocumentRepositoryTest {
    private val jdbcTemplate = mockk<JdbcTemplate>()
    private val repository = JdbcDocumentRepository(jdbcTemplate)
    private val newDocument = NewDocumentRecord(
        id = UUID.randomUUID(),
        clientId = UUID.randomUUID(),
        title = "Utility bill",
        content = "Proof of address",
        embedding = floatArrayOf(0.1f, -0.2f),
    )
    private val storedDocument = DocumentRecord(
        id = newDocument.id,
        clientId = newDocument.clientId,
        title = newDocument.title,
        content = newDocument.content,
        createdAt = OffsetDateTime.now(),
    )

    @Test
    fun `create serializes embedding and returns the database record`() {
        every {
            jdbcTemplate.queryForObject(any(), any<RowMapper<DocumentRecord>>(), *anyVararg())
        } returns storedDocument

        assertSame(storedDocument, repository.create(newDocument))

        verify {
            jdbcTemplate.queryForObject(
                match { it.contains("INSERT INTO documents") && it.contains("RETURNING") },
                any<RowMapper<DocumentRecord>>(),
                newDocument.id,
                newDocument.clientId,
                newDocument.title,
                newDocument.content,
                "[0.1, -0.2]",
            )
        }
    }

    @Test
    fun `lexical search passes query and limit`() {
        val expected = listOf(mockk<DocumentSearchCandidate>())
        every {
            jdbcTemplate.query(any(), any<RowMapper<DocumentSearchCandidate>>(), *anyVararg())
        } returns expected

        assertSame(expected, repository.findLexical("utility", 5))

        verify {
            jdbcTemplate.query(
                match { it.contains("websearch_to_tsquery") },
                any<RowMapper<DocumentSearchCandidate>>(),
                "utility",
                5,
            )
        }
    }

    @Test
    fun `semantic search passes vector threshold and limit`() {
        val expected = listOf(mockk<DocumentSearchCandidate>())
        every {
            jdbcTemplate.query(any(), any<RowMapper<DocumentSearchCandidate>>(), *anyVararg())
        } returns expected

        assertSame(expected, repository.findSemantic(floatArrayOf(0.1f, 0.2f), 0.25, 5))

        verify {
            jdbcTemplate.query(
                match {
                    it.contains("WITH nearest AS") &&
                        it.contains("d.embedding <=>") &&
                        it.contains("ORDER BY nearest.distance, nearest.id")
                },
                any<RowMapper<DocumentSearchCandidate>>(),
                "[0.1, 0.2]",
                "[0.1, 0.2]",
                0.25,
                "[0.1, 0.2]",
                5,
            )
        }
    }
}
