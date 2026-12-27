package com.nevis.search.rest

import com.nevis.search.error.ClientNotFoundException
import com.nevis.search.error.EmbeddingException
import com.nevis.search.rest.GlobalExceptionHandler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import java.util.UUID

class GlobalExceptionHandlerTest {
    private val handler = GlobalExceptionHandler()

    @Test
    fun `domain and infrastructure errors map to stable responses`() {
        val notFound = handler.notFound(ClientNotFoundException(UUID.randomUUID()))
        assertEquals(HttpStatus.NOT_FOUND, notFound.statusCode)
        assertEquals("client_not_found", notFound.body?.code)

        val embedding = handler.embeddingUnavailable(EmbeddingException("Inference failed"))
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, embedding.statusCode)
        assertEquals("embedding_unavailable", embedding.body?.code)

        val unexpected = handler.unexpected(IllegalStateException("Unexpected"))
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, unexpected.statusCode)
        assertEquals("internal_error", unexpected.body?.code)
    }
}
