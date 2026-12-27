package com.nevis.search

import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@ActiveProfiles("test")
@Import(FakeEmbeddingConfiguration::class)
@EnabledIfEnvironmentVariable(named = "RUN_DOCKER_TESTS", matches = "true")
class SearchE2eTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer<Nothing>("pgvector/pgvector:pg16")
    }

    @Autowired lateinit var restTemplate: TestRestTemplate
    @Autowired lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    fun cleanDatabase() {
        jdbcTemplate.update("TRUNCATE documents, clients RESTART IDENTITY CASCADE")
    }

    @Test
    fun `client document and search flow works over real HTTP`() {
        val clientResponse = restTemplate.postForEntity(
            "/clients",
            jsonRequest(
                """
                {
                  "first_name":"Jane",
                  "last_name":"Doe",
                  "email":"jane.doe@neviswealth.com",
                  "social_links":[]
                }
                """.trimIndent(),
            ),
            String::class.java,
        )
        assertEquals(HttpStatus.CREATED, clientResponse.statusCode)
        val clientId = JsonPath.read<String>(clientResponse.body, "$.id")

        val documentResponse = restTemplate.postForEntity(
            "/clients/$clientId/documents",
            jsonRequest("""{"title":"Utility bill","content":"Proof of residential address"}"""),
            String::class.java,
        )
        assertEquals(HttpStatus.CREATED, documentResponse.statusCode)

        val searchResponse = restTemplate.getForEntity("/search?q=NevisWealth", String::class.java)
        assertEquals(HttpStatus.OK, searchResponse.statusCode)
        assertEquals("client", JsonPath.read(searchResponse.body, "$[0].type"))
        assertEquals("jane.doe@neviswealth.com", JsonPath.read(searchResponse.body, "$[0].email"))
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM clients", Int::class.java))
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Int::class.java))
    }

    private fun jsonRequest(body: String): HttpEntity<String> {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        return HttpEntity(body, headers)
    }
}
