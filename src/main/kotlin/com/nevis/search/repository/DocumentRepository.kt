package com.nevis.search.repository

import com.nevis.search.model.DocumentRecord
import com.nevis.search.model.DocumentSearchCandidate
import com.nevis.search.model.NewDocumentRecord
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

interface DocumentRepository {
    fun create(document: NewDocumentRecord): DocumentRecord
    fun findLexical(query: String, limit: Int): List<DocumentSearchCandidate>
    fun findSemantic(queryEmbedding: FloatArray, threshold: Double, limit: Int): List<DocumentSearchCandidate>
}

@Repository
class JdbcDocumentRepository(
    private val jdbcTemplate: JdbcTemplate,
) : DocumentRepository {

    private val rowMapper = RowMapper { resultSet, _ ->
        DocumentRecord(
            id = resultSet.getObject("id", UUID::class.java),
            clientId = resultSet.getObject("client_id", UUID::class.java),
            title = resultSet.getString("title"),
            content = resultSet.getString("content"),
            createdAt = resultSet.getObject("created_at", OffsetDateTime::class.java),
        )
    }

    override fun create(document: NewDocumentRecord): DocumentRecord = requireNotNull(
        jdbcTemplate.queryForObject(
            """
            INSERT INTO documents (id, client_id, title, content, embedding)
            VALUES (?, ?, ?, ?, CAST(? AS vector))
            RETURNING id, client_id, title, content, created_at
            """.trimIndent(),
            rowMapper,
            document.id,
            document.clientId,
            document.title,
            document.content,
            document.embedding.toVectorLiteral(),
        ),
    )

    override fun findLexical(query: String, limit: Int): List<DocumentSearchCandidate> {
        val sql = """
            WITH query AS (
                SELECT websearch_to_tsquery('english', ?) AS value
            )
            SELECT
                d.id, d.client_id, d.title, d.content, d.created_at,
                ts_rank_cd(d.search_vector, query.value) AS score
            FROM documents AS d
            CROSS JOIN query
            WHERE d.search_vector @@ query.value
            ORDER BY score DESC, d.id
            LIMIT ?
        """.trimIndent()

        return jdbcTemplate.query(
            sql,
            { resultSet, _ ->
                DocumentSearchCandidate(
                    document = requireNotNull(rowMapper.mapRow(resultSet, 0)),
                    score = resultSet.getDouble("score"),
                )
            },
            query,
            limit,
        )
    }

    override fun findSemantic(
        queryEmbedding: FloatArray,
        threshold: Double,
        limit: Int,
    ): List<DocumentSearchCandidate> {
        // A standalone distance ordering in the inner query enables the HNSW index. The outer
        // ordering restores deterministic UUID tie-breaking over the selected candidates only.
        val sql = """
            WITH nearest AS (
                SELECT
                    d.id, d.client_id, d.title, d.content, d.created_at,
                    d.embedding <=> CAST(? AS vector) AS distance
                FROM documents AS d
                WHERE 1 - (d.embedding <=> CAST(? AS vector)) >= ?
                ORDER BY d.embedding <=> CAST(? AS vector)
                LIMIT ?
            )
            SELECT
                nearest.id, nearest.client_id, nearest.title, nearest.content, nearest.created_at,
                1 - nearest.distance AS score
            FROM nearest
            ORDER BY nearest.distance, nearest.id
        """.trimIndent()
        val vector = queryEmbedding.toVectorLiteral()

        return jdbcTemplate.query(
            sql,
            { resultSet, _ ->
                DocumentSearchCandidate(
                    document = requireNotNull(rowMapper.mapRow(resultSet, 0)),
                    score = resultSet.getDouble("score"),
                )
            },
            vector,
            vector,
            threshold,
            vector,
            limit,
        )
    }
}
