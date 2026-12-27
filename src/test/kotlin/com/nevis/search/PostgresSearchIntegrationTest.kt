package com.nevis.search

import com.nevis.search.service.ClientService
import com.nevis.search.model.CreateClientCommand
import com.nevis.search.model.CreateDocumentCommand
import com.nevis.search.service.DocumentService
import com.nevis.search.model.SearchHitType
import com.nevis.search.service.SearchService
import com.nevis.search.repository.ClientRepository
import com.nevis.search.repository.LikePatterns
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.net.URI
import java.util.UUID

@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
@Import(FakeEmbeddingConfiguration::class)
@EnabledIfEnvironmentVariable(named = "RUN_DOCKER_TESTS", matches = "true")
class PostgresSearchIntegrationTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer<Nothing>("pgvector/pgvector:pg16")
    }

    @Autowired lateinit var clientService: ClientService
    @Autowired lateinit var documentService: DocumentService
    @Autowired lateinit var searchService: SearchService
    @Autowired lateinit var clientRepository: ClientRepository
    @Autowired lateinit var jdbcTemplate: JdbcTemplate
    @Autowired lateinit var transactionManager: PlatformTransactionManager

    @BeforeEach
    fun cleanDatabase() {
        jdbcTemplate.update("TRUNCATE documents, clients RESTART IDENTITY CASCADE")
    }

    @Test
    fun `created client and document are searchable through postgres`() {
        val client = clientService.create(
            CreateClientCommand(
                firstName = "John",
                lastName = "Doe",
                email = "john.doe@neviswealth.com",
                description = "Advisor client",
                socialLinks = emptyList(),
            ),
        )
        val document = documentService.create(
            CreateDocumentCommand(
                clientId = client.id,
                title = "Utility bill",
                content = "Electricity bill confirming the residential address",
            ),
        )

        val clientResults = searchService.search("NevisWealth", 20)
        val clientSemanticResults = searchService.search("retirement planning", 20)
        val documentResults = searchService.search("utility bill", 20)

        assertTrue(clientResults.hits.any { it.hit.key.id == client.id })
        assertTrue(clientSemanticResults.hits.any {
            it.hit.key.id == client.id && "description_semantic" in it.matchedBy
        })
        assertTrue(documentResults.hits.any {
            it.hit.key.type == SearchHitType.DOCUMENT &&
                it.hit.key.id == document.id &&
                "semantic" in it.matchedBy
        })
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM clients", Int::class.java))
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Int::class.java))
        val clientIndexes = jdbcTemplate.queryForList(
            "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND tablename = 'clients'",
            String::class.java,
        )
        assertTrue("clients_description_trgm_idx" in clientIndexes)
        assertTrue("clients_email_trgm_idx" in clientIndexes)
        assertTrue("clients_first_name_trgm_idx" in clientIndexes)
        assertTrue("clients_last_name_trgm_idx" in clientIndexes)
        assertTrue("clients_description_embedding_hnsw_idx" in clientIndexes)
        val socialLinkIndexes = jdbcTemplate.queryForList(
            "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND tablename = 'client_social_links'",
            String::class.java,
        )
        assertTrue("client_social_links_search_text_trgm_idx" in socialLinkIndexes)
        assertTrue("client_social_links_host_idx" in socialLinkIndexes)
        assertTrue("client_social_links_path_trgm_idx" in socialLinkIndexes)
        val documentIndexes = jdbcTemplate.queryForList(
            "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND tablename = 'documents'",
            String::class.java,
        )
        assertTrue("documents_search_vector_gin_idx" in documentIndexes)
        assertTrue("documents_embedding_hnsw_idx" in documentIndexes)
    }

    @Test
    fun `fuzzy first last and full names work with postgres default threshold`() {
        assertEquals(
            "0.3",
            jdbcTemplate.queryForObject("SELECT current_setting('pg_trgm.similarity_threshold')", String::class.java),
        )
        val firstNameClient = createClient("Alexander", "ZachariahLongbottom", "alexander@example.com")
        val lastNameClient = createClient("Bartholomew", "Smith", "smith@example.com")
        val fullNameClient = createClient("John", "Doe", "john@example.com")

        val firstNameResults = searchService.search("Alexandere", 20)
        val lastNameResults = searchService.search("Smithh", 20)
        val fullNameResults = searchService.search("John Doee", 20)

        assertTrue(firstNameResults.hits.any {
            it.hit.key.id == firstNameClient.id && "full_name_trigram" in it.matchedBy
        })
        assertTrue(lastNameResults.hits.any {
            it.hit.key.id == lastNameClient.id && "full_name_trigram" in it.matchedBy
        })
        assertTrue(fullNameResults.hits.any {
            it.hit.key.id == fullNameClient.id && "full_name_trigram" in it.matchedBy
        })
    }

    @Test
    fun `social links support lexical and fuzzy search independently`() {
        val links = listOf(
            URI.create("https://example.com/secondary"),
            URI.create("https://www.linkedin.com/in/jane-doe"),
        )
        val client = clientService.create(
            CreateClientCommand(
                firstName = "Jane",
                lastName = "Doe",
                email = "jane@example.org",
                description = null,
                socialLinks = links,
            ),
        )

        val lexicalResults = searchService.search("IN/JANE", 20)
        val fuzzyResults = searchService.search("https://www.linkedn.com/in/jane-doe", 20)

        assertEquals(links, client.socialLinks)
        assertEquals(
            "linkedin.com/in/jane-doe",
            jdbcTemplate.queryForObject(
                "SELECT search_text FROM client_social_links WHERE client_id = ? AND link_order = 1",
                String::class.java,
                client.id,
            ),
        )
        assertTrue(lexicalResults.hits.any {
            it.hit.key.id == client.id && "social_link_substring" in it.matchedBy
        })
        assertTrue(fuzzyResults.hits.any {
            it.hit.key.id == client.id && "social_link_trigram" in it.matchedBy
        })
    }

    @Test
    fun `social link exact match is evaluated by path within host`() {
        val matching = clientService.create(
            CreateClientCommand("Jane", "Doe", "jane@vk.example", null, listOf(URI.create("https://vk.com/id1"))),
        )
        clientService.create(
            CreateClientCommand("John", "Doe", "john@vk.example", null, listOf(URI.create("https://vk.com/id2"))),
        )

        val results = searchService.search("https://vk.com/id1", 20)

        assertEquals(matching.id, results.hits.first().hit.key.id)
        assertTrue("social_link_exact" in results.hits.first().matchedBy)
    }

    @Test
    fun `hybrid candidate query matches legacy top ids`() {
        createClient("Alexander", "ZachariahLongbottom", "alexander@example.com")
        createClient("Bartholomew", "Smith", "smith@example.com")
        createClient("John", "Doe", "john@example.com")
        val limit = 2

        listOf(
            "alexander@example.com",
            "Alexander ZachariahLongbottom",
            "Zachariah",
            "example",
            "Alexandere",
            "Smithh",
            "John Doee",
        ).forEach { query ->
            assertEquals(
                legacyCandidateIds(query, limit),
                clientRepository.findSearchCandidates(query, limit).map { it.client.id },
                "Candidate IDs differ for query: $query",
            )
        }
    }

    @Test
    fun `planner cost override is local to search transaction`() {
        val defaultCost = requireNotNull(
            jdbcTemplate.queryForObject("SHOW random_page_cost", Double::class.java),
        )

        val costInsideTransaction = requireNotNull(
            TransactionTemplate(transactionManager).execute {
                clientRepository.findSearchCandidates("Alexander", 1)
                jdbcTemplate.queryForObject("SHOW random_page_cost", Double::class.java)
            },
        )
        val costAfterTransaction = requireNotNull(
            jdbcTemplate.queryForObject("SHOW random_page_cost", Double::class.java),
        )

        assertEquals(1.0, costInsideTransaction)
        assertEquals(defaultCost, costAfterTransaction)
    }

    private fun legacyCandidateIds(query: String, limit: Int): List<UUID> = jdbcTemplate.query(
        """
        SELECT c.id
        FROM clients AS c
        WHERE c.email ILIKE ? ESCAPE '\'
           OR (c.first_name || ' ' || c.last_name) ILIKE ? ESCAPE '\'
           OR c.description ILIKE ? ESCAPE '\'
           OR c.email % ?
           OR c.first_name % ?
           OR c.last_name % ?
           OR (c.first_name || ' ' || c.last_name) % ?
        ORDER BY c.id
        LIMIT ?
        """.trimIndent(),
        { resultSet, _ -> resultSet.getObject("id", UUID::class.java) },
        LikePatterns.contains(query),
        LikePatterns.contains(query),
        LikePatterns.contains(query),
        query,
        query,
        query,
        query,
        limit,
    )

    private fun createClient(firstName: String, lastName: String, email: String) = clientService.create(
        CreateClientCommand(
            firstName = firstName,
            lastName = lastName,
            email = email,
            description = null,
            socialLinks = emptyList(),
        ),
    )
}
