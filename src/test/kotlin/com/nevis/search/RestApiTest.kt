package com.nevis.search

import com.nevis.search.rest.ClientController
import com.nevis.search.model.ClientRecord
import com.nevis.search.service.ClientService
import com.nevis.search.rest.DocumentController
import com.nevis.search.model.DocumentRecord
import com.nevis.search.service.DocumentService
import com.nevis.search.model.ScoredSearchHit
import com.nevis.search.rest.SearchController
import com.nevis.search.model.SearchHit
import com.nevis.search.model.SearchHitType
import com.nevis.search.model.SearchKey
import com.nevis.search.model.SearchOutcome
import com.nevis.search.service.SearchService
import com.nevis.search.rest.GlobalExceptionHandler
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

@WebMvcTest(controllers = [ClientController::class, DocumentController::class, SearchController::class])
@Import(GlobalExceptionHandler::class, RestApiTest.MockServices::class)
class RestApiTest {
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var clientService: ClientService
    @Autowired lateinit var documentService: DocumentService
    @Autowired lateinit var searchService: SearchService

    @BeforeEach
    fun resetServices() {
        clearMocks(clientService, documentService, searchService, answers = true, recordedCalls = true)
    }

    @TestConfiguration
    class MockServices {
        @Bean fun clientService(): ClientService = mockk()
        @Bean fun documentService(): DocumentService = mockk()
        @Bean fun searchService(): SearchService = mockk()
    }

    @Test
    fun `clients endpoint creates a client`() {
        val client = ClientRecord(
            id = UUID.randomUUID(),
            firstName = "Jane",
            lastName = "Doe",
            email = "jane@example.com",
            description = null,
            socialLinks = listOf(URI.create("https://example.com/jane")),
            createdAt = OffsetDateTime.now(),
        )
        every { clientService.create(any()) } returns client

        mockMvc.perform(
            post("/clients").contentType("application/json").content(
                """
                {
                  "first_name":"Jane",
                  "last_name":"Doe",
                  "email":"jane@example.com",
                  "social_links":["https://example.com/jane"]
                }
                """.trimIndent(),
            ),
        ).andExpect(status().isCreated)
            .andExpect(header().string("Location", "/clients/${client.id}"))
            .andExpect(jsonPath("$.id").value(client.id.toString()))
            .andExpect(jsonPath("$.first_name").value("Jane"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"first_name":"","last_name":"Doe","email":"jane@example.com"}""",
            """{"first_name":"Jane","last_name":"   ","email":"jane@example.com"}""",
            """{"first_name":"Jane","last_name":"Doe","email":"   "}""",
        ],
    )
    fun `clients endpoint rejects blank required fields`(request: String) {
        mockMvc.perform(post("/clients").contentType("application/json").content(request))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("validation_error"))
    }

    @Test
    fun `documents endpoint creates a document`() {
        val clientId = UUID.randomUUID()
        val document = DocumentRecord(
            id = UUID.randomUUID(),
            clientId = clientId,
            title = "Utility bill",
            content = "Proof of address",
            createdAt = OffsetDateTime.now(),
        )
        every { documentService.create(any()) } returns document

        mockMvc.perform(
            post("/clients/$clientId/documents")
                .contentType("application/json")
                .content("""{"title":"Utility bill","content":"Proof of address"}"""),
        ).andExpect(status().isCreated)
            .andExpect(header().string("Location", "/documents/${document.id}"))
            .andExpect(jsonPath("$.id").value(document.id.toString()))
            .andExpect(jsonPath("$.client_id").value(clientId.toString()))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"title":"Utility bill","content":""}""",
            """{"title":"   ","content":"Proof of address"}""",
            """{"title":"Utility bill","content":"   "}""",
        ],
    )
    fun `documents endpoint rejects blank required fields`(request: String) {
        mockMvc.perform(
            post("/clients/${UUID.randomUUID()}/documents").contentType("application/json").content(request),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("validation_error"))
    }

    @Test
    fun `search endpoint returns results`() {
        val clientId = UUID.randomUUID()
        val hit = SearchHit(
            key = SearchKey(SearchHitType.CLIENT, clientId),
            name = "Jane Doe",
            email = "jane@neviswealth.com",
            description = "Experienced financial advisor",
            socialLinks = listOf(URI.create("https://www.linkedin.com/in/jane-doe")),
            matchedBy = listOf("email"),
        )
        every { searchService.search(any(), any()) } returns
            SearchOutcome(
                hits = listOf(ScoredSearchHit(hit, 0.5, 1, listOf("email"))),
                semanticDegraded = true,
            )

        mockMvc.perform(get("/search").param("q", "NevisWealth"))
            .andExpect(status().isOk)
            .andExpect(header().string("X-Search-Degraded", "semantic_unavailable"))
            .andExpect(jsonPath("$[0].type").value("client"))
            .andExpect(jsonPath("$[0].id").value(clientId.toString()))
            .andExpect(jsonPath("$[0].email").value("jane@neviswealth.com"))
            .andExpect(jsonPath("$[0].description").value("Experienced financial advisor"))
            .andExpect(jsonPath("$[0].social_links[0]").value("https://www.linkedin.com/in/jane-doe"))
    }

    @Test
    fun `search endpoint omits a null client description`() {
        val hit = SearchHit(
            key = SearchKey(SearchHitType.CLIENT, UUID.randomUUID()),
            name = "Jane Doe",
            email = "jane@neviswealth.com",
            description = null,
            matchedBy = listOf("email"),
        )
        every { searchService.search(any(), any()) } returns
            SearchOutcome(
                hits = listOf(ScoredSearchHit(hit, 0.5, 1, listOf("email"))),
                semanticDegraded = false,
            )

        mockMvc.perform(get("/search").param("q", "NevisWealth"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].description").doesNotExist())
    }

    @Test
    fun `search endpoint requires query`() {
        mockMvc.perform(get("/search"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("bad_request"))
    }

    @ParameterizedTest
    @ValueSource(strings = [" ", "   ", "\t\n"])
    fun `search endpoint rejects blank queries`(query: String) {
        mockMvc.perform(get("/search").param("q", query))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("validation_error"))
    }

    @Test
    fun `search endpoint rejects queries longer than 200 characters`() {
        mockMvc.perform(get("/search").param("q", "x".repeat(201)))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("validation_error"))
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 51])
    fun `search endpoint rejects limits outside allowed range`(limit: Int) {
        mockMvc.perform(get("/search").param("q", "NevisWealth").param("limit", limit.toString()))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("validation_error"))
    }
}
