package com.nevis.search.service

import com.nevis.search.component.embedding.EmbeddingProvider
import com.nevis.search.error.EmbeddingException
import com.nevis.search.model.ClientRecord
import com.nevis.search.model.CreateClientCommand
import com.nevis.search.model.NewClientRecord
import com.nevis.search.repository.ClientRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.URI
import java.time.OffsetDateTime
import java.time.ZoneOffset

class ClientServiceImplTest {
    private val repository = mockk<ClientRepository>()
    private val embeddingProvider = mockk<EmbeddingProvider>()
    private val service = ClientServiceImpl(repository, embeddingProvider)

    @Test
    fun `create normalizes input and delegates to repository`() {
        val createdAt = OffsetDateTime.now(ZoneOffset.UTC)
        every { repository.create(any()) } answers { firstArg<NewClientRecord>().toClientRecord(createdAt) }
        val firstLink = URI.create("https://example.com/profile")
        val secondLink = URI.create("https://example.org/profile")

        val created = service.create(
            CreateClientCommand(
                firstName = "  Jane ",
                lastName = " Doe  ",
                email = " jane@example.com ",
                description = "   ",
                socialLinks = listOf(firstLink, secondLink, firstLink),
            ),
        )

        assertEquals("Jane", created.firstName)
        assertEquals("Doe", created.lastName)
        assertEquals("Jane Doe", created.fullName)
        assertEquals("jane@example.com", created.email)
        assertNull(created.description)
        assertEquals(listOf(firstLink, secondLink), created.socialLinks)
        assertEquals(createdAt, created.createdAt)
        verify(exactly = 0) { embeddingProvider.embed(any()) }
        verify(exactly = 1) { repository.create(any()) }
    }

    @Test
    fun `create embeds a nonblank description`() {
        val embedding = floatArrayOf(0.1f, 0.2f)
        val createdAt = OffsetDateTime.now(ZoneOffset.UTC)
        every { embeddingProvider.embed("Wealth management") } returns embedding
        every { repository.create(any()) } answers { firstArg<NewClientRecord>().toClientRecord(createdAt) }

        val created = service.create(
            CreateClientCommand("Jane", "Doe", "jane@example.com", " Wealth management ", emptyList()),
        )

        assertEquals("Wealth management", created.description)
        verify { embeddingProvider.embed("Wealth management") }
        verify {
            repository.create(
                match { it.description == "Wealth management" && it.descriptionEmbedding === embedding },
            )
        }
    }

    @Test
    fun `description embedding failure prevents client creation`() {
        every { embeddingProvider.embed("Wealth management") } throws EmbeddingException("inference failed")

        assertThrows<EmbeddingException> {
            service.create(
                CreateClientCommand("Jane", "Doe", "jane@example.com", "Wealth management", emptyList()),
            )
        }

        verify(exactly = 0) { repository.create(any()) }
    }

    private fun NewClientRecord.toClientRecord(createdAt: OffsetDateTime) = ClientRecord(
        id = id,
        firstName = firstName,
        lastName = lastName,
        email = email,
        description = description,
        socialLinks = socialLinks,
        createdAt = createdAt,
    )
}
