package com.nevis.search.repository

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.nevis.search.model.ClientRecord
import com.nevis.search.model.ClientSearchCandidate
import com.nevis.search.model.ClientSemanticCandidate
import com.nevis.search.model.NewClientRecord
import com.nevis.search.model.socialLinkSearchParts
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

interface ClientRepository {
    fun existsById(id: UUID): Boolean
    fun create(client: NewClientRecord): ClientRecord
    fun findSearchCandidates(query: String, limit: Int): List<ClientSearchCandidate>
    fun findDescriptionSemantic(
        queryEmbedding: FloatArray,
        threshold: Double,
        limit: Int,
    ): List<ClientSemanticCandidate>
}

@Repository
class JdbcClientRepository(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : ClientRepository {

    private data class SocialLinkSearchStrategy(
        val condition: String,
        val similarity: String,
        val parameters: List<Any?>,
        val similarityParameters: List<Any?>,
    )

    private val uriListType = object : TypeReference<List<URI>>() {}

    private val rowMapper = RowMapper { resultSet, _ ->
        ClientRecord(
            id = resultSet.getObject("id", UUID::class.java),
            firstName = resultSet.getString("first_name"),
            lastName = resultSet.getString("last_name"),
            email = resultSet.getString("email"),
            description = resultSet.getString("description"),
            socialLinks = objectMapper.readValue(resultSet.getString("social_links"), uriListType),
            createdAt = resultSet.getObject("created_at", OffsetDateTime::class.java),
        )
    }

    override fun existsById(id: UUID): Boolean =
        jdbcTemplate.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM clients WHERE id = ?)",
            Boolean::class.java,
            id,
        ) == true

    @Transactional
    override fun create(client: NewClientRecord): ClientRecord {
        val createdAt = requireNotNull(
            jdbcTemplate.queryForObject(
                """
                INSERT INTO clients (
                    id, first_name, last_name, email, description, description_embedding
                ) VALUES (?, ?, ?, ?, ?, CAST(? AS vector))
                RETURNING created_at
                """.trimIndent(),
                OffsetDateTime::class.java,
                client.id,
                client.firstName,
                client.lastName,
                client.email,
                client.description,
                client.descriptionEmbedding?.toVectorLiteral(),
            ),
        )
        client.socialLinks.forEachIndexed { index, link ->
            val link = link.toString()
            val searchParts = socialLinkSearchParts(link)
            jdbcTemplate.update(
                """
                INSERT INTO client_social_links (
                    client_id, link_order, url, search_text, host, path
                ) VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                client.id,
                index,
                link,
                searchParts.searchText,
                searchParts.host,
                searchParts.path,
            )
        }
        return ClientRecord(
            id = client.id,
            firstName = client.firstName,
            lastName = client.lastName,
            email = client.email,
            description = client.description,
            socialLinks = client.socialLinks,
            createdAt = createdAt,
        )
    }

    @Transactional(readOnly = true)
    override fun findSearchCandidates(query: String, limit: Int): List<ClientSearchCandidate> {
        jdbcTemplate.execute("SET LOCAL random_page_cost = 1.0")
        val socialLinkQuery = socialLinkSearchParts(query)
        val exactHostExists = socialLinkQuery.host?.let { host ->
            jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM client_social_links WHERE host = ?)",
                Boolean::class.java,
                host,
            )
        } == true
        val socialLinkSearch = if (exactHostExists) {
            SocialLinkSearchStrategy(
                condition = "sl.host = ? AND (sl.path ILIKE ? ESCAPE '\' OR sl.path % ?)",
                similarity = "max(similarity(sl.path, ?)) FILTER (WHERE sl.host = ?)",
                parameters = listOf(
                    socialLinkQuery.host,
                    LikePatterns.contains(socialLinkQuery.path.orEmpty()),
                    socialLinkQuery.path.orEmpty(),
                ),
                similarityParameters = listOf(socialLinkQuery.path.orEmpty(), socialLinkQuery.host),
            )
        } else {
            SocialLinkSearchStrategy(
                condition = "sl.search_text ILIKE ? ESCAPE '\' OR sl.search_text % ?",
                similarity = "max(similarity(sl.search_text, ?))",
                parameters = listOf(
                    LikePatterns.contains(socialLinkQuery.searchText),
                    socialLinkQuery.searchText,
                ),
                similarityParameters = listOf(socialLinkQuery.searchText),
            )
        }

        // Keep full-name trigram matching in a separate top-N branch so PostgreSQL can use its GIN
        // index instead of an id-ordered Seq Scan for the monolithic OR. PG16 benchmark, 50,001 rows,
        // nine-run medians with local random_page_cost=1: fuzzy full name 282.17 -> 29.94 ms; broad
        // "example" 0.35 -> 2.91 ms. Moving first/last-name trigrams to the second branch regressed
        // exact email from 5.65 to 14.49 ms, so retain this split unless production measurements differ.
        // Social links use their own indexed relation so each URL is matched independently.
        val sql = """
            WITH candidate_ids AS (
                (
                    SELECT c0.id
                    FROM clients AS c0
                    WHERE c0.email ILIKE ? ESCAPE '\'
                       OR (c0.first_name || ' ' || c0.last_name) ILIKE ? ESCAPE '\'
                       OR c0.description ILIKE ? ESCAPE '\'
                       OR c0.email % ?
                       OR c0.first_name % ?
                       OR c0.last_name % ?
                    ORDER BY c0.id
                    LIMIT ?
                )
                UNION ALL
                (
                    SELECT c1.id
                    FROM clients AS c1
                    WHERE (c1.first_name || ' ' || c1.last_name) % ?
                    ORDER BY c1.id
                    LIMIT ?
                )
                UNION ALL
                (
                    SELECT DISTINCT sl.client_id AS id
                    FROM client_social_links AS sl
                    WHERE ${socialLinkSearch.condition}
                    ORDER BY sl.client_id
                    LIMIT ?
                )
            ),
            candidates AS (
                SELECT DISTINCT id
                FROM candidate_ids
                ORDER BY id
                LIMIT ?
            )
            SELECT
                c.id, c.first_name, c.last_name, c.email, c.description,
                COALESCE(links.social_links, '[]'::jsonb) AS social_links, c.created_at,
                similarity(c.email, ?) AS email_similarity,
                greatest(
                    similarity(c.first_name, ?),
                    similarity(c.last_name, ?),
                    similarity(c.first_name || ' ' || c.last_name, ?)
                ) AS full_name_similarity,
                COALESCE(links.social_link_similarity, 0.0) AS social_link_similarity
            FROM candidates AS candidate
            JOIN clients AS c ON c.id = candidate.id
            LEFT JOIN LATERAL (
                SELECT
                    jsonb_agg(sl.url ORDER BY sl.link_order) AS social_links,
                    ${socialLinkSearch.similarity} AS social_link_similarity
                FROM client_social_links AS sl
                WHERE sl.client_id = c.id
            ) AS links ON TRUE
            ORDER BY c.id
        """.trimIndent()

        val parameters = mutableListOf<Any?>(
            LikePatterns.contains(query),
            LikePatterns.contains(query),
            LikePatterns.contains(query),
            query,
            query,
            query,
            limit,
            query,
            limit,
        )
        parameters.addAll(socialLinkSearch.parameters)
        parameters.add(limit)
        parameters.add(limit)
        parameters.add(query)
        parameters.add(query)
        parameters.add(query)
        parameters.add(query)
        parameters.addAll(socialLinkSearch.similarityParameters)

        return jdbcTemplate.query(
            sql,
            { resultSet, _ ->
                ClientSearchCandidate(
                    client = requireNotNull(rowMapper.mapRow(resultSet, 0)),
                    emailSimilarity = resultSet.getDouble("email_similarity"),
                    fullNameSimilarity = resultSet.getDouble("full_name_similarity"),
                    socialLinkSimilarity = resultSet.getDouble("social_link_similarity"),
                )
            },
            *parameters.toTypedArray(),
        )
    }

    override fun findDescriptionSemantic(
        queryEmbedding: FloatArray,
        threshold: Double,
        limit: Int,
    ): List<ClientSemanticCandidate> {
        // A standalone distance ordering in the inner query enables the HNSW index. The outer
        // ordering restores deterministic UUID tie-breaking over the selected candidates only.
        val sql = """
            WITH nearest AS (
                SELECT
                    c.id, c.first_name, c.last_name, c.email, c.description, c.created_at,
                    c.description_embedding <=> CAST(? AS vector) AS distance
                FROM clients AS c
                WHERE c.description_embedding IS NOT NULL
                  AND 1 - (c.description_embedding <=> CAST(? AS vector)) >= ?
                ORDER BY c.description_embedding <=> CAST(? AS vector)
                LIMIT ?
            )
            SELECT
                nearest.id, nearest.first_name, nearest.last_name, nearest.email,
                nearest.description, COALESCE(links.social_links, '[]'::jsonb) AS social_links,
                nearest.created_at, 1 - nearest.distance AS score
            FROM nearest
            LEFT JOIN LATERAL (
                SELECT jsonb_agg(sl.url ORDER BY sl.link_order) AS social_links
                FROM client_social_links AS sl
                WHERE sl.client_id = nearest.id
            ) AS links ON TRUE
            ORDER BY nearest.distance, nearest.id
        """.trimIndent()
        val vector = queryEmbedding.toVectorLiteral()

        return jdbcTemplate.query(
            sql,
            { resultSet, _ ->
                ClientSemanticCandidate(
                    client = requireNotNull(rowMapper.mapRow(resultSet, 0)),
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
